package id.veltrix.app.target

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.annotation.SuppressLint
import android.graphics.Path
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/** Performs gestures and global actions. Only acts on commands from an approved session. */
class VeltrixAccessibilityService : AccessibilityService() {
    private val queue = ArrayDeque<List<GestureDescription>>()
    private var busy = false

    override fun onServiceConnected() { instance = this; TargetController.capabilitiesChanged() }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        queue.clear()
        TargetController.capabilitiesChanged()
        return false
    }

    @Suppress("DEPRECATION")
    private fun size(): Point = Point().also {
        getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealSize(it)
    }

    private fun path(points: List<Pair<Float, Float>>): Path {
        val s = size()
        val path = Path()
        points.forEachIndexed { i, (x, y) ->
            val px = (x * (s.x - 1)).coerceAtLeast(0f)
            val py = (y * (s.y - 1)).coerceAtLeast(0f)
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        return path
    }

    private fun one(vararg strokes: GestureDescription.StrokeDescription) =
        GestureDescription.Builder().apply { strokes.forEach { addStroke(it) } }.build()

    private fun stroke(p: Path, start: Long, duration: Long, more: Boolean = false) =
        GestureDescription.StrokeDescription(p, start, duration, more)

    fun gesture(kind: Int, x: Float, y: Float) {
        val p = path(listOf(x to y))
        enqueue(listOf(when (kind) {
            2 -> one(stroke(p, 0, 50), stroke(p, 150, 50))
            3 -> one(stroke(p, 0, 700))
            else -> one(stroke(p, 0, 50))
        }))
    }

    fun move(points: List<Pair<Float, Float>>, durationMs: Int, drag: Boolean) {
        val duration = durationMs.coerceIn(1, 10000).toLong()
        if (!drag) return enqueue(listOf(one(stroke(path(points), 0, duration))))
        // Drag: hold first, then continue the same finger along the path.
        val start = path(points.take(1))
        val hold = stroke(start, 0, 600, true)
        enqueue(listOf(one(hold), one(hold.continueStroke(path(points), 0, duration, false))))
    }

    fun scroll(x: Float, y: Float, dx: Float, dy: Float) {
        val end = (x + dx).coerceIn(0f, 1f) to (y + dy).coerceIn(0f, 1f)
        if (end == x to y) return
        enqueue(listOf(one(stroke(path(listOf(x to y, end)), 0, 200))))
    }

    private fun enqueue(parts: List<GestureDescription>) {
        if (queue.size >= 16) return
        queue.add(parts)
        next()
    }

    private fun next() {
        if (busy) return
        val parts = queue.removeFirstOrNull() ?: return
        busy = true
        run(parts, 0)
    }

    private fun run(parts: List<GestureDescription>, index: Int) {
        fun done() { busy = false; next() }
        val accepted = dispatchGesture(parts[index], object : GestureResultCallback() {
            override fun onCompleted(d: GestureDescription?) { if (index + 1 < parts.size) run(parts, index + 1) else done() }
            override fun onCancelled(d: GestureDescription?) = done()
        }, null)
        if (!accepted) done()
    }

    fun nav(action: Int) {
        val global = when (action) {
            1 -> GLOBAL_ACTION_BACK; 2 -> GLOBAL_ACTION_HOME; 3 -> GLOBAL_ACTION_RECENTS
            4 -> GLOBAL_ACTION_NOTIFICATIONS; 5 -> GLOBAL_ACTION_QUICK_SETTINGS; else -> return
        }
        performGlobalAction(global)
    }

    private fun focused() = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)

    /** Fallback text editing when the Veltrix keyboard is not active. Password fields are left alone. */
    private fun edit(transform: (String, Int, Int) -> Pair<String, Int>) {
        val node = focused() ?: return
        if (!node.isEditable || node.isPassword) return
        val text = if (node.isShowingHintText) "" else node.text?.toString().orEmpty()
        val start = node.textSelectionStart.let { if (it in 0..text.length) it else text.length }
        val end = node.textSelectionEnd.let { if (it in start..text.length) it else start }
        val (value, cursor) = transform(text, start, end)
        node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,
            Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) })
        node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, cursor)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, cursor)
        })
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
    }
}
