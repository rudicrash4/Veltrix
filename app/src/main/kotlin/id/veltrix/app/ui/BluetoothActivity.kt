package id.veltrix.app.ui

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.os.Bundle
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.TextView
import id.veltrix.app.R
import id.veltrix.app.bt.Found
import id.veltrix.app.bt.Hid
import id.veltrix.app.bt.HidState
import id.veltrix.app.bt.HostKind
import id.veltrix.app.bt.Scanner
import id.veltrix.app.bt.hostKind

@SuppressLint("MissingPermission") // lists are only filled once Hid reports that permission is granted
class BluetoothActivity : BaseActivity() {
    private lateinit var status: TextView
    private lateinit var content: LinearLayout
    private lateinit var scanner: Scanner
    private var scanned = false
    private var reconnected = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scanner = Scanner(this, ::render) { device -> Hid.connect(device) }
        val c = screen(R.string.mode_bluetooth)
        c.label(getString(R.string.bt_intro), 13f)
        val card = c.card()
        status = card.label("", 17f)
        if (on24Ghz(this)) card.label(getString(R.string.bt_coexistence), 13f)
        content = column().also { c.addView(it, MATCH, WRAP) }
    }

    /** Classic Bluetooth and 2.4 GHz Wi-Fi share the same radio. */
    private fun on24Ghz(c: Context): Boolean = runCatching {
        val manager = c.getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION") // a local network without internet is not the "active" network
        manager.allNetworks.any {
            val caps = manager.getNetworkCapabilities(it)
            caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                ((caps.transportInfo as? WifiInfo)?.frequency ?: 0) in 2400..2500
        }
    }.getOrDefault(false)

    private fun missing() = (Hid.permissions() + Scanner.permissions())
        .filter { checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED }.toTypedArray()

    override fun onStart() {
        super.onStart()
        Hid.onChange = ::render
        if (!Hid.hasPermission(this)) requestPermissions(missing(), 1) else Hid.start(this)
        render()
    }

    override fun onStop() {
        Hid.onChange = null
        scanner.stop()
        scanned = false
        super.onStop()
    }

    override fun onDestroy() {
        scanner.stop(closing = true)
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        Hid.start(this)
        if (requestCode == 2 && Scanner.hasPermission(this)) scan()
        render()
    }

    private fun scan() {
        if (!Scanner.hasPermission(this)) return requestPermissions(Scanner.permissions(), 2)
        scanned = true
        scanner.start()
    }

    private fun render() {
        if (isDestroyed) return
        val s = Hid.state
        status.text = when (s) {
            HidState.UNSUPPORTED -> getString(R.string.hid_unsupported)
            HidState.PERMISSION -> getString(R.string.hid_permission)
            HidState.BT_OFF -> getString(R.string.hid_off)
            HidState.IDLE -> getString(R.string.hid_idle)
            HidState.STARTING -> getString(R.string.hid_starting)
            HidState.READY -> getString(R.string.hid_ready)
            HidState.CONNECTING -> getString(R.string.hid_connecting) + " " + Hid.hostName
            HidState.CONNECTED -> getString(R.string.hid_connected, Hid.hostName)
        }
        content.removeAllViews()
        when (s) {
            HidState.PERMISSION -> content.button(R.string.grant_permission, R.drawable.ic_check) { requestPermissions(missing(), 1) }
            HidState.BT_OFF -> content.button(R.string.enable_bluetooth, R.drawable.ic_bluetooth) { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
            HidState.IDLE, HidState.UNSUPPORTED -> content.button(R.string.retry, R.drawable.ic_rotate) { Hid.start(this) }
            HidState.READY -> ready()
            HidState.CONNECTING -> content.button(getString(android.R.string.cancel), R.drawable.ic_close) { Hid.disconnect() }
            HidState.CONNECTED -> {
                scanner.stop()
                content.controlTiles("bt")
                content.button(R.string.disconnect, R.drawable.ic_power) { Hid.disconnect() }
            }
            HidState.STARTING -> {}
        }
    }

    private fun ready() {
        val last = Hid.lastAddress(this)
        // Last used first, then whatever looks like a computer or phone, headphones last.
        val bonded = Hid.bonded(this).sortedWith(compareBy({ it.address != last }, { hostKind(it.bluetoothClass?.majorDeviceClass) }))
        // The easy path: come back to the last host without touching anything.
        if (!reconnected) {
            reconnected = true
            bonded.firstOrNull { it.address == last }?.let { return Hid.connect(it) }
        }
        val paired = content.card()
        paired.label(getString(R.string.paired_devices), 17f)
        if (bonded.isEmpty()) paired.label(getString(R.string.none_paired), 13f)
        bonded.forEach { d ->
            val kind = hostKind(d.bluetoothClass?.majorDeviceClass)
            val name = (d.name ?: d.address) + if (d.address == last) "\n" + getString(R.string.last_used) else ""
            paired.button(name, iconFor(d)) { Hid.connect(d) }.alpha = if (kind == HostKind.OTHER) 0.6f else 1f
        }
        val nearby = content.card()
        nearby.label(getString(R.string.nearby_devices), 17f)
        nearby.label(getString(R.string.scan_help), 13f)
        if (!scanned && Scanner.hasPermission(this)) content.post { if (!scanned && Hid.state == HidState.READY) scan() }
        scanner.found.forEach { f -> nearby.found(f) }
        if (scanner.scanning) nearby.label(getString(R.string.searching), 13f)
        else nearby.button(R.string.scan_again, R.drawable.ic_search) { scan() }
        content.button(R.string.make_discoverable, R.drawable.ic_bluetooth) {
            startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120))
        }
    }

    private fun LinearLayout.found(f: Found) {
        val note = when {
            scanner.pairingAddress == f.device.address -> R.string.pairing
            f.kind == HostKind.HOST -> R.string.compatible
            f.kind == HostKind.UNKNOWN -> R.string.maybe_compatible
            else -> R.string.not_compatible
        }
        button("${f.name}\n${getString(note)}", iconFor(f.device)) { scanner.pair(f.device) }.alpha =
            if (f.kind == HostKind.OTHER) 0.6f else 1f
    }

    private fun iconFor(d: BluetoothDevice) = when (d.bluetoothClass?.majorDeviceClass) {
        android.bluetooth.BluetoothClass.Device.Major.COMPUTER -> R.drawable.ic_laptop
        android.bluetooth.BluetoothClass.Device.Major.PHONE -> R.drawable.ic_phone
        else -> R.drawable.ic_bluetooth
    }
}
