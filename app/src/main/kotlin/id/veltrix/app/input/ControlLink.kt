package id.veltrix.app.input

/** What a control surface can send, whatever the transport. Call on the main thread. */
interface ControlLink {
    fun move(dx: Int, dy: Int)
    fun button(mask: Int, down: Boolean)
    fun click(mask: Int) { button(mask, true); button(mask, false) }
    /** Positive scrolls up, like a mouse wheel. */
    fun scroll(steps: Int)
    /** Horizontal wheel, positive to the right. */
    fun pan(steps: Int) {}
    /** Full keyboard state: held modifiers and up to six pressed HID usages. */
    fun keys(modifiers: Int, usages: IntArray)
    /** One key press and release. */
    fun key(modifiers: Int, usage: Int) {
        keys(modifiers, if (usage == 0) IntArray(0) else intArrayOf(usage))
        keys(0, IntArray(0))
    }
    /** Returns the number of characters that could not be sent. */
    fun type(text: String): Int
    /** HID consumer usage (media, home, back). */
    fun consumer(usage: Int)
    fun releaseAll()
}
