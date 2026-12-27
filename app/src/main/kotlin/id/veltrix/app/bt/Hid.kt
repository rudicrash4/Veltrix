package id.veltrix.app.bt

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppQosSettings
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import id.veltrix.app.input.HidLink
import id.veltrix.app.net.ControllerService
import id.veltrix.app.core.AppLog
import id.veltrix.app.core.NativeCore

enum class HidState { UNSUPPORTED, PERMISSION, BT_OFF, IDLE, STARTING, READY, CONNECTING, CONNECTED }

private const val KEYBOARD = 1
private const val MOUSE = 2

/** BluetoothHidDevice adapter. Public methods are called on the main thread. */
@SuppressLint("MissingPermission") // every entry point is guarded by hasPermission()
object Hid : HidLink("veltrix-hid") {
    var state = HidState.IDLE
        private set
    var hostName = ""
        private set
    var onChange: (() -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var proxy: BluetoothHidDevice? = null
    @Volatile private var host: BluetoothDevice? = null
    private var registered = false
    private var app: Context? = null

    fun permissions(): Array<String> = if (Build.VERSION.SDK_INT >= 31) {
        arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE)
    } else emptyArray()

    fun hasPermission(c: Context) = permissions().all { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private fun adapter(c: Context): BluetoothAdapter? = c.getSystemService(BluetoothManager::class.java)?.adapter

    fun start(context: Context) {
        val c = context.applicationContext
        app = c
        reportRate = id.veltrix.app.input.MouseSettings.load(c.getSharedPreferences("veltrix", Context.MODE_PRIVATE), "bt").reportRate
        val a = adapter(c)
        when {
            a == null -> return set(HidState.UNSUPPORTED)
            !hasPermission(c) -> return set(HidState.PERMISSION)
            !a.isEnabled -> return set(HidState.BT_OFF)
            proxy != null -> { if (!registered) register(); return }
        }
        set(HidState.STARTING)
        val requested = a!!.getProfileProxy(c, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, p: BluetoothProfile) {
                proxy = p as BluetoothHidDevice
                register()
            }
            override fun onServiceDisconnected(profile: Int) {
                proxy = null; host = null; registered = false
                set(HidState.IDLE)
            }
        }, BluetoothProfile.HID_DEVICE)
        if (!requested) return set(HidState.UNSUPPORTED)
        // Some OEM stacks accept the request and never call back.
        main.postDelayed({ if (proxy == null && state == HidState.STARTING) set(HidState.UNSUPPORTED) }, 4000)
    }

    private fun register() {
        val p = proxy ?: return
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "Veltrix", "Veltrix keyboard and mouse", "Veltrix",
            BluetoothHidDevice.SUBCLASS1_COMBO, NativeCore.hidDescriptor(),
        )
        // Ask for low latency with room for several reports and no peak limit: a tight token bucket
        // makes some controllers hold reports back. Stacks that refuse QoS register without it.
        val qos = BluetoothHidDeviceAppQosSettings(BluetoothHidDeviceAppQosSettings.SERVICE_GUARANTEED,
            4000, 64, 0, 5000, BluetoothHidDeviceAppQosSettings.MAX)
        val executor = java.util.concurrent.Executor { main.post(it) }
        if (!p.registerApp(sdp, null, qos, executor, callback) && !p.registerApp(sdp, null, null, executor, callback)) set(HidState.UNSUPPORTED)
        else if (!registered) set(HidState.STARTING)
    }

    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(device: BluetoothDevice?, isRegistered: Boolean) {
            registered = isRegistered
            AppLog.add("HID app registered=$isRegistered")
            if (!isRegistered) host = null
            set(if (isRegistered) HidState.READY else HidState.IDLE)
        }

        override fun onConnectionStateChanged(device: BluetoothDevice, newState: Int) {
            AppLog.add("HID host state=$newState")
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    host = device; hostName = device.name ?: "?"
                    app?.let {
                        it.getSharedPreferences("veltrix", Context.MODE_PRIVATE).edit().putString(LAST, device.address).apply()
                        // Android unregisters the HID app of a background process.
                        ControllerService.start(it, "bt")
                    }
                    set(HidState.CONNECTED)
                }
                BluetoothProfile.STATE_CONNECTING -> set(HidState.CONNECTING)
                BluetoothProfile.STATE_DISCONNECTED -> {
                    if (host == device) { host = null; app?.let { ControllerService.stop(it, "bt") } }
                    set(if (registered) HidState.READY else HidState.IDLE)
                }
            }
        }

        override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) {
            val size = when (id.toInt()) { KEYBOARD -> 8; MOUSE -> 5; else -> 2 }
            proxy?.replyReport(device, type, id, ByteArray(size))
        }

        override fun onSetReport(device: BluetoothDevice, type: Byte, id: Byte, data: ByteArray) {
            proxy?.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS)
        }
    }

    fun bonded(c: Context): List<BluetoothDevice> =
        if (hasPermission(c)) adapter(c)?.bondedDevices?.toList().orEmpty() else emptyList()

    /** Address of the host that was connected last. */
    fun lastAddress(c: Context): String? = c.getSharedPreferences("veltrix", Context.MODE_PRIVATE).getString(LAST, null)

    fun connect(device: BluetoothDevice) {
        if (registered && proxy?.connect(device) == true) { hostName = device.name ?: device.address; set(HidState.CONNECTING) }
        else AppLog.add("HID connect refused")
    }

    fun disconnect() {
        releaseAll()
        // Give the release reports a moment to leave before the link goes.
        main.postDelayed({ host?.let { proxy?.disconnect(it) } }, 60)
    }

    override val linked get() = state == HidState.CONNECTED

    /** Reports per second. Extra reports wait in the radio and then arrive in a burst. */
    @Volatile var reportRate = 60
    override val spacingMs get() = 1000L / reportRate.coerceIn(30, 90)

    override fun deliver(id: Int, body: ByteArray): Boolean {
        val h = host ?: return false
        return proxy?.sendReport(h, id, body) == true
    }

    private const val LAST = "bt_last"

    private fun set(s: HidState) {
        state = s
        main.post { onChange?.invoke() }
    }
}
