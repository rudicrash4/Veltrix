package id.veltrix.app.input

import id.veltrix.app.bt.HostKind
import id.veltrix.app.bt.hostKind
import id.veltrix.app.net.FrameWindow
import id.veltrix.app.target.HidKeycodes
import id.veltrix.app.ui.FN
import id.veltrix.app.ui.FnLayer
import id.veltrix.app.ui.Key
import id.veltrix.app.ui.KeyState
import id.veltrix.app.ui.PointerMath
import id.veltrix.app.ui.padSize
import id.veltrix.app.usb.Aoa
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InputTest {
    private fun queue() = ReportQueue { b, x, y, w, p -> byteArrayOf(b.toByte(), x.toByte(), y.toByte(), w.toByte(), p.toByte()) }
    private fun ReportQueue.all() = generateSequence { take() }.map { it.body.map(Byte::toInt) }.toList()

    @Test fun motionMergesUntilSent() {
        val q = queue()
        repeat(10) { q.move(5, -2, 0) }
        assertEquals(listOf(listOf(0, 50, -20, 0, 0)), q.all())
    }

    @Test fun backlogIsBoundedAndSplit() {
        val q = queue()
        q.move(10_000, 0, 100, -100)
        val reports = q.all()
        assertEquals(381, reports.sumOf { it[1] })
        assertEquals(12, reports.sumOf { it[3] })
        assertEquals(-12, reports.sumOf { it[4] })
        assertTrue(reports.all { it[1] <= 127 && it[3] <= 2 && it[4] >= -2 })
    }

    @Test fun clickKeepsItsPlaceBetweenMoves() {
        val q = queue()
        q.move(3, 0, 0)
        q.button(1, true)
        q.button(1, false)
        q.move(4, 0, 0)
        assertEquals(
            listOf(listOf(0, 3, 0, 0, 0), listOf(1, 0, 0, 0, 0), listOf(0, 0, 0, 0, 0), listOf(0, 4, 0, 0, 0)), q.all())
    }

    @Test fun unsentReportsAreNotLost() {
        val q = queue()
        q.button(1, true); q.button(1, false)
        val press = q.take()!!
        q.retry(press)
        assertEquals("the press still goes first", listOf(1, 0), q.all().map { it[0] })
        q.move(10, 0, 0)
        val motion = q.take()!!
        q.move(5, 0, 0)
        q.retry(motion)
        assertEquals("unsent motion merges with newer motion", listOf(listOf(0, 15, 0, 0, 0)), q.all())
    }

    @Test fun modifiersApplyToClicks() {
        val sent = ArrayList<List<Int>>()
        val state = KeyState { m, u -> sent.add(listOf(m) + u.toList()) }
        val ctrl = Key("Ctrl", modifier = 1)
        // Held finger.
        state.down(ctrl); state.attach(); state.detach(); state.up(ctrl)
        assertEquals(listOf(listOf(1), listOf(1), listOf(0)), sent)
        // Latched by a tap, used up by one click.
        sent.clear()
        state.down(ctrl); state.up(ctrl)
        state.attach(); state.detach()
        assertEquals(listOf(listOf(1), listOf(0)), sent)
        assertEquals(0, state.latched)
        // Nothing held: a click sends no keyboard report.
        sent.clear()
        state.attach(); state.detach()
        assertTrue(sent.isEmpty())
    }

    @Test fun padKeepsThreeByFour() {
        for ((w, h) in listOf(1000 to 1800, 2000 to 900, 500 to 4000, 301 to 403)) {
            val (pw, ph) = padSize(w, h, 100, 120, 10)
            assertEquals(pw * 4, ph * 3)
            assertTrue(pw + 110 <= w && ph + 130 <= h)
        }
        assertEquals(0 to 0, padSize(50, 50, 100, 120, 10))
    }

    @Test fun pointerGainFollowsSettings() {
        assertEquals(1.5f, PointerMath.gain(1.5f, 50f, 3f, false), 0.001f)
        assertEquals(4.5f, PointerMath.gain(1.5f, 50f, 3f, true), 0.001f)
        assertEquals(1.5f, PointerMath.gain(1.5f, 0.2f, 3f, true), 0.001f)
    }

    @Test fun clearForgetsEverything() {
        val q = queue()
        q.button(1, true); q.move(1, 1, 1, 1); q.clear()
        assertNull(q.take())
        assertEquals(0, q.buttons)
    }

    @Test fun wifiText() {
        assertEquals("a", WifiKeys.text(0, 0x04, false))
        assertEquals("A", WifiKeys.text(2, 0x04, false))
        assertEquals("a", WifiKeys.text(2, 0x04, true))
        assertEquals("!", WifiKeys.text(2, 0x1E, false))
        assertEquals("?", WifiKeys.text(2, 0x38, false))
        assertNull(WifiKeys.text(1, 0x04, false))
        assertNull(WifiKeys.text(0, 0x3A, false))
    }

    @Test fun wifiSupportAndLegacyCodes() {
        assertTrue(WifiKeys.basic(0x2A))
        assertFalse(WifiKeys.basic(0x3A))
        assertEquals(2, WifiKeys.legacy(0, 0x2A))
        assertEquals(12, WifiKeys.legacy(1, 0x06))
        assertNull(WifiKeys.legacy(0, 0x3A))
        assertEquals(listOf(5), WifiKeys.pressed(intArrayOf(4), intArrayOf(4, 5)))
    }

    @Test fun usbDescriptorIsUploadedInChunks() {
        val descriptor = ByteArray(150) { it.toByte() }
        val requests = Aoa.register(descriptor)
        assertEquals(Aoa.REGISTER_HID, requests[0].request)
        assertEquals(150, requests[0].index)
        assertEquals(listOf(0, 64, 128), requests.drop(1).map { it.index })
        assertArrayEquals(descriptor, requests.drop(1).fold(ByteArray(0)) { all, r -> all + r.data })
        assertArrayEquals(byteArrayOf(2, 9), Aoa.event(2, byteArrayOf(9)).data)
    }

    @Test fun usbProtocolVersion() {
        assertTrue(Aoa.supportsHid(byteArrayOf(2, 0), 2))
        assertFalse(Aoa.supportsHid(byteArrayOf(1, 0), 2))
        assertFalse(Aoa.supportsHid(byteArrayOf(2, 0), -1))
    }

    @Test fun videoWindowLimitsOnlyAcknowledgingPeers() {
        val w = FrameWindow(limit = 2, timeoutMs = 100)
        repeat(5) { w.sent(it.toLong(), 0) }
        assertTrue("old peer", w.canSend(1))
        w.acked(4, 10)
        assertEquals(10, w.lastRoundTripMs)
        w.sent(5, 20); w.sent(6, 20)
        assertFalse(w.canSend(30))
        assertTrue("lost frames expire", w.canSend(121))
    }

    @Test fun fnLayerSendsMediaAndNavigation() {
        val sent = ArrayList<List<Int>>()
        val media = ArrayList<Int>()
        val state = KeyState({ media.add(it) }) { m, u -> sent.add(listOf(m) + u.toList()) }
        val fn = Key("Fn", modifier = FN)
        fun tap(key: Key) { state.down(key); state.up(key) }
        tap(fn); tap(Key("F1", 0x3A))
        assertEquals(listOf(0xE2), media)
        assertTrue(sent.isEmpty())
        tap(fn); tap(Key("Left", 0x50))
        assertEquals(listOf(listOf(0, 0x4A), listOf(0)), sent)
        assertEquals(0x4C, FnLayer.key(0x2A))
    }

    @Test fun keycodesAndHostKinds() {
        assertEquals(android.view.KeyEvent.KEYCODE_A, HidKeycodes.keycode(0x04))
        assertEquals(android.view.KeyEvent.KEYCODE_F12, HidKeycodes.keycode(0x45))
        assertNull(HidKeycodes.keycode(0xE0))
        assertEquals(HostKind.HOST, hostKind(0x0100))
        assertEquals(HostKind.UNKNOWN, hostKind(null))
        assertEquals(HostKind.OTHER, hostKind(0x0400))
    }
}
