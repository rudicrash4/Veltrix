package id.veltrix.app.target

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.annotation.SuppressLint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import id.veltrix.app.R
import id.veltrix.app.core.AppLog

/** Performs gestures, global actions and the pointer. Only acts on commands from an approved session. */
class VeltrixAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val queue = ArrayDeque<List<GestureDescription>>()
    private var busy = false
    private var generation = 0

    // Pointer state, in real display pixels.
    private var cursor: View? = null
    private var x = -1f
    private var y = -1f
    private var dragging = false
    private var dragStroke: GestureDescription.StrokeDescription? = null
    private var dragIdle = false
    private var dragX = 0f
    private var dragY = 0f
    private var drag = 0
    private val liftTouch = Runnable { endDrag() }
    private val hideLater = Runnable { hidePointer() }

    override fun onServiceConnected() {
        instance = this
        AppLog.add("accessibility connected")
        TargetController.capabilitiesChanged()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        release()
        instance = null
        AppLog.add("accessibility disconnected")
        TargetController.capabilitiesChanged()
        return false
    }

    /** Drops pending work, lifts a held finger and removes the pointer. */
    fun release() {
        queue.clear()
        endDrag()
        hidePointer()
    }

    @Suppress("DEPRECATION")
    private fun size(): Point = Point().also {
        getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealSize(it)
    }

    private fun path(points: List<Pair<Float, Float>>): Path {
        val s = size()
        val path = Path()
        points.forEachIndexed { i, (px, py) ->
            val ax = (px * (s.x - 1)).coerceAtLeast(0f)
            val ay = (py * (s.y - 1)).coerceAtLeast(0f)
            if (i == 0) path.moveTo(ax, ay) else path.lineTo(ax, ay)
        }
        return path
    }

    private fun one(vararg strokes: GestureDescription.StrokeDescription) =
        GestureDescription.Builder().apply { strokes.forEach { addStroke(it) } }.build()

    private fun stroke(p: Path, start: Long, duration: Long, more: Boolean = false) =
        GestureDescription.StrokeDescription(p, start, duration, more)

    /** x, y normalized 0..1. kind: 1 tap, 2 double tap, 3 long press. */
    fun gesture(kind: Int, x: Float, y: Float) {
        val p = path(listOf(x to y))
        enqueue(listOf(when (kind) {
            2 -> one(stroke(p, 0, 50), stroke(p, 150, 50))
            3 -> one(stroke(p, 0, 700))
            else -> one(stroke(p, 0, 60))
        }))
    }

    fun move(points: List<Pair<Float, Float>>, durationMs: Int, drag: Boolean) {
        val duration = durationMs.coerceIn(1, 10000).toLong()
        if (!drag) return enqueue(listOf(one(stroke(path(points), 0, duration))))
        // Drag: hold first, then continue the same finger along the path.
        val hold = stroke(path(points.take(1)), 0, 600, true)
        enqueue(listOf(one(hold), one(hold.continueStroke(path(points), 0, duration, false))))
    }

    fun scroll(x: Float, y: Float, dx: Float, dy: Float) {
        val end = (x + dx).coerceIn(0f, 1f) to (y + dy).coerceIn(0f, 1f)
        if (end == x to y) return
        enqueue(listOf(one(stroke(path(listOf(x to y, end)), 0, 200))))
    }

    private fun enqueue(parts: List<GestureDescription>) {
        if (queue.size >= 4) return // a long backlog would play out seconds late
        queue.add(parts)
        next()
    }

    private fun next() {
        if (busy || dragging || dragStroke != null) return
        val parts = queue.removeFirstOrNull() ?: return
        busy = true
        run(parts, 0, ++generation)
    }

    private fun finish(run: Int) {
        if (run != generation || !busy) return
        busy = false
        next()
    }

    private fun run(parts: List<GestureDescription>, index: Int, run: Int) {
        // Some systems never call back; without this every later gesture would be swallowed.
        handler.postDelayed({
            if (run == generation && busy) { AppLog.add("gesture callback missing"); finish(run) }
        }, 13_000)
        dispatch(parts[index]) { ok ->
            if (ok && index + 1 < parts.size && run == generation) run(parts, index + 1, run) else finish(run)
        }
    }

    /** Dispatches and records the outcome so failures are visible in Diagnostics. */
    private fun dispatch(gesture: GestureDescription, done: (Boolean) -> Unit) {
        val accepted = try {
            dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(d: GestureDescription?) { completed++; done(true) }
                override fun onCancelled(d: GestureDescription?) {
                    cancelled++
                    TargetController.gestureFailed(4)
                    done(false)
                }
            }, null)
        } catch (e: RuntimeException) {
            AppLog.add("gesture error: ${e.javaClass.simpleName}")
            false
        }
        if (!accepted) {
            rejected++
            AppLog.add("gesture rejected by the system")
            TargetController.gestureFailed(3)
            done(false)
        }
    }

    /** action: 1 move, 2 click, 3 long press, 4 press, 5 lift, 6 scroll, 7 hide. a, b relative to the short side. */
    fun pointer(action: Int, a: Float, b: Float) {
        if (action == 7) return hidePointer()
        val s = size()
        val unit = minOf(s.x, s.y)
        if (x < 0 || x >= s.x || y >= s.y) { x = s.x / 2f; y = s.y / 2f }
        if (action == 1) {
            x = (x + a * unit).coerceIn(0f, s.x - 1f)
            y = (y + b * unit).coerceIn(0f, s.y - 1f)
        }
        showPointer()
        val at = Path().apply { moveTo(x, y) }
        when (action) {
            1 -> if (dragging && dragIdle) driveDrag()
            2 -> enqueue(listOf(one(stroke(at, 0, 60))))
            3 -> enqueue(listOf(one(stroke(at, 0, 700))))
            4 -> startDrag()
            5 -> endDrag()
            6 -> {
                val toX = (x + a * unit).coerceIn(0f, s.x - 1f)
                val toY = (y + b * unit).coerceIn(0f, s.y - 1f)
                if ((toX != x || toY != y) && queue.size < 2) {
                    enqueue(listOf(one(stroke(Path().apply { moveTo(x, y); lineTo(toX, toY) }, 0, 100))))
                }
            }
        }
    }

    /** A live drag is one finger kept down through a chain of continued strokes. */
    private fun startDrag() {
        if (dragging) return
        generation++ // abandons a running gesture, which the new one cancels anyway
        busy = false
        queue.clear()
        val id = ++drag // callbacks of an earlier drag are ignored from now on
        dragging = true
        dragIdle = false
        dragX = x; dragY = y
        val first = stroke(Path().apply { moveTo(x, y) }, 0, 40, true)
        dragStroke = first
        dispatch(one(first)) { ok -> if (id == drag) dragStep(id, ok) }
    }

    private fun endDrag() {
        handler.removeCallbacks(liftTouch)
        if (!dragging) return
        dragging = false
        if (dragIdle) driveDrag()
    }

    private fun dragStep(id: Int, ok: Boolean) {
        if (!ok) { dragging = false; dragStroke = null; next(); return }
        if (dragging && x == dragX && y == dragY) dragIdle = true else driveDrag()
    }

    private fun driveDrag() {
        val previous = dragStroke ?: return
        val id = drag
        dragIdle = false
        val last = !dragging
        val path = Path().apply { moveTo(dragX, dragY); if (x != dragX || y != dragY) lineTo(x, y) }
        dragX = x; dragY = y
        val part = previous.continueStroke(path, 0, 30, !last)
        dragStroke = if (last) null else part
        dispatch(one(part)) { ok -> if (id == drag) { if (last) next() else dragStep(id, ok) } }
    }

    /** The controller's finger, live. phase: 1 down, 2 move, 3 up, 4 cancel. */
    fun touch(phase: Int, nx: Float, ny: Float) {
        val s = size()
        val tx = (nx * (s.x - 1)).coerceIn(0f, s.x - 1f)
        val ty = (ny * (s.y - 1)).coerceIn(0f, s.y - 1f)
        if (phase == 1) {
            hidePointer()
            endDrag()
            x = tx; y = ty
            startDrag()
        } else if (dragging) {
            x = tx; y = ty
            if (phase == 2) { if (dragIdle) driveDrag() } else endDrag()
        }
        handler.removeCallbacks(liftTouch)
        // A lost "up" message must not leave a finger on the screen.
        if (dragging) handler.postDelayed(liftTouch, 10_000)
    }

    /** Editing keys that are possible without the Veltrix keyboard. False if this one is not. */
    fun keyEvent(usage: Int, modifiers: Int): Boolean {
        if (usage == 0x2B && modifiers and 12 != 0) { nav(3); return true } // Alt/Meta+Tab
        if (usage == 0x29) { nav(1); return true }
        if (modifiers and 1 != 0) {
            when (usage) {
                0x04 -> edit { t, _, _ -> t to -1 }
                0x06 -> key(12)
                0x1B -> key(13)
                0x19 -> key(14)
                else -> return false
            }
            return true
        }
        if (modifiers and 12 != 0) return false
        when (usage) {
            0x28 -> {
                val node = focused() ?: return false
                val sent = Build.VERSION.SDK_INT >= 30 &&
                    node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                if (!sent) type("\n")
            }
            0x2A -> key(2)
            0x4C -> key(3)
            0x2B -> type("\t")
            0x50 -> caret { _, at -> at - 1 }
            0x4F -> caret { _, at -> at + 1 }
            0x4A -> caret { t, at -> t.lastIndexOf('\n', at - 1) + 1 }
            0x4D -> caret { t, at -> t.indexOf('\n', at).let { if (it < 0) t.length else it } }
            else -> return false
        }
        return true
    }

    private fun caret(target: (String, Int) -> Int) {
        val node = focused() ?: return
        val text = if (node.isShowingHintText) "" else node.text?.toString().orEmpty()
        val at = node.textSelectionEnd.let { if (it in 0..text.length) it else text.length }
        select(node, target(text, at).coerceIn(0, text.length))
    }

    private fun select(node: AccessibilityNodeInfo, start: Int, end: Int = start) {
        node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, start)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, end)
        })
    }

    private fun showPointer() {
        val windows = getSystemService(WindowManager::class.java)
        val d = resources.displayMetrics.density
        val half = (12 * d).toInt()
        val view = cursor ?: View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0x553987F6)
                setStroke((2 * d).toInt(), getColor(R.color.accent))
            }
        }
        val params = WindowManager.LayoutParams(
            half * 2, half * 2, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        )
        params.gravity = Gravity.TOP or Gravity.LEFT
        params.x = x.toInt() - half
        params.y = y.toInt() - half
        if (Build.VERSION.SDK_INT >= 30) {
            params.fitInsetsTypes = 0
            params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        try {
            if (cursor == null) { windows.addView(view, params); cursor = view } else windows.updateViewLayout(view, params)
        } catch (e: RuntimeException) {
            AppLog.add("pointer overlay refused: ${e.javaClass.simpleName}")
        }
        handler.removeCallbacks(hideLater)
        handler.postDelayed(hideLater, 30_000)
    }

    private fun hidePointer() {
        handler.removeCallbacks(hideLater)
        cursor?.let { runCatching { getSystemService(WindowManager::class.java).removeView(it) } }
        cursor = null
    }

    fun nav(action: Int) {
        val global = when (action) {
            1 -> GLOBAL_ACTION_BACK; 2 -> GLOBAL_ACTION_HOME; 3 -> GLOBAL_ACTION_RECENTS
            4 -> GLOBAL_ACTION_NOTIFICATIONS; 5 -> GLOBAL_ACTION_QUICK_SETTINGS; else -> return
        }
        if (!performGlobalAction(global)) TargetController.gestureFailed(3)
    }

    private fun focused() = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)

    /** Fallback text editing when the Veltrix keyboard is not active. Password fields are left alone. */
    private fun edit(transform: (String, Int, Int) -> Pair<String, Int>) {
        val node = focused() ?: return
        node.refresh() // the cached node can still hold the text and cursor from before the last edit
        if (!node.isEditable || node.isPassword) return
        val text = if (node.isShowingHintText) "" else node.text?.toString().orEmpty()
        val start = node.textSelectionStart.let { if (it in 0..text.length) it else text.length }
        val end = node.textSelectionEnd.let { if (it in start..text.length) it else start }
        val (value, position) = transform(text, start, end)
        if (position < 0) return select(node, 0, text.length)
        node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,
            Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) })
        select(node, position)
    }

    fun type(value: String) = edit { t, s, e -> t.replaceRange(s, e, value) to s + value.length }

    fun key(action: Int) {
        when (action) {
            2 -> edit { t, s, e -> if (s != e) t.removeRange(s, e) to s else if (s > 0) t.removeRange(s - 1, s) to s - 1 else t to s }
            3 -> edit { t, s, e -> if (s != e) t.removeRange(s, e) to s else if (s < t.length) t.removeRange(s, s + 1) to s else t to s }
            12 -> focused()?.performAction(AccessibilityNodeInfo.ACTION_COPY)
            13 -> focused()?.performAction(AccessibilityNodeInfo.ACTION_CUT)
            14 -> focused()?.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        }
    }

    companion object {
        @SuppressLint("StaticFieldLeak") // cleared in onUnbind; the system owns the lifecycle
        var instance: VeltrixAccessibilityService? = null
            private set
        var completed = 0
            private set
        var cancelled = 0
            private set
        var rejected = 0
            private set
    }
}
