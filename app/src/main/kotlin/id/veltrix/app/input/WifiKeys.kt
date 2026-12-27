package id.veltrix.app.input

/** How a HID key is carried over Wi-Fi (Android-free, unit tested). */
object WifiKeys {
    private const val DIGITS = "1234567890"
    private const val SHIFTED_DIGITS = "!@#$%^&*()"
    // Usages 0x2D..0x38; 0x32 does not exist on a US keyboard.
    private const val PUNCTUATION = "-=[]\\\u0000;'`,./"
    private const val SHIFTED = "_+{}|\u0000:\"~<>?"
    private const val CTRL = 1
    private const val SHIFT = 2
    private const val ALT = 4
    private const val META = 8

    /** The character a US keyboard would type, or null if the combination is not plain text. */
    fun text(modifiers: Int, usage: Int, capsLock: Boolean): String? {
        if (modifiers and (CTRL or ALT or META) != 0) return null
        val shift = modifiers and SHIFT != 0
        val c = when (usage) {
            in 0x04..0x1D -> ('a' + (usage - 0x04)).let { if (shift != capsLock) it.uppercaseChar() else it }
            in 0x1E..0x27 -> (if (shift) SHIFTED_DIGITS else DIGITS)[usage - 0x1E]
            0x2C -> ' '
            in 0x2D..0x38 -> (if (shift) SHIFTED else PUNCTUATION)[usage - 0x2D]
            else -> return null
        }
        return if (c == '\u0000') null else c.toString()
    }

    /** Usages newly pressed between two keyboard states. */
    fun pressed(before: IntArray, now: IntArray) = now.filter { it !in before }

    /** Keys that auto-repeat while held. */
    fun repeats(usage: Int) = usage == 0x2A || usage == 0x4C || usage in 0x4F..0x52

    /**
     * Works on a target that only has its Accessibility service: text, basic editing,
     * clipboard chords and a few system keys. Everything else needs the Veltrix keyboard.
     */
    fun basic(usage: Int) = usage in 0x04..0x27 || usage in 0x2C..0x38 ||
        usage in intArrayOf(0x28, 0x29, 0x2A, 0x2B, 0x4A, 0x4C, 0x4D, 0x4F, 0x50)

    /** KEY_ACTION code for targets that predate KEY_EVENT (0.2.0), or null. */
    fun legacy(modifiers: Int, usage: Int): Int? {
        if (modifiers and CTRL != 0) return when (usage) { 0x04 -> 11; 0x06 -> 12; 0x1B -> 13; 0x19 -> 14; else -> null }
        return when (usage) {
            0x28 -> 1; 0x2A -> 2; 0x4C -> 3; 0x2B -> 4; 0x50 -> 5; 0x4F -> 6
            0x52 -> 7; 0x51 -> 8; 0x4A -> 9; 0x4D -> 10; else -> null
        }
    }
}
