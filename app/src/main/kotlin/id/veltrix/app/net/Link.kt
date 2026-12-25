package id.veltrix.app.net

import id.veltrix.app.core.AppLog
import id.veltrix.app.core.NativeCore
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLSocket

/**
 * One TLS connection: a reader thread and a writer thread draining a bounded priority queue.
 * The writer sends a heartbeat after 3 s of idleness; 20 s without input drops the link.
 */
class Link(
    val socket: SSLSocket,
    private val maxFrame: Int,
    capacity: Int,
    @Volatile var onMessage: (Int, ByteBuffer) -> Unit,
    @Volatile var onClosed: () -> Unit,
) {
    private val queue = NativeCore.queueNew(capacity)
    private val seq = AtomicInteger()
    private val closed = AtomicBoolean()

    fun start() {
        Thread({ write() }, "veltrix-tx").start()
        Thread({ read() }, "veltrix-rx").start()
    }

    /** false when the lane is full or the link is closed. */
    fun send(type: Int, body: ByteArray = ByteArray(0)): Boolean {
        if (closed.get()) return false
        return try {
            NativeCore.queuePush(queue, Msg.priority(type), NativeCore.encodeFrame(type, seq.getAndIncrement(), body))
        } catch (e: IllegalArgumentException) {
            AppLog.add("dropped invalid outgoing message type=$type")
            false
        }
    }

    /** Flushes already queued frames (such as SESSION_STOP), then closes the socket. */
    fun close() {
        if (!closed.compareAndSet(false, true)) return
        NativeCore.queueClose(queue)
        onClosed()
    }

    private fun write() {
        try {
            val out = socket.outputStream
            while (true) {
                var frame = NativeCore.queuePop(queue, 3000)
                if (frame == null) {
                    if (closed.get()) break
                    frame = NativeCore.encodeFrame(Msg.HEARTBEAT, seq.getAndIncrement(), ByteArray(0))
                }
                out.write(frame)
                out.flush()
            }
        } catch (e: IOException) {
            AppLog.add("write failed: ${e.javaClass.simpleName}")
        } finally {
            close()
            NativeCore.queueFree(queue)
            runCatching { socket.close() }
        }
    }

    private fun read() {
        val decoder = NativeCore.decoderNew(maxFrame)
        try {
            socket.soTimeout = 20000
            val input = socket.inputStream
            val buffer = ByteArray(65536)
            while (!closed.get()) {
                val n = input.read(buffer)
                if (n < 0) break
                for (frame in NativeCore.decoderPush(decoder, buffer, n)) {
                    if (closed.get()) break
                    val type = frame[1].toInt() and 0xFF
                    if (type != Msg.HEARTBEAT) onMessage(type, ByteBuffer.wrap(frame, 6, frame.size - 6).slice())
                }
            }
        } catch (e: IOException) {
            if (!closed.get()) AppLog.add("connection lost: ${e.javaClass.simpleName}")
        } catch (e: RuntimeException) {
            AppLog.add("protocol error: ${e.javaClass.simpleName}")
        } finally {
            NativeCore.decoderFree(decoder)
            close()
        }
    }
}
