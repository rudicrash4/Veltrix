package id.veltrix.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PointerMathTest {
    @Test fun gainIsLinearWhenSlowAndBounded() {
        assertEquals(1.5f, PointerMath.gain(1.5f, 0.1f), 0.001f)
        assertTrue(PointerMath.gain(1f, 1f) > 1f)
        assertEquals(2.2f, PointerMath.gain(1f, 100f), 0.001f)
    }

    @Test fun accumulatorKeepsRemainders() {
        val a = Accumulator()
        assertEquals(10, (1..40).sumOf { a.add(0.25f) })
        assertEquals(-1, a.add(-1.5f))
    }

    @Test fun speed() = assertEquals(1f, PointerMath.speed(20f, 0f, 10, 2f), 0.001f)
}
