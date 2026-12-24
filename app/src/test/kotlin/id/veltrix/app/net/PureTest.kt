package id.veltrix.app.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PureTest {
    private val link = QrLink("192.168.1.5", 4000, "ab".repeat(32), "0123456789abcdef", "HP Budi & co")

    @Test fun qrRoundTrip() = assertEquals(link, QrLink.parse(link.build()))

    @Test fun qrRejectsBadInput() {
        assertNull(QrLink.parse("https://example.com"))
        assertNull(QrLink.parse(link.copy(host = "8.8.8.8").build()))
        assertNull(QrLink.parse(link.copy(fingerprint = "xy").build()))
        assertNull(QrLink.parse(link.copy(port = 0).build()))
    }

    @Test fun localAddresses() {
        assertTrue(QrLink.isLocal("10.0.0.1"))
        assertTrue(QrLink.isLocal("172.31.0.1"))
        assertFalse(QrLink.isLocal("172.32.0.1"))
        assertFalse(QrLink.isLocal("evil.example"))
    }

    @Test fun rateLimit() {
        val limiter = RateLimiter(2, 100)
        limiter.fail("a", 0); limiter.fail("a", 1)
        assertFalse(limiter.allowed("a", 2))
        assertTrue(limiter.allowed("b", 2))
        assertTrue(limiter.allowed("a", 200))
    }

    @Test fun strings() {
        val bytes = payload { str("ééé", 4) }
        assertEquals("éé", java.nio.ByteBuffer.wrap(bytes).str())
        assertEquals("0aff", byteArrayOf(10, -1).hex())
        assertEquals(-1, "0aff".unhex()[1].toInt())
    }
}
