package id.veltrix.app.input

import android.os.Handler
import android.os.Looper
import id.veltrix.app.api.Capability
import id.veltrix.app.api.Controller
import id.veltrix.app.api.LinkState

/** The Wi-Fi session seen as a keyboard and mouse. */
class WifiLink(private val client: Controller) : ControlLink {
    private val main = Handler(Looper.getMainLooper())
    private var before = IntArray(0)
    var capsLock = false
        private set
    private var repeating: Runnable? = null

    private val capabilities get() = (client.state as? LinkState.Connected)?.capabilities ?: 0

    fun supports(usage: Int) = capabilities and Capability.FULL_KEYS != 0 || WifiKeys.basic(usage) || usage == 0x39

    override fun move(dx: Int, dy: Int) = client.pointerMove(dx, dy)
    override fun scroll(steps: Int) = client.pointerScroll(steps)
    override fun pan(steps: Int) = client.pointerPan(steps)

    override fun button(mask: Int, down: Boolean) {
        // Only the primary button can be held; the secondary one is a long press.
        if (mask == 1) client.pointerButton(down) else if (mask == 2 && down) client.pointerLongPress()
    }

    override fun click(mask: Int) { if (mask == 1) client.pointerClick() else client.pointerLongPress() }

    private fun send(modifiers: Int, usage: Int) {
        if (usage == 0x39) { capsLock = !capsLock; return }
        val text = WifiKeys.text(modifiers, usage, capsLock)
        if (text != null) client.text(text)
        else if (capabilities and Capability.KEY_EVENTS != 0) client.keyEvent(usage, modifiers)
        else WifiKeys.legacy(modifiers, usage)?.let(client::key)
    }

    private fun stopRepeat() {
        repeating?.let(main::removeCallbacks)
        repeating = null
    }

    override fun keys(modifiers: Int, usages: IntArray) {
        val new = WifiKeys.pressed(before, usages)
        before = usages
        if (usages.isEmpty() || new.isNotEmpty()) stopRepeat()
        for (usage in new) {
            send(modifiers, usage)
            if (WifiKeys.repeats(usage)) {
                val next = object : Runnable {
                    override fun run() { send(modifiers, usage); main.postDelayed(this, 60) }
                }
                repeating = next
                main.postDelayed(next, 450)
            }
        }
    }

    override fun type(text: String): Int {
        client.text(text)
        return 0
    }

    override fun consumer(usage: Int) {
        when (usage) {
            0x223 -> client.nav(2)
            0x224 -> client.nav(1)
            0xCD -> client.media(1)
            0xB5 -> client.media(2)
            0xB6 -> client.media(3)
            0xE9 -> client.media(4)
            0xEA -> client.media(5)
            0xE2 -> client.media(6)
        }
    }

    override fun releaseAll() {
        stopRepeat()
        before = IntArray(0)
        client.pointerHide()
    }
}
