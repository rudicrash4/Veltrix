package id.veltrix.app.bt

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import id.veltrix.app.core.AppLog
import id.veltrix.app.core.NativeCore
import java.util.concurrent.Executors

enum class HidState { UNSUPPORTED, PERMISSION, BT_OFF, IDLE, STARTING, READY, CONNECTING, CONNECTED }

private const val KEYBOARD = 1
private const val MOUSE = 2
private const val CONSUMER = 3

/** BluetoothHidDevice adapter. Public methods are called on the main thread. */
@SuppressLint("MissingPermission") // every entry point is guarded by hasPermission()
object Hid {
    var state = HidState.IDLE
        private set
    var hostName = ""
        private set
    var onChange: (() -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())
    private val sender = Executors.newSingleThreadExecutor()
    private var proxy: BluetoothHidDevice? = null
    @Volatile private var host: BluetoothDevice? = null
    @Volatile private var buttons = 0
    private var registered = false

    fun permissions(): Array<String> = if (Build.VERSION.SDK_INT >= 31) {
        arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE)
    } else emptyArray()

    fun hasPermission(c: Context) = permissions().all { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private fun adapter(c: Context): BluetoothAdapter? = c.getSystemService(BluetoothManager::class.java)?.adapter

    fun start(context: Context) {
        val c = context.applicationContext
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
        if (!p.registerApp(sdp, null, null, { main.post(it) }, callback)) set(HidState.UNSUPPORTED)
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
                BluetoothProfile.STATE_CONNECTED -> { host = device; hostName = device.name ?: "?"; set(HidState.CONNECTED) }
                BluetoothProfile.STATE_CONNECTING -> set(HidState.CONNECTING)
                BluetoothProfile.STATE_DISCONNECTED -> {
                    if (host == device) host = null
                    buttons = 0
                    set(if (registered) HidState.READY else HidState.IDLE)
                }
            }
        }

        override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) {
            val size = when (id.toInt()) { KEYBOARD -> 8; MOUSE -> 4; else -> 2 }
            proxy?.replyReport(device, type, id, ByteArray(size))
        }

        override fun onSetReport(device: BluetoothDevice, type: Byte, id: Byte, data: ByteArray) {
            proxy?.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS)
        }
    }

    fun bonded(c: Context): List<BluetoothDevice> =
        if (hasPermission(c)) adapter(c)?.bondedDevices?.toList().orEmpty() else emptyList()

    fun connect(device: BluetoothDevice) {
        if (registered && proxy?.connect(device) == true) set(HidState.CONNECTING)
    }

    fun disconnect() {
        releaseAll()
        sender.execute { host?.let { proxy?.disconnect(it) } }
    }

    fun releaseAll() {
        buttons = 0
        send(KEYBOARD) { NativeCore.keyboardReport(0, intArrayOf()) }
        send(MOUSE) { NativeCore.mouseReport(0, 0, 0, 0) }
        send(CONSUMER) { NativeCore.consumerReport(0) }
    }

    fun move(dx: Int, dy: Int, wheel: Int = 0) = send(MOUSE) { NativeCore.mouseReport(buttons, dx, dy, wheel) }

    fun button(mask: Int, down: Boolean) {
        buttons = if (down) buttons or mask else buttons and mask.inv()
        move(0, 0)
    }

    fun click(mask: Int) { button(mask, true); button(mask, false) }

    fun key(modifiers: Int, usage: Int) {
        send(KEYBOARD) { NativeCore.keyboardReport(modifiers, if (usage == 0) intArrayOf() else intArrayOf(usage)) }
        send(KEYBOARD) { NativeCore.keyboardReport(0, intArrayOf()) }
    }

    /** Returns the number of characters that have no US-layout key. */
    fun type(text: String): Int {
        var skipped = 0
        for (code in NativeCore.textToHid(text)) {
            if (code < 0) skipped++ else key(code shr 8, code and 0xFF)
        }
        return skipped
    }

    fun consumer(usage: Int) {
        send(CONSUMER) { NativeCore.consumerReport(usage) }
        send(CONSUMER) { NativeCore.consumerReport(0) }
    }

    private fun send(id: Int, report: () -> ByteArray) {
        val body = report()
        sender.execute {
            val h = host ?: return@execute
            if (proxy?.sendReport(h, id, body) == false) AppLog.add("HID sendReport failed id=$id")
            if (id != MOUSE) Thread.sleep(6) // hosts drop key edges sent back to back
        }
    }

    private fun set(s: HidState) {
        state = s
        main.post { onChange?.invoke() }
    }
}
