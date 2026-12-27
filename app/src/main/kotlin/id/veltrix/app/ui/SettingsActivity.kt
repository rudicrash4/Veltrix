package id.veltrix.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.SeekBar
import id.veltrix.app.R

class SettingsActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val c = screen(R.string.settings)
        c.label(getString(R.string.language), 18f)
        c.grid(3, listOf(Triple(getString(R.string.follow_system), 0) { set("lang", "") },
            Triple("Indonesia", 0) { set("lang", "id") }, Triple("English", 0) { set("lang", "en") }))
        c.label(getString(R.string.theme), 18f)
        c.grid(3, listOf(
            Triple(getString(R.string.follow_system), 0) { set("theme", "") },
            Triple(getString(R.string.light), 0) { set("theme", "light") },
            Triple(getString(R.string.dark), 0) { set("theme", "dark") },
        ))
        c.label(getString(R.string.sensitivity), 18f)
        val bar = SeekBar(this).apply {
            min = 5; max = 40
            progress = Prefs.of(context).getInt("sensitivity", 15)
            contentDescription = getString(R.string.sensitivity)
            minimumHeight = dp(48)
        }
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, value: Int, fromUser: Boolean) {
                Prefs.of(this@SettingsActivity).edit().putInt("sensitivity", value).apply()
            }
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {}
        })
        c.addView(bar, MATCH, WRAP)
        val clipboard = android.widget.CheckBox(this).apply {
            setText(R.string.clipboard_sync)
            isChecked = Prefs.of(context).getBoolean("clipboard", false)
            minHeight = dp(48)
        }
        clipboard.setOnCheckedChangeListener { _, on -> Prefs.of(this).edit().putBoolean("clipboard", on).apply() }
        c.addView(clipboard)
        c.button(R.string.app_permissions, R.drawable.ic_settings) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        }
    }

    private fun set(key: String, value: String) {
        Prefs.of(this).edit().putString(key, value).apply()
        recreate()
    }
}
