package id.veltrix.app.input

const val KEYBOARD_REPORT = 1
const val MOUSE_REPORT = 2
const val CONSUMER_REPORT = 3

/** Pointer deltas carried by a report, kept so an unsent one can be merged back. */
class Motion(val x: Int, val y: Int, val wheel: Int, val pan: Int)

class Report(val id: Int, val body: ByteArray, val motion: Motion? = null)

/**
 * Orders HID reports (Android-free, unit tested). Motion is accumulated until the sender asks for
 * it, so a slow link never builds a backlog of stale moves; button and key edges keep their order.
 */
class ReportQueue(private val mouse: (buttons: Int, x: Int, y: Int, wheel: Int, pan: Int) -> ByteArray) {
    private val edges = ArrayDeque<Report>()
    private var x = 0
    private var y = 0
    private var wheel = 0
    private var pan = 0
    var buttons = 0
        private set

    @Synchronized
    fun move(dx: Int, dy: Int, steps: Int, side: Int = 0) {
        // A bounded backlog: after a radio stall the cursor must not fly across the screen.
        x = (x + dx).coerceIn(-BACKLOG, BACKLOG)
        y = (y + dy).coerceIn(-BACKLOG, BACKLOG)
        wheel = (wheel + steps).coerceIn(-WHEEL_BACKLOG, WHEEL_BACKLOG)
        pan = (pan + side).coerceIn(-WHEEL_BACKLOG, WHEEL_BACKLOG)
    }

    @Synchronized
    fun button(mask: Int, down: Boolean) {
        // Motion made before the click belongs before it.
        flush()
        buttons = if (down) buttons or mask else buttons and mask.inv()
        edges.add(Report(MOUSE_REPORT, mouse(buttons, 0, 0, 0, 0)))
    }

    @Synchronized
    fun add(id: Int, body: ByteArray) {
        flush()
        if (edges.size < LIMIT) edges.add(Report(id, body))
    }

    /** The next report to put on the air, or null when idle. */
    @Synchronized
    fun take(): Report? = edges.removeFirstOrNull() ?: if (hasMotion()) motion() else null

    /** The transport could not take this report: it goes out again, nothing is lost. */
    @Synchronized
    fun retry(report: Report) {
        val m = report.motion
        if (m != null && edges.isEmpty()) move(m.x, m.y, m.wheel, m.pan) else edges.addFirst(report)
    }

    @Synchronized
    fun clear() {
        edges.clear()
        x = 0; y = 0; wheel = 0; pan = 0; buttons = 0
    }

    private fun flush() {
        while (hasMotion()) edges.add(motion())
    }

    private fun hasMotion() = x != 0 || y != 0 || wheel != 0 || pan != 0

    private fun motion(): Report {
        val dx = x.coerceIn(-127, 127)
        val dy = y.coerceIn(-127, 127)
        // Few notches per report keeps scrolling continuous instead of jumping.
        val w = wheel.coerceIn(-2, 2)
        val p = pan.coerceIn(-2, 2)
        x -= dx; y -= dy; wheel -= w; pan -= p
        return Report(MOUSE_REPORT, mouse(buttons, dx, dy, w, p), Motion(dx, dy, w, p))
    }

    private companion object {
        const val BACKLOG = 381
        const val WHEEL_BACKLOG = 12
        const val LIMIT = 1024
    }
}
