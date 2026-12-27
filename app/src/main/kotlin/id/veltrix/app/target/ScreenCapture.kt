package id.veltrix.app.target

import android.content.Context
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.Display
import android.view.Surface
import id.veltrix.app.core.AppLog
import id.veltrix.app.net.Bitrate
import id.veltrix.app.net.FrameWindow
import id.veltrix.app.net.Link
import id.veltrix.app.net.Msg
import id.veltrix.app.net.payload

data class StreamConfig(val shortSide: Int, val fps: Int, val bitrateKbps: Int)

/**
 * MediaProjection -> H.264. One virtual display per projection; rotation or a new request swaps the
 * encoder surface. All methods except release() are called on the main thread.
 */
class ScreenCapture(
    context: Context,
    private val projection: MediaProjection,
    private val onStopped: () -> Unit,
) {
    private val displays = context.getSystemService(DisplayManager::class.java)
    private val densityDpi = context.resources.displayMetrics.densityDpi
    private val thread = HandlerThread("veltrix-enc").apply { start() }
    private val codecHandler = Handler(thread.looper)
    private val main = Handler(context.mainLooper)
    private var virtual: VirtualDisplay? = null
    private var codec: MediaCodec? = null
    private var surface: Surface? = null
    private var link: Link? = null
    private var config: StreamConfig? = null
    private var size = Point()

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() { onStopped() }
    }
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) {}
        override fun onDisplayRemoved(id: Int) {}
        override fun onDisplayChanged(id: Int) {
            if (id == Display.DEFAULT_DISPLAY && config != null && realSize() != size) restart()
        }
    }

    init {
        projection.registerCallback(projectionCallback, main)
        displays.registerDisplayListener(displayListener, main)
    }

    @Suppress("DEPRECATION")
    private fun realSize() = Point().also { displays.getDisplay(Display.DEFAULT_DISPLAY).getRealSize(it) }

    fun start(link: Link, config: StreamConfig): Boolean {
        window.reset()
        this.link = link
        this.config = config
        restarts = 0
        return restart()
    }

    private fun restart(): Boolean {
        val config = config ?: return false
        val link = link ?: return false
        stopEncoder()
        size = realSize()
        val scale = minOf(1f, config.shortSide.toFloat() / minOf(size.x, size.y))
        val width = ((size.x * scale).toInt() / 16 * 16).coerceAtLeast(16)
        val height = ((size.y * scale).toInt() / 16 * 16).coerceAtLeast(16)
        return try {
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, config.bitrateKbps * 1000)
                setInteger(MediaFormat.KEY_FRAME_RATE, config.fps)
                setFloat(MediaFormat.KEY_MAX_FPS_TO_ENCODER, config.fps.toFloat())
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
                setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 500_000L)
                setInteger(MediaFormat.KEY_LATENCY, 1)
                setInteger(MediaFormat.KEY_PRIORITY, 0)
            }
            val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            codec = encoder
            encoder.setCallback(Output(link, width, height, config.bitrateKbps * 1000), codecHandler)
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val input = encoder.createInputSurface()
            surface = input
            encoder.start()
            val display = virtual
            if (display == null) {
                virtual = projection.createVirtualDisplay("Veltrix", width, height, densityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, input, null, null)
            } else {
                display.resize(width, height, densityDpi)
                display.surface = input
            }
            true
        } catch (e: Exception) {
            AppLog.add("screen capture failed: ${e.javaClass.simpleName}")
            stopEncoder()
            false
        }
    }

    private var restarts = 0
    /** Frames sent but not yet acknowledged by the controller. */
    val window = FrameWindow()
    private var dropped = 0
    private var reported = 0L

    private inner class Output(private val link: Link, private val width: Int, private val height: Int, bitrate: Int) : MediaCodec.Callback() {
        private var waitKey = false
        private val rate = Bitrate(bitrate)

        override fun onInputBufferAvailable(c: MediaCodec, index: Int) {}
        override fun onOutputFormatChanged(c: MediaCodec, format: MediaFormat) {}
        override fun onError(c: MediaCodec, e: MediaCodec.CodecException) {
            AppLog.add("encoder error ${e.errorCode}")
            main.post { if (config != null && restarts++ < 2) restart() }
        }

        override fun onOutputBufferAvailable(c: MediaCodec, index: Int, info: MediaCodec.BufferInfo) {
            try {
                val buffer = c.getOutputBuffer(index) ?: return
                val data = ByteArray(info.size)
                buffer.position(info.offset)
                buffer.get(data)
                c.releaseOutputBuffer(index, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                    link.send(Msg.VIDEO_CONFIG, payload { writeShort(width); writeShort(height); writeInt(data.size); write(data) })
                    return
                }
                val key = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
                if (data.isEmpty() || (waitKey && !key)) return
                val now = SystemClock.elapsedRealtime()
                val sent = data.size < Msg.MAX_VIDEO - 64 && window.canSend(now) &&
                    link.send(Msg.VIDEO_FRAME, payload { writeByte(if (key) 1 else 0); writeLong(info.presentationTimeUs); write(data) })
                if (sent) window.sent(info.presentationTimeUs, now) else dropped++
                if (now - reported >= 10_000) {
                    AppLog.add("video round trip ${window.lastRoundTripMs} ms, dropped $dropped")
                    reported = now
                    dropped = 0
                }
                // A full queue means the network is behind: skip to a fresh keyframe instead of building lag.
                if (!sent && !waitKey) c.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) })
                waitKey = !sent
                rate.onFrame(!sent, now)?.let {
                    c.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE, it) })
                }
            } catch (e: IllegalStateException) {
                // Encoder released while a callback was in flight.
            }
        }
    }

    /** Pauses capture; the projection is kept so the controller can resume without a new consent. */
    fun pause() {
        config = null
        link = null
        stopEncoder()
    }

    private fun stopEncoder() {
        runCatching { virtual?.surface = null }
        runCatching { codec?.stop() }
        codec?.release()
        codec = null
        surface?.release()
        surface = null
    }

    fun release() {
        displays.unregisterDisplayListener(displayListener)
        pause()
        virtual?.release()
        virtual = null
        projection.unregisterCallback(projectionCallback)
        runCatching { projection.stop() }
        thread.quitSafely()
    }
}
