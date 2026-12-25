package id.veltrix.app.ui

import kotlin.math.hypot

/** Android-free pointer helpers (unit tested). */
object PointerMath {
    /** Slow movement stays precise; fast swipes travel further. `speed` in dp per millisecond. */
    fun gain(sensitivity: Float, speed: Float): Float = sensitivity * (1f + ((speed - 0.3f) * 0.6f).coerceIn(0f, 1.2f))

    fun speed(dx: Float, dy: Float, millis: Long, density: Float): Float =
        hypot(dx, dy) / density / millis.coerceAtLeast(1)
}

/** Keeps sub-unit remainders so small movements are not lost. */
class Accumulator {
    private var rest = 0f
    fun add(value: Float): Int {
        rest += value
        val whole = rest.toInt()
        rest -= whole
        return whole
    }
}
