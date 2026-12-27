package id.veltrix.app.ui

import android.content.Intent
import android.os.Bundle
import id.veltrix.app.R

class MainActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val c = screen(R.string.app_name)
        c.label(getString(R.string.home_intro), 13f)
        c.tile(R.drawable.ic_bluetooth, R.string.mode_bluetooth, R.string.bt_sub) { open(BluetoothActivity::class.java) }
        c.tile(R.drawable.ic_wifi, R.string.mode_wifi_controller, R.string.wifi_sub) { open(DevicesActivity::class.java) }
        c.tile(R.drawable.ic_usb, R.string.mode_usb, R.string.usb_sub) { open(UsbActivity::class.java) }
        c.tile(R.drawable.ic_target, R.string.mode_target, R.string.target_sub) { open(TargetActivity::class.java) }
        c.grid(2, listOf(
            Triple(getString(R.string.settings), R.drawable.ic_settings) { open(SettingsActivity::class.java) },
            Triple(getString(R.string.diagnostics), R.drawable.ic_info) { open(DiagnosticsActivity::class.java) },
        ))
    }

    private fun open(cls: Class<*>) = startActivity(Intent(this, cls))
}
