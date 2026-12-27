package id.veltrix.app.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import id.veltrix.app.R
import id.veltrix.app.input.ControlLink
import kotlin.math.abs

/**
 * One rounded trackpad surface: touch area, scroll strip along the right edge and click zones along
 * the bottom. `buttons` are label resource to HID button mask.
 */
fun Context.trackpadPanel(link: ControlLink, buttons: List<Pair<Int, Int>>): LinearLayout {
    val sensitivity = Prefs.of(this).getInt("sensitivity", 15) / 10f
    val surface = column().apply {
        background = glass(24)
        clipToOutline = true
    }
    val top = LinearLayout(this)
    top.addView(TrackpadView(this, link, sensitivity), LinearLayout.LayoutParams(0, MATCH, 1f))
    top.addView(divider(), LinearLayout.LayoutParams(dp(1), MATCH).apply { setMargins(0, dp(16), 0, dp(16)) })
    top.addView(ScrollStrip(this, link), LinearLayout.LayoutParams(dp(52), MATCH))
    surface.addView(top, LinearLayout.LayoutParams(MATCH, 0, 1f))
    surface.addView(divider(), MATCH, dp(1))
    val bar = LinearLayout(this)
    buttons.forEachIndexed { i, (label, mask) ->
        if (i > 0) bar.addView(divider(), LinearLayout.LayoutParams(dp(1), MATCH))
        bar.addView(clickZone(label, mask, link), LinearLayout.LayoutParams(0, MATCH, if (mask == 4) 0.6f else 1f))
    }
    surface.addView(bar, MATCH, dp(72))
    return column().apply {
        setPadding(dp(10), dp(6), dp(10), dp(10))
        addView(surface, MATCH, MATCH)
    }
}

private fun Context.divider() = View(this).apply { setBackgroundColor(getColor(R.color.glass_edge)) }

@SuppressLint("ClickableViewAccessibility")
private fun Context.clickZone(label: Int, mask: Int, link: ControlLink): View = FrameLayout(this).apply {
    val press = android.graphics.drawable.StateListDrawable()
    press.addState(intArrayOf(android.R.attr.state_pressed), android.graphics.drawable.ColorDrawable(getColor(R.color.accent_soft)))
    background = press
    isClickable = true
    contentDescription = getString(label)
    addView(TextView(context).apply {
        setText(label)
        textSize = 13f
        setTextColor(context.getColor(R.color.text_dim))
    }, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER))
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { v.isPressed = true; v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); link.button(mask, true) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { v.isPressed = false; link.button(mask, false) }
        }
        true
    }
}

/** Move, tap, two-finger tap (right click), two-finger scroll, tap-then-drag (hold). */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
internal class TrackpadView(context: Context, private val link: ControlLink, private val sensitivity: Float) : View(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop / 2
    private val density = resources.displayMetrics.density
    private val restX = Accumulator()
    private val restY = Accumulator()
    private val restScroll = Accumulator()
    private var speed = 0f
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
    }

    private fun anchor(e: MotionEvent, index: Int) {
        id = e.getPointerId(index)
        lastX = e.getX(index); lastY = e.getY(index); lastTime = e.eventTime
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                // Events as they happen instead of once per frame: less input delay.
                requestUnbufferedDispatch(e)
                anchor(e, 0)
                downX = e.x; downY = e.y; downTime = e.eventTime
                fingers = 1; moved = false; speed = 0f
                dragging = e.eventTime - lastTap < 250
                if (dragging) link.button(1, true)
            }
            MotionEvent.ACTION_POINTER_DOWN -> fingers = maxOf(fingers, e.pointerCount)
            MotionEvent.ACTION_MOVE -> {
                val index = e.findPointerIndex(id)
                if (index < 0) return true
                if (!moved) {
                    if (abs(e.getX(index) - downX) <= slop && abs(e.getY(index) - downY) <= slop) return true
                    // Start from here: sending the distance used to detect the move would be a jump.
                    moved = true
                    anchor(e, index)
                    return true
                }
                val dx = e.getX(index) - lastX
                val dy = e.getY(index) - lastY
                // Smoothed speed: single jittery samples must not change the gain abruptly.
                speed += (PointerMath.speed(dx, dy, e.eventTime - lastTime, density) - speed) * 0.4f
                val gain = PointerMath.gain(sensitivity, speed)
                anchor(e, index)
                if (e.pointerCount >= 2) {
                    val steps = restScroll.add(dy / context.dp(16))
                    if (steps != 0) link.scroll(steps)
                } else if (fingers == 1) {
                    val mx = restX.add(dx * gain * 2f / density)
                    val my = restY.add(dy * gain * 2f / density)
                    if (mx != 0 || my != 0) link.move(mx, my)
                }
            }
            MotionEvent.ACTION_POINTER_UP -> if (e.getPointerId(e.actionIndex) == id) anchor(e, if (e.actionIndex == 0) 1 else 0)
            MotionEvent.ACTION_UP -> {
                val tap = !moved && e.eventTime - downTime < 250
                if (dragging) {
                    // For a quick second tap this press and release is the second click.
                    link.button(1, false)
                    dragging = false
                } else if (tap) {
                    link.click(if (fingers >= 2) 2 else 1)
                    if (fingers == 1) lastTap = e.eventTime
                }
            }
            MotionEvent.ACTION_CANCEL -> { if (dragging) link.button(1, false); dragging = false }
        }
        return true
    }
}

/** Dedicated vertical wheel: drag up or down. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
private class ScrollStrip(context: Context, private val link: ControlLink) : View(context) {
    private val rest = Accumulator()
    private var lastY = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.accent)
        alpha = 150
        strokeWidth = context.dp(2).toFloat()
        strokeCap = Paint.Cap.ROUND
    }

    init {
        contentDescription = context.getString(R.string.scroll_strip)
    }

    override fun onDraw(canvas: Canvas) {
        var y = context.dp(28).toFloat()
        while (y < height - context.dp(20)) {
            canvas.drawLine(width * 0.36f, y, width * 0.64f, y, paint)
            y += context.dp(16)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { parent?.requestDisallowInterceptTouchEvent(true); requestUnbufferedDispatch(e); lastY = e.y }
            MotionEvent.ACTION_MOVE -> {
                val steps = rest.add((e.y - lastY) / context.dp(14))
                lastY = e.y
                if (steps != 0) { performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); link.scroll(steps) }
            }
        }
        return true
    }
}
