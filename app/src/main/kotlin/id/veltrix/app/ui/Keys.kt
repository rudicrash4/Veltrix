package id.veltrix.app.ui

const val CTRL = 1
const val SHIFT = 2
const val ALT = 4
const val META = 8

/** HID keyboard usages by label. */
val KEYS: List<Pair<String, Int>> = listOf(
    "Esc" to 0x29, "Tab" to 0x2B, "Enter" to 0x28, "Backspace" to 0x2A, "Delete" to 0x4C, "Space" to 0x2C,
    "Home" to 0x4A, "Up" to 0x52, "End" to 0x4D, "Left" to 0x50, "Down" to 0x51, "Right" to 0x4F,
    "PgUp" to 0x4B, "PgDn" to 0x4E, "Insert" to 0x49, "PrtSc" to 0x46, "CapsLock" to 0x39, "Menu" to 0x65,
) + (1..12).map { "F$it" to 0x39 + it }
