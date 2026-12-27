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
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import id.veltrix.app.R
import id.veltrix.app.input.ControlLink
import id.veltrix.app.input.MouseSettings
import kotlin.math.abs

/**
 * Touch pad with a fixed 3:4 shape, scroll strip beside it and the buttons below, each a separate
 * area. The pad takes the largest size that fits and is centred; it is never stretched.
 * `maxShare` limits the width when the panel sits next to something else.
 */
@SuppressLint("ViewConstructor")
class TrackpadFrame(context: Context, link: ControlLink, buttons: List<Pair<Int, Int>>, settings: () -> MouseSettings,
    private val maxShare: Float = 1f,
) : ViewGroup(context) {
    private val pad = TrackpadView(context, link, settings).apply { background = context.glass(20) }
    private val strip = ScrollStrip(context, link, settings).apply { background = context.glass(20) }
    private val bar = LinearLayout(context).apply {
        background = context.glass(18)
        clipToOutline = true
        buttons.forEachIndexed { i, (label, mask) ->
            if (i > 0) addView(context.divider(), LinearLayout.LayoutParams(context.dp(1), MATCH))
            addView(context.clickZone(label, mask, link), LinearLayout.LayoutParams(0, MATCH, if (mask == 4) 0.7f else 1f))
        }
    }
    private val stripWidth = context.dp(48)
    private val barHeight = context.dp(56)
    private val gap = context.dp(6)

    init {
        addView(pad); addView(strip); addView(bar)
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val height = MeasureSpec.getSize(heightSpec)
        var width = MeasureSpec.getSize(widthSpec)
        val shared = MeasureSpec.getMode(widthSpec) != MeasureSpec.EXACTLY
        if (shared) width = (width * maxShare).toInt()
        val (w, h) = padSize(width - 2 * gap, height - 2 * gap, stripWidth, barHeight, gap)
        fun exact(v: Int) = MeasureSpec.makeMeasureSpec(v, MeasureSpec.EXACTLY)
        pad.measure(exact(w), exact(h))
        strip.measure(exact(stripWidth), exact(h))
        bar.measure(exact(w + gap + stripWidth), exact(barHeight))
        setMeasuredDimension(if (shared) w + gap + stripWidth + 2 * gap else width, height)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val left = (r - l - bar.measuredWidth) / 2
        val top = (b - t - (pad.measuredHeight + gap + barHeight)) / 2
        pad.layout(left, top, left + pad.measuredWidth, top + pad.measuredHeight)
        val x = pad.right + gap
        strip.layout(x, top, x + stripWidth, top + pad.measuredHeight)
        val y = pad.bottom + gap
        bar.layout(left, y, left + bar.measuredWidth, y + barHeight)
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

/** Move, tap, two-finger tap (right click), two-finger scroll in both directions, tap-then-drag (hold). */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
internal class TrackpadView(context: Context, private val link: ControlLink, private val settings: () -> MouseSettings) : View(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop / 2
    private val density = resources.displayMetrics.density
    private val restX = Accumulator()
    private val restY = Accumulator()
    private val restScroll = Accumulator()
    private val restSide = Accumulator()
    /** 0 undecided, 1 vertical, 2 horizontal: one axis per two-finger gesture, so it does not wander. */
    private var axis = 0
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
                fingers = 1; moved = false; speed = 0f; axis = 0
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
                val now = settings()
                val gain = PointerMath.gain(now.sensitivity, speed, now.speed, now.acceleration)
                anchor(e, index)
                if (e.pointerCount >= 2) {
                    if (axis == 0 && (dx != 0f || dy != 0f)) axis = if (abs(dx) > abs(dy) * 1.5f) 2 else 1
                    if (axis == 2) {
                        // Content follows the fingers, as with vertical scrolling.
                        val steps = restSide.add(-dx * now.sideScroll / context.dp(16))
                        if (steps != 0) link.pan(steps)
                    } else {
                        val steps = restScroll.add(dy * now.scroll / context.dp(16))
                        if (steps != 0) link.scroll(steps)
                    }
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
private class ScrollStrip(context: Context, private val link: ControlLink, private val settings: () -> MouseSettings) : View(context) {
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
                val steps = rest.add((e.y - lastY) * settings().scroll / context.dp(14))
                lastY = e.y
                if (steps != 0) { performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); link.scroll(steps) }
            }
        }
        return true
    }
}
