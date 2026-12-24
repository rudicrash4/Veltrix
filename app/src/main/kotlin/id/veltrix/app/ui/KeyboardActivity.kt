package id.veltrix.app.ui

import android.annotation.SuppressLint
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import id.veltrix.app.R
import id.veltrix.app.bt.Hid

/** PC keyboard over Bluetooth HID: compact grid in portrait, full layout in landscape. */
class KeyboardActivity : BaseActivity() {
    private val state = KeyState(Hid::keys)
    private val modifierButtons = ArrayList<Pair<Button, Int>>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        build(resources.configuration)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        state.clear()
        build(newConfig)
    }

    private fun build(config: Configuration) {
        val landscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE
        modifierButtons.clear()
        val root = column().apply { setPadding(dp(4), 0, dp(4), dp(4)) }
        val bar = LinearLayout(this)
        fun top(res: Int, action: () -> Unit) = bar.addView(Button(this).apply {
            setText(res); isAllCaps = false; textSize = 12f; minHeight = 0; minimumHeight = dp(40)
            setOnClickListener { action() }
        }, LinearLayout.LayoutParams(0, dp(if (landscape) 40 else 48), 1f))
        top(R.string.rotate) {
            requestedOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
            else ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE
        }
        top(R.string.shortcuts) { startActivity(android.content.Intent(this, ShortcutsActivity::class.java)) }
        top(R.string.disconnect) { Hid.disconnect(); finish() }
        root.addView(bar, MATCH, WRAP)
        if (!landscape) {
            root.label(getString(R.string.layout_note), 12f)
            root.addView(phoneInput(), MATCH, WRAP)
        }
        val keys = column()
        for (row in if (landscape) PcLayout.landscape else PcLayout.portrait) {
            val line = LinearLayout(this).apply { isBaselineAligned = false }
            for (key in row) line.addView(keyButton(key, landscape), LinearLayout.LayoutParams(0, MATCH, key.weight))
            keys.addView(line, LinearLayout.LayoutParams(MATCH, 0, 1f))
        }
        root.addView(keys, LinearLayout.LayoutParams(MATCH, 0, 1f))
        setRoot(root)
        immersive()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun keyButton(key: Key, landscape: Boolean) = Button(this).apply {
        text = key.label
        isAllCaps = false
        setTextSize(TypedValue.COMPLEX_UNIT_SP, if (key.label.length > 2) 10f else if (landscape) 12f else 14f)
        setPadding(0, 0, 0, 0)
        minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
        if (key.modifier != 0) modifierButtons.add(this to key.modifier)
        // Separate views receive separate fingers, so chords such as Ctrl+Shift+Esc work.
        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { v.isPressed = true; v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); state.down(key) }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { v.isPressed = false; state.up(key); showLatched() }
            }
            true
        }
    }

    private fun showLatched() = modifierButtons.forEach { (button, mask) ->
        button.isActivated = state.latched and mask != 0
        button.setTextColor(getColor(if (button.isActivated) R.color.accent else R.color.text))
    }

    /** Typing with the phone's own keyboard, sent live. */
    private fun phoneInput() = EditText(this).apply {
        setHint(R.string.type_here)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        isSaveEnabled = false
        addTextChangedListener(object : TextWatcher {
            private var before = ""
            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) { before = s.toString() }
            override fun onTextChanged(s: CharSequence, start: Int, b: Int, count: Int) {}
            override fun afterTextChanged(s: Editable) {
                val now = s.toString()
                val same = now.commonPrefixWith(before).length
                repeat(before.length - same) { Hid.key(state.latched, 0x2A) }
                if (Hid.type(now.substring(same)) > 0) Toast.makeText(context, R.string.untypeable, Toast.LENGTH_SHORT).show()
            }
        })
    }

    override fun onStop() {
        state.clear()
        Hid.releaseAll()
        super.onStop()
    }
}
