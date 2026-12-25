package id.veltrix.app.net

import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import id.veltrix.app.core.AppLog
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** H.264 decoder rendering straight to a Surface; drops to the next keyframe when it cannot keep up. */
class VideoDecoder(surface: Surface, width: Int, height: Int, csd: ByteArray) {
    private val thread = HandlerThread("veltrix-dec").apply { start() }
    private val inputs = LinkedBlockingQueue<Int>()
    private val codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
    private var needKey = true
    @Volatile private var released = false

    init {
        codec.setCallback(object : MediaCodec.Callback() {
            override fun onInputBufferAvailable(c: MediaCodec, index: Int) { inputs.offer(index) }
            override fun onOutputBufferAvailable(c: MediaCodec, index: Int, info: MediaCodec.BufferInfo) {
                if (!released) runCatching { c.releaseOutputBuffer(index, true) }
            }
            override fun onError(c: MediaCodec, e: MediaCodec.CodecException) { AppLog.add("decoder error ${e.errorCode}") }
            override fun onOutputFormatChanged(c: MediaCodec, format: MediaFormat) {}
        }, Handler(thread.looper))
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height)
        format.setByteBuffer("csd-0", java.nio.ByteBuffer.wrap(csd))
        if (android.os.Build.VERSION.SDK_INT >= 30) format.setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
        format.setInteger(MediaFormat.KEY_PRIORITY, 0)
        codec.configure(format, surface, null, 0)
        codec.start()
    }

    @Synchronized
    fun feed(data: ByteArray, key: Boolean, ptsUs: Long) {
        if (released || (needKey && !key)) return
        try {
            val index = inputs.poll(50, TimeUnit.MILLISECONDS)
            val buffer = index?.let { codec.getInputBuffer(it) }
            if (index == null || buffer == null || data.size > buffer.capacity()) {
                index?.let { inputs.offer(it) }
                needKey = true
                return
            }
            buffer.put(data)
            codec.queueInputBuffer(index, 0, data.size, ptsUs, 0)
            needKey = false
        } catch (e: IllegalStateException) {
            needKey = true
        }
    }

    @Synchronized
    fun release() {
        if (released) return
        released = true
        runCatching { codec.stop() }
        codec.release()
        thread.quitSafely()
    }
}
