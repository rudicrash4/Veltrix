package id.veltrix.app.ui

import android.content.Intent
import android.os.Bundle
import id.veltrix.app.R

class MainActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val c = screen(R.string.app_name)
        c.label(getString(R.string.home_intro))
        c.button(R.string.mode_bluetooth) { open(BluetoothActivity::class.java) }
        c.button(R.string.mode_wifi_controller) { open(DevicesActivity::class.java) }
        c.button(R.string.mode_target) { open(TargetActivity::class.java) }
        c.button(R.string.settings) { open(SettingsActivity::class.java) }
        c.button(R.string.diagnostics) { open(DiagnosticsActivity::class.java) }
    }

    private fun open(cls: Class<*>) = startActivity(Intent(this, cls))
}
