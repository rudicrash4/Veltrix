package id.veltrix.app.bt

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import id.veltrix.app.core.AppLog

/** Whether a device looks like something a keyboard and mouse can control. */
enum class HostKind { HOST, UNKNOWN, OTHER }

fun hostKind(majorClass: Int?): HostKind = when (majorClass) {
    BluetoothClass.Device.Major.COMPUTER, BluetoothClass.Device.Major.PHONE -> HostKind.HOST
    null, BluetoothClass.Device.Major.UNCATEGORIZED, BluetoothClass.Device.Major.MISC -> HostKind.UNKNOWN
    else -> HostKind.OTHER
}

class Found(val device: BluetoothDevice, val name: String, val kind: HostKind, val bonded: Boolean)

/** Classic discovery and pairing. Android shows its own pairing confirmation on both devices. */
@SuppressLint("MissingPermission") // every entry point is guarded by hasPermission()
class Scanner(private val context: Context, private val onChange: () -> Unit, private val onPaired: (BluetoothDevice) -> Unit) {
    private val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val devices = LinkedHashMap<String, Found>()
    private var registered = false
    private var pairing: String? = null
    var scanning = false
        private set

    val found: List<Found> get() = devices.values.sortedBy { it.kind }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            val device = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            else @Suppress("DEPRECATION") intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
            when (intent.action) {
                BluetoothDevice.ACTION_FOUND, BluetoothDevice.ACTION_NAME_CHANGED -> if (device != null) add(device)
                android.bluetooth.BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> { scanning = false; onChange() }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> if (device != null && device.address == pairing) {
                    when (device.bondState) {
                        BluetoothDevice.BOND_BONDED -> { pairing = null; devices.remove(device.address); onPaired(device) }
                        BluetoothDevice.BOND_NONE -> { pairing = null; AppLog.add("pairing refused or failed") }
                    }
                    onChange()
                }
            }
        }
    }

    private fun add(device: BluetoothDevice) {
        val name = device.name ?: return // nameless beacons are noise
        if (device.bondState == BluetoothDevice.BOND_BONDED) return
        devices[device.address] = Found(device, name, hostKind(device.bluetoothClass?.majorDeviceClass), false)
        onChange()
    }

    fun start() {
        val a = adapter ?: return
        if (!hasPermission(context) || !a.isEnabled) return
        if (!registered) {
            val filter = IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_FOUND)
                addAction(BluetoothDevice.ACTION_NAME_CHANGED)
                addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
                addAction(android.bluetooth.BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            }
            // These protected broadcasts come from the Bluetooth app, not from system_server.
            if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            else context.registerReceiver(receiver, filter)
            registered = true
        }
        devices.clear()
        a.cancelDiscovery()
        scanning = a.startDiscovery()
        if (!scanning) AppLog.add("discovery refused")
        onChange()
    }

    fun pair(device: BluetoothDevice) {
        adapter?.cancelDiscovery() // discovery slows pairing down
        scanning = false
        if (device.bondState == BluetoothDevice.BOND_BONDED) return onPaired(device)
        pairing = device.address
        if (!device.createBond()) pairing = null
        onChange()
    }

    val pairingAddress: String? get() = pairing

    /** Discovery keeps the radio busy, so it always stops with the screen. */
    fun stop(closing: Boolean = false) {
        if (hasPermission(context)) adapter?.cancelDiscovery()
        scanning = false
        // The pairing result can arrive while the screen is covered by the system dialog.
        if (registered && (closing || pairing == null)) { context.unregisterReceiver(receiver); registered = false }
    }

    companion object {
        fun permissions(): Array<String> = if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

        fun hasPermission(c: Context) = permissions().all { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    }
}
