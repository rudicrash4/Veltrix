package id.veltrix.app.usb

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import id.veltrix.app.core.AppLog
import id.veltrix.app.core.NativeCore
import id.veltrix.app.input.HidLink
import id.veltrix.app.net.ControllerService

enum class UsbState {
    UNSUPPORTED, NO_DEVICE, FOUND, ASKING, CONNECTING, CONNECTED, REFUSED,
    /** The connected device does not answer as an Android phone with HID support. */
    NOT_ANDROID,
}

/** This phone as USB host: a keyboard and mouse for the phone on the other end of the cable. */
object UsbHid : HidLink("veltrix-usb") {
    private const val PERMISSION = "id.veltrix.app.USB_PERMISSION"
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var connection: UsbDeviceConnection? = null
    private var device: UsbDevice? = null
    private var watching = false
    var state = UsbState.NO_DEVICE
        private set
    var onChange: (() -> Unit)? = null

    private fun set(s: UsbState) {
        state = s
        main.post { onChange?.invoke() }
    }

    private fun manager(c: Context) = c.getSystemService(UsbManager::class.java)

    private fun extra(intent: Intent): UsbDevice? =
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        else @Suppress("DEPRECATION") intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)

    // Below API 33 there is no "not exported" flag; a forged permission broadcast changes nothing
    // because the USB manager is asked for the real grant.
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun watch(c: Context) {
        if (watching) return
        watching = true
        val app = c.applicationContext
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    UsbManager.ACTION_USB_DEVICE_ATTACHED -> if (connection == null) refresh(app)
                    UsbManager.ACTION_USB_DEVICE_DETACHED -> if (extra(intent)?.deviceName == device?.deviceName) { close(app); refresh(app) }
                    PERMISSION -> {
                        // The extra is not trusted: the manager is asked whether access was really granted.
                        val d = device ?: return
                        if (manager(app).hasPermission(d)) open(app, d) else set(UsbState.REFUSED)
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            addAction(PERMISSION)
        }
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else app.registerReceiver(receiver, filter)
    }

    /** Looks at what is plugged in right now. */
    fun refresh(c: Context) {
        if (!c.packageManager.hasSystemFeature("android.hardware.usb.host")) return set(UsbState.UNSUPPORTED)
        watch(c)
        if (connection != null) return set(UsbState.CONNECTED)
        device = manager(c).deviceList.values.firstOrNull { it.deviceClass != 9 } // skip hubs
        set(if (device == null) UsbState.NO_DEVICE else UsbState.FOUND)
    }

    fun deviceName(): String = device?.let { it.productName ?: it.manufacturerName } ?: "USB"

    fun connect(c: Context) {
        val app = c.applicationContext
        val d = device ?: return refresh(app)
        if (manager(app).hasPermission(d)) return open(app, d)
        set(UsbState.ASKING)
        val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        manager(app).requestPermission(d, PendingIntent.getBroadcast(app, 0, Intent(PERMISSION).setPackage(app.packageName), flags))
    }

    private fun open(app: Context, d: UsbDevice) {
        set(UsbState.CONNECTING)
        Thread({
            val opened = runCatching { manager(app).openDevice(d) }.getOrNull()
            val ok = opened != null && runCatching { register(opened) }.getOrDefault(false)
            main.post {
                if (ok) {
                    connection = opened
                    ControllerService.start(app, "usb")
                    AppLog.add("USB HID registered")
                    set(UsbState.CONNECTED)
                } else {
                    opened?.close()
                    AppLog.add("USB device refused HID registration")
                    set(UsbState.NOT_ANDROID)
                }
            }
        }, "veltrix-usb-open").start()
    }

    private fun send(c: UsbDeviceConnection, r: Aoa.Request): Boolean =
        c.controlTransfer(Aoa.VENDOR_OUT, r.request, r.value, r.index, r.data, r.data.size, 200) >= 0

    private fun register(c: UsbDeviceConnection): Boolean {
        val reply = ByteArray(2)
        val n = c.controlTransfer(Aoa.VENDOR_IN, Aoa.GET_PROTOCOL, 0, 0, reply, 2, 500)
        if (!Aoa.supportsHid(reply, n)) return false
        if (!Aoa.register(NativeCore.hidDescriptor()).all { send(c, it) }) return false
        Thread.sleep(100) // the phone needs a moment to create its input device
        return true
    }

    override val linked get() = connection != null

    override val spacingMs = 11L // a wired link keeps up

    override fun deliver(id: Int, body: ByteArray): Boolean {
        val c = connection ?: return false
        return send(c, Aoa.event(id, body))
    }

    private fun close(app: Context) {
        connection?.close()
        connection = null
        ControllerService.stop(app, "usb")
    }

    fun disconnect(c: Context) {
        val app = c.applicationContext
        releaseAll()
        main.postDelayed({
            connection?.let { send(it, Aoa.unregister()) }
            close(app)
            refresh(app)
        }, 60)
    }
}
