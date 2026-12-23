package id.veltrix.app.ui

import android.app.AlertDialog
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.Spinner
import id.veltrix.app.R
import id.veltrix.app.bt.Hid

class ShortcutsActivity : BaseActivity() {
    private data class Shortcut(val name: String, val mods: Int, val usage: Int)

    /** Stored as "name\tmods\tusage", one per line. */
    private fun custom(): List<Shortcut> = Prefs.of(this).getString("shortcuts", "")!!.lines().mapNotNull {
        val p = it.split('\t')
        if (p.size == 3) Shortcut(p[0], p[1].toIntOrNull() ?: 0, p[2].toIntOrNull() ?: 0) else null
    }

    private fun save(list: List<Shortcut>) = Prefs.of(this).edit()
        .putString("shortcuts", list.joinToString("\n") { "${it.name}\t${it.mods}\t${it.usage}" }).apply()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        render()
    }

    private fun render() {
        val c = screen(R.string.shortcuts)
        c.button(R.string.disconnect) { Hid.disconnect(); finish() }
        c.label(getString(R.string.shortcut_note))
        val presets = listOf(
            "Ctrl+C" to (CTRL to 0x06), "Ctrl+V" to (CTRL to 0x19), "Ctrl+X" to (CTRL to 0x1B),
            "Ctrl+A" to (CTRL to 0x04), "Ctrl+Z" to (CTRL to 0x1D), "Alt+Tab" to (ALT to 0x2B),
            "Meta" to (META to 0), "Meta+Tab" to (META to 0x2B),
        )
        c.grid(2, presets.map { (name, k) -> name to { Hid.key(k.first, k.second) } })
        c.label(getString(R.string.media_and_nav), 18f)
        val consumer = listOf(
            R.string.nav_home to 0x223, R.string.nav_back to 0x224, R.string.play_pause to 0xCD,
            R.string.previous to 0xB6, R.string.next to 0xB5, R.string.volume_down to 0xEA,
            R.string.volume_up to 0xE9, R.string.mute to 0xE2,
        )
        c.grid(2, consumer.map { (res, usage) -> getString(res) to { Hid.consumer(usage) } })
        c.label(getString(R.string.custom_shortcuts), 18f)
        for (s in custom()) {
            c.button(s.name) { Hid.key(s.mods, s.usage) }.setOnLongClickListener {
                AlertDialog.Builder(this).setMessage(getString(R.string.delete_shortcut, s.name))
                    .setPositiveButton(R.string.delete) { _, _ -> save(custom() - s); render() }
                    .setNegativeButton(android.R.string.cancel, null).show()
                true
            }
        }
        c.button(R.string.add_shortcut) { add() }
    }

    private fun add() {
        val box = column().apply { setPadding(dp(16), 0, dp(16), 0) }
        val name = EditText(this).apply { setHint(R.string.name) }
        box.addView(name)
        val mods = listOf("Ctrl", "Shift", "Alt", "Meta").map { n -> CheckBox(this).apply { text = n }.also { box.addView(it) } }
        val keys = KEYS + ('A'..'Z').map { "$it" to 0x04 + (it - 'A') } + (1..9).map { "$it" to 0x1D + it } + ("0" to 0x27)
        val key = Spinner(this)
        key.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, keys.map { it.first })
        box.addView(key)
        AlertDialog.Builder(this).setTitle(R.string.add_shortcut).setView(box)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val m = mods.foldIndexed(0) { i, acc, b -> if (b.isChecked) acc or (1 shl i) else acc }
                val (label, usage) = keys[key.selectedItemPosition]
                val title = name.text.toString().replace(Regex("[\t\n]"), " ").trim().ifEmpty { label }
                save(custom() + Shortcut(title, m, usage))
                render()
            }
            .setNegativeButton(android.R.string.cancel, null).show()
    }
}
