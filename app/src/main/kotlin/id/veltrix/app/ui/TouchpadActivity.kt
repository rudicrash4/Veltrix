package id.veltrix.app.ui

import android.annotation.SuppressLint
import android.content.Context
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.Button
import android.widget.LinearLayout
import id.veltrix.app.R
import id.veltrix.app.bt.Hid
import kotlin.math.abs

class TouchpadActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = column()
        root.button(R.string.disconnect) { Hid.disconnect(); finish() }
        val pad = TouchpadView(this, Prefs.of(this).getInt("sensitivity", 15) / 10f)
        root.addView(pad, LinearLayout.LayoutParams(MATCH, 0, 1f))
        val buttons = LinearLayout(this)
        for ((res, mask) in listOf(R.string.click_left to 1, R.string.click_middle to 4, R.string.click_right to 2)) {
            buttons.addView(holdButton(res, mask), LinearLayout.LayoutParams(0, dp(64), 1f))
        }
        root.addView(buttons, MATCH, WRAP)
        setRoot(root)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun holdButton(res: Int, mask: Int) = Button(this).apply {
        setText(res)
        isAllCaps = false
        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { v.isPressed = true; Hid.button(mask, true) }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { v.isPressed = false; Hid.button(mask, false) }
            }
            true
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) immersive()
    }

    override fun onStop() {
        Hid.releaseAll()
        super.onStop()
    }
}

/** Move, tap, two-finger tap (right click), two-finger scroll, tap-then-drag (hold). */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
private class TouchpadView(context: Context, private val sensitivity: Float) : View(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var lastX = 0f
    private var lastY = 0f
    private var downX = 0f
    private var downY = 0f
    private var restX = 0f
    private var restY = 0f
    private var scrollRest = 0f
    private var downTime = 0L
    private var lastTap = 0L
    private var fingers = 0
    private var moved = false
    private var dragging = false

    init {
        contentDescription = context.getString(R.string.touchpad)
        setBackgroundResource(R.drawable.pad)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = e.x; lastY = e.y; downX = e.x; downY = e.y
                downTime = e.eventTime; fingers = 1; moved = false
                dragging = e.eventTime - lastTap < 250
                if (dragging) Hid.button(1, true)
            }
            MotionEvent.ACTION_POINTER_DOWN -> { fingers = maxOf(fingers, e.pointerCount); lastX = e.x; lastY = e.y }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.x - lastX
                val dy = e.y - lastY
                lastX = e.x; lastY = e.y
                if (abs(e.x - downX) > slop || abs(e.y - downY) > slop) moved = true
                if (!moved) return true
                if (e.pointerCount >= 2) {
                    scrollRest += dy / context.dp(16)
                    val steps = scrollRest.toInt()
                    if (steps != 0) { scrollRest -= steps; Hid.move(0, 0, steps) }
                } else if (fingers == 1) {
                    restX += dx * sensitivity; restY += dy * sensitivity
                    val mx = restX.toInt()
                    val my = restY.toInt()
                    if (mx != 0 || my != 0) { restX -= mx; restY -= my; Hid.move(mx, my) }
                }
            }
            // Keep the reference finger consistent after a finger lifts.
            MotionEvent.ACTION_POINTER_UP -> {
                val other = if (e.actionIndex == 0) 1 else 0
                lastX = e.getX(other); lastY = e.getY(other)
            }
            MotionEvent.ACTION_UP -> {
                val tap = !moved && e.eventTime - downTime < 250
                if (dragging) {
                    Hid.button(1, false)
                    if (tap) Hid.click(1) // second tap of a double click
                    dragging = false
                } else if (tap) {
                    Hid.click(if (fingers >= 2) 2 else 1)
                    if (fingers == 1) lastTap = e.eventTime
                }
            }
            MotionEvent.ACTION_CANCEL -> { if (dragging) Hid.button(1, false); dragging = false }
        }
        return true
    }
}
