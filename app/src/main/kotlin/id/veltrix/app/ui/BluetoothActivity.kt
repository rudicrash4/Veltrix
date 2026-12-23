package id.veltrix.app.ui

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import id.veltrix.app.R
import id.veltrix.app.bt.Hid
import id.veltrix.app.bt.HidState

class BluetoothActivity : BaseActivity() {
    private lateinit var status: TextView
    private lateinit var actions: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val c = screen(R.string.mode_bluetooth)
        c.label(getString(R.string.bt_intro))
        status = c.label("", 18f)
        actions = column()
        c.addView(actions, MATCH, WRAP)
    }

    override fun onStart() {
        super.onStart()
        Hid.onChange = ::render
        if (!Hid.hasPermission(this)) requestPermissions(Hid.permissions(), 1) else Hid.start(this)
        render()
    }

    override fun onStop() {
        Hid.onChange = null
        super.onStop()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        Hid.start(this)
    }

    @SuppressLint("MissingPermission")
    private fun render() {
        val s = Hid.state
        status.text = when (s) {
            HidState.UNSUPPORTED -> getString(R.string.hid_unsupported)
            HidState.PERMISSION -> getString(R.string.hid_permission)
            HidState.BT_OFF -> getString(R.string.hid_off)
            HidState.IDLE -> getString(R.string.hid_idle)
            HidState.STARTING -> getString(R.string.hid_starting)
            HidState.READY -> getString(R.string.hid_ready)
            HidState.CONNECTING -> getString(R.string.hid_connecting)
            HidState.CONNECTED -> getString(R.string.hid_connected, Hid.hostName)
        }
        actions.removeAllViews()
        when (s) {
            HidState.PERMISSION -> actions.button(R.string.grant_permission) { requestPermissions(Hid.permissions(), 1) }
            HidState.BT_OFF -> actions.button(R.string.enable_bluetooth) { startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)) }
            HidState.IDLE, HidState.UNSUPPORTED -> actions.button(R.string.retry) { Hid.start(this) }
            HidState.READY -> {
                actions.button(R.string.make_discoverable) {
                    startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                        .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120))
                }
                actions.label(getString(R.string.paired_devices), 18f)
                Hid.bonded(this).forEach { d -> actions.button(d.name ?: d.address) { Hid.connect(d) } }
            }
            HidState.CONNECTED -> {
                actions.button(R.string.mouse) { startActivity(Intent(this, TouchpadActivity::class.java)) }
                actions.button(R.string.keyboard) { startActivity(Intent(this, KeyboardActivity::class.java)) }
                actions.button(R.string.shortcuts) { startActivity(Intent(this, ShortcutsActivity::class.java)) }
                actions.button(R.string.disconnect) { Hid.disconnect() }
            }
            else -> {}
        }
    }
}
