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
