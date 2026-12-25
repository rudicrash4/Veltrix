package id.veltrix.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyStateTest {
    private val sent = ArrayList<Pair<Int, List<Int>>>()
    private val state = KeyState { m, u -> sent.add(m to u.toList()) }
    private val a = Key("A", 4)
    private val shift = Key("Shift", modifier = SHIFT)

    @Test fun tappedModifierLatchesForOneKey() {
        state.down(shift); state.up(shift)
        assertTrue(sent.isEmpty())
        state.down(a); state.up(a)
        assertEquals(listOf(SHIFT to listOf(4), 0 to emptyList<Int>()), sent)
    }

    @Test fun heldModifierActsNormally() {
        state.down(shift); state.down(a); state.up(a); state.up(shift)
        assertEquals(SHIFT to listOf(4), sent[0])
        assertEquals(0 to emptyList<Int>(), sent.last())
        assertEquals(0, state.latched)
    }

    @Test fun secondTapUnlatches() {
        repeat(2) { state.down(shift); state.up(shift) }
        assertEquals(0, state.latched)
    }

    @Test fun layoutsContainEverySupportedKey() {
        for (layout in listOf(PcLayout.landscape, PcLayout.portrait)) {
            val usages = layout.flatten().map { it.usage }.toSet()
            assertTrue(KEYS.all { it.second in usages })
            assertTrue((0x04..0x27).all { it in usages })
        }
    }
}
