package id.veltrix.app.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.SurfaceTexture
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import id.veltrix.app.R
import id.veltrix.app.api.Controller
import id.veltrix.app.api.ControllerListener
import id.veltrix.app.api.LinkState
import id.veltrix.app.api.StreamState
import id.veltrix.app.core.NativeCore
import id.veltrix.app.net.ControllerClient
import kotlin.math.abs
import kotlin.math.min

/** Live preview with Direct Touch and Mouse Preview modes, switchable without reconnecting. */
class ScreenActivity : BaseActivity(), ControllerListener, TextureView.SurfaceTextureListener {
    private lateinit var client: Controller
    private lateinit var video: TextureView
    private lateinit var overlay: TouchOverlay
    private lateinit var status: TextView
    private var surface: Surface? = null
    private var frameW = 0
    private var frameH = 0
    private var started = false
    private var lost = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        client = ControllerClient.get(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        video = TextureView(this).apply { surfaceTextureListener = this@ScreenActivity }
        overlay = TouchOverlay(this, client)
        status = TextView(this).apply { textSize = 13f; setPadding(dp(8), 0, dp(8), 0) }
        build()
    }

    private fun build() {
        val stage = FrameLayout(this)
        (video.parent as? FrameLayout)?.removeAllViews()
        stage.addView(video, FrameLayout.LayoutParams(MATCH, MATCH, Gravity.CENTER))
        stage.addView(overlay, MATCH, MATCH)
        stage.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, orr, ob ->
            if (r - l != orr - ol || b - t != ob - ot) stage.post { fit() }
        }
        (status.parent as? LinearLayout)?.removeView(status)
        val root = column()
        val bar = LinearLayout(this)
        fun add(res: Int, action: (Button) -> Unit) = Button(this).also {
            it.setText(res); it.isAllCaps = false; it.textSize = 12f; it.minHeight = dp(48)
            it.setOnClickListener { _ -> action(it) }
            bar.addView(it, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        add(if (overlay.mouse) R.string.mode_mouse else R.string.mode_direct) {
            overlay.mouse = !overlay.mouse
            it.setText(if (overlay.mouse) R.string.mode_mouse else R.string.mode_direct)
        }
        add(R.string.nav_back) { client.nav(1) }
        add(R.string.nav_home) { client.nav(2) }
        add(R.string.recents) { client.nav(3) }
        add(R.string.quality) {
            val p = Prefs.of(this)
            p.edit().putInt("quality", if (p.getInt("quality", 480) == 480) 720 else 480).apply()
            restart()
        }
        add(R.string.disconnect) { client.disconnect() }
        root.addView(bar, MATCH, WRAP)
        root.addView(status, MATCH, WRAP)
        root.addView(stage, LinearLayout.LayoutParams(MATCH, 0, 1f))
        setRoot(root)
        immersive()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        fit()
        immersive()
    }

    /** Letterboxes the texture and the overlay mapping to the video aspect ratio. */
    private fun fit() {
        val parent = video.parent as? View ?: return
        if (frameW == 0 || parent.width == 0) return
        val scale = min(parent.width.toFloat() / frameW, parent.height.toFloat() / frameH)
        video.layoutParams = FrameLayout.LayoutParams((frameW * scale).toInt(), (frameH * scale).toInt(), Gravity.CENTER)
        overlay.frame(frameW, frameH)
    }

    private fun restart() {
        val s = surface ?: return
        if (!started) return
        val high = Prefs.of(this).getInt("quality", 480) == 720
        client.startStream(s, if (high) 720 else 480, if (high) 30 else 20, if (high) 4000 else 1500)
        status.text = getString(R.string.stream_starting, if (high) "720p" else "480p")
    }

    override fun onStart() { super.onStart(); client.addListener(this); started = true; restart() }

    override fun onStop() {
        started = false
        client.stopStream()
        client.removeListener(this)
        super.onStop()
    }

    override fun onDestroy() { surface?.release(); super.onDestroy() }

    override fun onSurfaceTextureAvailable(t: SurfaceTexture, width: Int, height: Int) { surface = Surface(t); restart() }
    override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, width: Int, height: Int) {}
    override fun onSurfaceTextureUpdated(t: SurfaceTexture) {}
    override fun onSurfaceTextureDestroyed(t: SurfaceTexture): Boolean {
        client.stopStream()
        surface?.release()
        surface = null
        return true
    }

    override fun onState(state: LinkState) {
        when (state) {
            is LinkState.Connected -> if (lost) { lost = false; restart() }
            is LinkState.Reconnecting -> { lost = true; status.text = getString(R.string.reconnecting, state.attempt) }
            else -> finish()
        }
    }

    override fun onRemoteError(code: Int) { status.setText(remoteErrorText(code)) }

    override fun onStream(state: StreamState) {
        status.setText(when (state) {
            StreamState.WAITING_CONSENT -> R.string.stream_consent
            StreamState.ACTIVE -> R.string.stream_active
            StreamState.DENIED -> R.string.stream_denied
            StreamState.OFF -> R.string.stream_off
        })
    }

    override fun onVideoSize(width: Int, height: Int) {
        frameW = width
        frameH = height
        fit()
    }
}

/** Turns touches into commands, either at the touched point or at a controller-side pointer. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
internal class TouchOverlay(context: Context, private val client: Controller) : View(context) {
    var mouse = false
        set(value) { field = value; invalidate() }
    private var frameW = 0
    private var frameH = 0
    private var cursorX = 0.5f
    private var cursorY = 0.5f
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.accent); strokeWidth = context.dp(2).toFloat() }
    private val points = ArrayList<Float>()
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var downTime = 0L
    private var lastTap = 0L
    private var moveStart = 0L
    private var moved = false
    private var twoFingers = false
    private var dragging = false

    init { contentDescription = context.getString(R.string.screen_control) }

    fun frame(w: Int, h: Int) { frameW = w; frameH = h; invalidate() }

    private fun map(x: Float, y: Float): FloatArray? = NativeCore.mapPoint(x, y, width, height, frameW, frameH)

    override fun onDraw(canvas: Canvas) {
        if (!mouse || frameW == 0) return
        val s = min(width.toFloat() / frameW, height.toFloat() / frameH)
        val x = (width - frameW * s) / 2 + cursorX * frameW * s
        val y = (height - frameH * s) / 2 + cursorY * frameH * s
        paint.style = Paint.Style.STROKE
        canvas.drawCircle(x, y, context.dp(10).toFloat(), paint)
        paint.style = Paint.Style.FILL
        canvas.drawCircle(x, y, context.dp(3).toFloat(), paint)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; lastX = e.x; lastY = e.y; downTime = e.eventTime
                moved = false; twoFingers = false
                points.clear()
                dragging = mouse && e.eventTime - lastTap < 250
                if (dragging) { points.add(cursorX); points.add(cursorY) } else map(e.x, e.y)?.let { points.add(it[0]); points.add(it[1]) }
            }
            MotionEvent.ACTION_POINTER_DOWN -> { twoFingers = true; moved = false; downX = e.getX(0); downY = e.getY(0); lastX = downX; lastY = downY }
            MotionEvent.ACTION_MOVE -> {
                if (!moved && (abs(e.x - downX) > slop || abs(e.y - downY) > slop)) { moved = true; moveStart = e.eventTime }
                if (!moved) return true
                if (twoFingers) return true
                if (mouse) {
                    cursorX = (cursorX + (e.x - lastX) / width).coerceIn(0f, 1f)
                    cursorY = (cursorY + (e.y - lastY) / height).coerceIn(0f, 1f)
                    if (dragging && points.size < 512) { points.add(cursorX); points.add(cursorY) }
                    invalidate()
                } else if (points.size < 512) {
                    map(e.x, e.y)?.let { points.add(it[0]); points.add(it[1]) }
                }
                lastX = e.x; lastY = e.y
            }
            // Two fingers: scroll by the travelled distance once a finger lifts.
            MotionEvent.ACTION_POINTER_UP -> if (e.pointerCount == 2) {
                val x = e.getX(0)
                val y = e.getY(0)
                val at = if (mouse) floatArrayOf(cursorX, cursorY) else map(downX, downY)
                if (at != null) {
                    if (moved) client.scroll(at[0], at[1], (x - downX) / width, (y - downY) / height)
                    else if (e.eventTime - downTime < 300) client.longPress(at[0], at[1])
                }
            }
            MotionEvent.ACTION_UP -> if (!twoFingers) finishGesture(e.eventTime)
        }
        return true
    }

    private fun finishGesture(time: Long) {
        val held = time - downTime
        if (mouse) {
            if (dragging && moved) client.stroke(points.toFloatArray(), (time - moveStart).toInt(), true)
            else if (!moved) {
                if (held > ViewConfiguration.getLongPressTimeout()) client.longPress(cursorX, cursorY)
                else { client.tap(cursorX, cursorY); lastTap = if (dragging) 0 else time }
            }
        } else if (!moved) {
            val at = map(downX, downY) ?: return
            if (held > ViewConfiguration.getLongPressTimeout()) client.longPress(at[0], at[1]) else client.tap(at[0], at[1])
        } else if (points.size >= 4) {
            // Holding still before moving means drag, otherwise swipe.
            val drag = moveStart - downTime > ViewConfiguration.getLongPressTimeout()
            client.stroke(points.toFloatArray(), (time - moveStart).toInt(), drag)
        }
    }
}
