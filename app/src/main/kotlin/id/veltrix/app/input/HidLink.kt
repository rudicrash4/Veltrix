package id.veltrix.app.input

import id.veltrix.app.core.AppLog
import id.veltrix.app.core.NativeCore

/**
 * A HID keyboard/mouse over some transport. One thread sends reports at a fixed minimum spacing:
 * flooding the radio only queues reports that arrive later in a burst.
 */
abstract class HidLink(name: String) : ControlLink {
    private val queue = ReportQueue(NativeCore::mouseReport)
    private val signal = Object()
    var sent = 0
        private set
    var failed = 0
        private set

    /** Whether a host is there to receive reports. */
    protected abstract val linked: Boolean

    /** Sender thread. False if the report could not be handed to the transport. */
    protected abstract fun deliver(id: Int, body: ByteArray): Boolean

    private val sender = Thread({
        while (true) {
            val report = synchronized(signal) {
                var next = queue.take()
                while (next == null) { signal.wait(); next = queue.take() }
                next
            }
            val ok = runCatching { deliver(report.id, report.body) }.getOrDefault(false)
            if (ok) sent++ else if (linked) {
                failed++
                if (failed % 50 == 1) AppLog.add("HID report not sent (total $failed)")
            }
            Thread.sleep(if (report.id == MOUSE_REPORT) MOUSE_SPACING_MS else KEY_SPACING_MS)
        }
    }, name).apply { isDaemon = true; start() }

    private fun wake() = synchronized(signal) { signal.notifyAll() }

    override fun move(dx: Int, dy: Int) { queue.move(dx, dy, 0); wake() }
    override fun scroll(steps: Int) { queue.move(0, 0, steps); wake() }
    override fun button(mask: Int, down: Boolean) { queue.button(mask, down); wake() }

    override fun keys(modifiers: Int, usages: IntArray) {
        queue.add(KEYBOARD_REPORT, NativeCore.keyboardReport(modifiers, usages)); wake()
    }

    override fun type(text: String): Int {
        var skipped = 0
        for (code in NativeCore.textToHid(text)) {
            if (code < 0) skipped++ else key(code shr 8, code and 0xFF)
        }
        return skipped
    }

    override fun consumer(usage: Int) {
        queue.add(CONSUMER_REPORT, NativeCore.consumerReport(usage))
        queue.add(CONSUMER_REPORT, NativeCore.consumerReport(0))
        wake()
    }

    override fun releaseAll() {
        queue.clear()
        if (!linked) return
        queue.add(KEYBOARD_REPORT, NativeCore.keyboardReport(0, IntArray(0)))
        queue.add(MOUSE_REPORT, NativeCore.mouseReport(0, 0, 0, 0))
        queue.add(CONSUMER_REPORT, NativeCore.consumerReport(0))
        wake()
    }

    private companion object {
        const val MOUSE_SPACING_MS = 11L
        const val KEY_SPACING_MS = 6L // hosts drop key edges sent back to back
    }
}
