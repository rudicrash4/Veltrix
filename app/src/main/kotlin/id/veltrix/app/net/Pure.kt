package id.veltrix.app.net

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

/** Android-free helpers (unit tested). */
data class QrLink(val host: String, val port: Int, val fingerprint: String, val token: String, val name: String) {
    fun build(): String =
        "veltrix://pair?h=$host&p=$port&fp=$fingerprint&t=$token&n=${URLEncoder.encode(name, "UTF-8")}"

    companion object {
        private val HOST = Regex("""(\d{1,3}\.){3}\d{1,3}""")

        fun parse(text: String): QrLink? = runCatching {
            val uri = URI(text.trim())
            require(uri.scheme == "veltrix" && uri.authority == "pair")
            val q = uri.rawQuery.split('&').associate {
                it.substringBefore('=') to URLDecoder.decode(it.substringAfter('=', ""), "UTF-8")
            }
            val link = QrLink(q.getValue("h"), q.getValue("p").toInt(), q.getValue("fp").lowercase(), q.getValue("t"), q["n"].orEmpty().take(64))
            require(HOST.matches(link.host) && isLocal(link.host))
            require(link.port in 1..65535)
            require(Regex("[0-9a-f]{64}").matches(link.fingerprint))
            require(Regex("[0-9a-f]{16,64}").matches(link.token))
            link
        }.getOrNull()

        /** Veltrix only connects to private or link-local IPv4 addresses. */
        fun isLocal(host: String): Boolean {
            val p = host.split('.').map { it.toIntOrNull() ?: return false }
            if (p.size != 4 || p.any { it !in 0..255 }) return false
            return p[0] == 10 || (p[0] == 172 && p[1] in 16..31) || (p[0] == 192 && p[1] == 168) ||
                (p[0] == 169 && p[1] == 254) || (p[0] == 100 && p[1] in 64..127)
        }
    }
}

/** At most `limit` failures per source in `windowMs`. */
class RateLimiter(private val limit: Int = 5, private val windowMs: Long = 60_000) {
    private val failures = HashMap<String, ArrayList<Long>>()

    @Synchronized
    fun allowed(source: String, now: Long): Boolean {
        val list = failures[source] ?: return true
        list.removeAll { now - it >= windowMs }
        if (list.isEmpty()) failures.remove(source)
        return list.size < limit
    }

    @Synchronized
    fun fail(source: String, now: Long) {
        if (failures.size > 256) failures.clear()
        failures.getOrPut(source) { ArrayList() }.add(now)
    }
}

/** Delays between automatic resume attempts; the target keeps the session resumable for 120 s. */
object Backoff {
    private val DELAYS = longArrayOf(500, 1500, 3000, 6000, 10000, 15000)
    /** null when the attempts are used up. `attempt` starts at 0. */
    fun delay(attempt: Int): Long? = DELAYS.getOrNull(attempt)
}

/** Bitrate control for the video sender: cut quickly when frames drop, recover slowly. */
class Bitrate(private val target: Int, private val floor: Int = 300_000) {
    var current = target
        private set
    private var changed = 0L

    /** Returns the new bitrate, or null if unchanged. */
    fun onFrame(dropped: Boolean, now: Long): Int? {
        val next = when {
            dropped && now - changed >= 1000 -> maxOf(minOf(floor, target), current / 10 * 7)
            !dropped && now - changed >= 4000 -> minOf(target, current + target / 10)
            else -> return null
        }
        if (next == current) return null
        current = next
        changed = now
        return next
    }
}

/**
 * Bounds how many video frames are on the way to the controller. Socket buffers can hold seconds of
 * video on a weak link; with acknowledgements the sender drops frames instead. Peers that never
 * acknowledge are not limited.
 */
class FrameWindow(private val limit: Int = 4, private val timeoutMs: Long = 2000) {
    private val pending = ArrayDeque<Pair<Long, Long>>()
    private var acking = false
    var lastRoundTripMs = 0L
        private set

    @Synchronized
    fun canSend(now: Long): Boolean {
        // A lost or never-decoded frame must not stall the stream.
        while (pending.isNotEmpty() && now - pending.first().second > timeoutMs) pending.removeFirst()
        return !acking || pending.size < limit
    }

    @Synchronized
    fun sent(pts: Long, now: Long) {
        if (pending.size >= 64) pending.removeFirst()
        pending.addLast(pts to now)
    }

    @Synchronized
    fun acked(pts: Long, now: Long) {
        acking = true
        while (pending.isNotEmpty() && pending.first().first <= pts) lastRoundTripMs = now - pending.removeFirst().second
    }

    @Synchronized
    fun reset() {
        pending.clear()
        acking = false
    }
}
