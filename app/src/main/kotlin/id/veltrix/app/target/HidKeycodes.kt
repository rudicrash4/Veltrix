package id.veltrix.app.target

import android.view.KeyEvent

/** HID keyboard usages to Android key codes, for the Veltrix keyboard (unit tested). */
object HidKeycodes {
    fun keycode(usage: Int): Int? = when (usage) {
        in 0x04..0x1D -> KeyEvent.KEYCODE_A + (usage - 0x04)
        in 0x1E..0x26 -> KeyEvent.KEYCODE_1 + (usage - 0x1E)
        0x27 -> KeyEvent.KEYCODE_0
        0x28 -> KeyEvent.KEYCODE_ENTER
        0x29 -> KeyEvent.KEYCODE_ESCAPE
        0x2A -> KeyEvent.KEYCODE_DEL
        0x2B -> KeyEvent.KEYCODE_TAB
        0x2C -> KeyEvent.KEYCODE_SPACE
        0x2D -> KeyEvent.KEYCODE_MINUS
        0x2E -> KeyEvent.KEYCODE_EQUALS
        0x2F -> KeyEvent.KEYCODE_LEFT_BRACKET
        0x30 -> KeyEvent.KEYCODE_RIGHT_BRACKET
        0x31 -> KeyEvent.KEYCODE_BACKSLASH
        0x33 -> KeyEvent.KEYCODE_SEMICOLON
        0x34 -> KeyEvent.KEYCODE_APOSTROPHE
        0x35 -> KeyEvent.KEYCODE_GRAVE
        0x36 -> KeyEvent.KEYCODE_COMMA
        0x37 -> KeyEvent.KEYCODE_PERIOD
        0x38 -> KeyEvent.KEYCODE_SLASH
        0x39 -> KeyEvent.KEYCODE_CAPS_LOCK
        in 0x3A..0x45 -> KeyEvent.KEYCODE_F1 + (usage - 0x3A)
        0x46 -> KeyEvent.KEYCODE_SYSRQ
        0x49 -> KeyEvent.KEYCODE_INSERT
        0x4A -> KeyEvent.KEYCODE_MOVE_HOME
        0x4B -> KeyEvent.KEYCODE_PAGE_UP
        0x4C -> KeyEvent.KEYCODE_FORWARD_DEL
        0x4D -> KeyEvent.KEYCODE_MOVE_END
        0x4E -> KeyEvent.KEYCODE_PAGE_DOWN
        0x4F -> KeyEvent.KEYCODE_DPAD_RIGHT
        0x50 -> KeyEvent.KEYCODE_DPAD_LEFT
        0x51 -> KeyEvent.KEYCODE_DPAD_DOWN
        0x52 -> KeyEvent.KEYCODE_DPAD_UP
        0x65 -> KeyEvent.KEYCODE_MENU
        else -> null
    }

    /** HID modifier bits (1 Ctrl, 2 Shift, 4 Alt, 8 Meta) to an Android meta state. */
    fun metaState(modifiers: Int): Int {
        var state = 0
        if (modifiers and 1 != 0) state = state or KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        if (modifiers and 2 != 0) state = state or KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        if (modifiers and 4 != 0) state = state or KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON
        if (modifiers and 8 != 0) state = state or KeyEvent.META_META_ON or KeyEvent.META_META_LEFT_ON
        return state
    }
}
