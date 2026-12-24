package id.veltrix.app.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.Button
import android.widget.LinearLayout
import id.veltrix.app.R
import kotlin.math.abs

/** Where trackpad input goes: Bluetooth HID reports or Wi-Fi pointer messages. */
interface PointerSink {
    fun move(dx: Int, dy: Int)
    fun button(mask: Int, down: Boolean)
    fun click(mask: Int) { button(mask, true); button(mask, false) }
    /** Positive scrolls up, like a mouse wheel. */
    fun scroll(steps: Int)
}

/** Rectangular touchpad, side scroll strip and three hold-capable buttons. */
fun Context.trackpadPanel(sink: PointerSink, buttons: List<Pair<Int, Int>>): LinearLayout {
    val panel = column().apply { setPadding(dp(8), dp(4), dp(8), dp(8)) }
    val sensitivity = Prefs.of(this).getInt("sensitivity", 15) / 10f
    val row = LinearLayout(this)
    row.addView(TrackpadView(this, sink, sensitivity), LinearLayout.LayoutParams(0, MATCH, 1f))
    row.addView(ScrollStrip(this, sink), LinearLayout.LayoutParams(dp(56), MATCH).apply { marginStart = dp(8) })
    panel.addView(row, LinearLayout.LayoutParams(MATCH, 0, 1f))
    val bar = LinearLayout(this)
    for ((label, mask) in buttons) bar.addView(holdButton(label, mask, sink), LinearLayout.LayoutParams(0, dp(64), 1f))
    panel.addView(bar, MATCH, WRAP)
    return panel
}

@SuppressLint("ClickableViewAccessibility")
private fun Context.holdButton(label: Int, mask: Int, sink: PointerSink) = Button(this).apply {
    setText(label)
    isAllCaps = false
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { v.isPressed = true; v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); sink.button(mask, true) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { v.isPressed = false; sink.button(mask, false) }
        }
        true
    }
}

/** Move, tap, two-finger tap (right click), two-finger scroll, tap-then-drag (hold). */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
internal class TrackpadView(context: Context, private val sink: PointerSink, private val sensitivity: Float) : View(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop / 2
    private val density = resources.displayMetrics.density
    private val restX = Accumulator()
    private val restY = Accumulator()
    private val restScroll = Accumulator()
    private var id = -1
    private var lastX = 0f
    private var lastY = 0f
    private var lastTime = 0L
    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    private var lastTap = 0L
    private var fingers = 0
    private var moved = false
    private var dragging = false

    init {
        contentDescription = context.getString(R.string.touchpad)
        setBackgroundResource(R.drawable.pad)
    }

    private fun anchor(e: MotionEvent, index: Int) {
        id = e.getPointerId(index)
        lastX = e.getX(index); lastY = e.getY(index); lastTime = e.eventTime
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                anchor(e, 0)
                downX = e.x; downY = e.y; downTime = e.eventTime
                fingers = 1; moved = false
                dragging = e.eventTime - lastTap < 250
                if (dragging) sink.button(1, true)
            }
            MotionEvent.ACTION_POINTER_DOWN -> fingers = maxOf(fingers, e.pointerCount)
            MotionEvent.ACTION_MOVE -> {
                val index = e.findPointerIndex(id)
                if (index < 0) return true
                if (!moved && (abs(e.getX(index) - downX) > slop || abs(e.getY(index) - downY) > slop)) moved = true
                if (!moved) return true
                val dx = e.getX(index) - lastX
                val dy = e.getY(index) - lastY
                val gain = PointerMath.gain(sensitivity, PointerMath.speed(dx, dy, e.eventTime - lastTime, density))
                anchor(e, index)
                if (e.pointerCount >= 2) {
                    val steps = restScroll.add(dy / context.dp(16))
                    if (steps != 0) sink.scroll(steps)
                } else if (fingers == 1) {
                    val mx = restX.add(dx * gain * 2f / density)
                    val my = restY.add(dy * gain * 2f / density)
                    if (mx != 0 || my != 0) sink.move(mx, my)
                }
            }
            MotionEvent.ACTION_POINTER_UP -> if (e.getPointerId(e.actionIndex) == id) anchor(e, if (e.actionIndex == 0) 1 else 0)
            MotionEvent.ACTION_UP -> {
                val tap = !moved && e.eventTime - downTime < 250
                if (dragging) {
                    // For a quick second tap this press and release is the second click.
                    sink.button(1, false)
                    dragging = false
                } else if (tap) {
                    sink.click(if (fingers >= 2) 2 else 1)
                    if (fingers == 1) lastTap = e.eventTime
                }
            }
            MotionEvent.ACTION_CANCEL -> { if (dragging) sink.button(1, false); dragging = false }
        }
        return true
    }
}

/** Dedicated vertical wheel: drag up or down. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
private class ScrollStrip(context: Context, private val sink: PointerSink) : View(context) {
    private val rest = Accumulator()
    private var lastY = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.accent)
        strokeWidth = context.dp(3).toFloat()
        strokeCap = Paint.Cap.ROUND
    }

    init {
        contentDescription = context.getString(R.string.scroll_strip)
        setBackgroundResource(R.drawable.pad)
    }

    override fun onDraw(canvas: Canvas) {
        var y = context.dp(24).toFloat()
        while (y < height - context.dp(12)) {
            canvas.drawLine(width * 0.3f, y, width * 0.7f, y, paint)
            y += context.dp(24)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { parent?.requestDisallowInterceptTouchEvent(true); lastY = e.y }
            MotionEvent.ACTION_MOVE -> {
                val steps = rest.add((e.y - lastY) / context.dp(14))
                lastY = e.y
                if (steps != 0) { performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); sink.scroll(steps) }
            }
        }
        return true
    }
}
