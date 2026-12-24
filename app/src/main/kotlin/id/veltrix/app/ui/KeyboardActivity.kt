package id.veltrix.app.ui

import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import id.veltrix.app.R
import id.veltrix.app.bt.Hid

class KeyboardActivity : BaseActivity() {
    private val modifiers = ArrayList<CheckBox>()

    private fun mask() = modifiers.foldIndexed(0) { i, m, box -> if (box.isChecked) m or (1 shl i) else m }

    private fun press(usage: Int) {
        Hid.key(mask(), usage)
        modifiers.forEach { it.isChecked = false }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val c = screen(R.string.keyboard)
        c.button(R.string.disconnect) { Hid.disconnect(); finish() }
        c.label(getString(R.string.layout_note))
        val input = EditText(this).apply {
            setHint(R.string.type_here)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            isSaveEnabled = false
        }
        c.addView(input, MATCH, WRAP)
        input.addTextChangedListener(object : TextWatcher {
            private var before = ""
            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) { before = s.toString() }
            override fun onTextChanged(s: CharSequence, start: Int, b: Int, count: Int) {}
            override fun afterTextChanged(s: Editable) {
                val now = s.toString()
                val same = now.commonPrefixWith(before).length
                repeat(before.length - same) { Hid.key(0, 0x2A) }
                val added = now.substring(same)
                val m = mask()
                if (m != 0 && added.isNotEmpty()) {
                    // A sticky modifier turns the next character into a combination.
                    val code = id.veltrix.app.core.NativeCore.textToHid(added).last()
                    if (code >= 0) press(code and 0xFF)
                } else if (Hid.type(added) > 0) {
                    Toast.makeText(this@KeyboardActivity, R.string.untypeable, Toast.LENGTH_SHORT).show()
                }
            }
        })
        val row = LinearLayout(this)
        for (name in listOf("Ctrl", "Shift", "Alt", "Meta")) {
            val box = CheckBox(this).apply { text = name; minHeight = dp(48) }
            modifiers.add(box)
            row.addView(box, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        c.addView(row, MATCH, WRAP)
        c.grid(3, KEYS.map { (name, usage) -> name to { press(usage) } })
    }

    override fun onStop() {
        Hid.releaseAll()
        super.onStop()
    }
}
