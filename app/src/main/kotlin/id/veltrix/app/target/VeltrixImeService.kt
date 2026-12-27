package id.veltrix.app.target

import android.annotation.SuppressLint
import android.inputmethodservice.InputMethodService
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import id.veltrix.app.R

/** Minimal keyboard that commits text sent by the paired controller. */
class VeltrixImeService : InputMethodService() {
    override fun onCreateInputView(): View = Button(this).apply {
        setText(R.string.ime_switch)
        isAllCaps = false
        setOnClickListener { getSystemService(InputMethodManager::class.java).showInputMethodPicker() }
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        instance = this
        TargetController.capabilitiesChanged()
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        TargetController.capabilitiesChanged()
        super.onDestroy()
    }

    /** false when no text field is connected. */
    fun type(value: String): Boolean = currentInputStarted && currentInputConnection?.commitText(value, 1) == true

    fun key(action: Int): Boolean {
        val ic = currentInputConnection
        if (ic == null || !currentInputStarted) return false
        val code = when (action) {
            1 -> KeyEvent.KEYCODE_ENTER; 2 -> KeyEvent.KEYCODE_DEL; 3 -> KeyEvent.KEYCODE_FORWARD_DEL
            4 -> KeyEvent.KEYCODE_TAB; 5 -> KeyEvent.KEYCODE_DPAD_LEFT; 6 -> KeyEvent.KEYCODE_DPAD_RIGHT
            7 -> KeyEvent.KEYCODE_DPAD_UP; 8 -> KeyEvent.KEYCODE_DPAD_DOWN
            9 -> KeyEvent.KEYCODE_MOVE_HOME; 10 -> KeyEvent.KEYCODE_MOVE_END
            11 -> return ic.performContextMenuAction(android.R.id.selectAll)
            12 -> return ic.performContextMenuAction(android.R.id.copy)
            13 -> return ic.performContextMenuAction(android.R.id.cut)
            14 -> return ic.performContextMenuAction(android.R.id.paste)
            else -> return false
        }
        if (action == 1) return sendDefaultEditorAction(true) || ic.commitText("\n", 1)
        sendDownUpKeyEvents(code)
        return true
    }

    /** A hardware-style key press with modifiers, delivered to the focused field. */
    fun keyEvent(usage: Int, modifiers: Int): Boolean {
        val ic = currentInputConnection
        if (ic == null || !currentInputStarted) return false
        val code = HidKeycodes.keycode(usage) ?: return false
        if (code == KeyEvent.KEYCODE_ENTER && modifiers == 0) return key(1)
        val meta = HidKeycodes.metaState(modifiers)
        val now = android.os.SystemClock.uptimeMillis()
        fun event(action: Int) = KeyEvent(now, android.os.SystemClock.uptimeMillis(), action, code, 0, meta,
            android.view.KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE)
        return ic.sendKeyEvent(event(KeyEvent.ACTION_DOWN)) && ic.sendKeyEvent(event(KeyEvent.ACTION_UP))
    }

    companion object {
        @SuppressLint("StaticFieldLeak") // cleared in onDestroy
        var instance: VeltrixImeService? = null
            private set
    }
}
