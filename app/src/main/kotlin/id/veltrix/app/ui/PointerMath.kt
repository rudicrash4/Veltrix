package id.veltrix.app.ui

import kotlin.math.hypot

/** Android-free pointer helpers (unit tested). */
object PointerMath {
    /**
     * Slow movement stays precise; with acceleration a fast swipe rises smoothly to `fast` times the
     * slow gain. `speed` in dp per millisecond.
     */
    fun gain(sensitivity: Float, speed: Float, fast: Float = 2.2f, acceleration: Boolean = true): Float {
        if (!acceleration) return sensitivity
        return sensitivity * (1f + (fast - 1f) * ((speed - 0.3f) / 2f).coerceIn(0f, 1f))
    }

    fun speed(dx: Float, dy: Float, millis: Long, density: Float): Float =
        hypot(dx, dy) / density / millis.coerceAtLeast(1)
}

/** Largest 3:4 (width:height) pad inside the space left beside the strip and above the buttons. */
fun padSize(width: Int, height: Int, strip: Int, bar: Int, gap: Int): Pair<Int, Int> {
    val unit = (minOf(width - strip - gap, (height - bar - gap) * 3 / 4) / 3).coerceAtLeast(0)
    return unit * 3 to unit * 4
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
