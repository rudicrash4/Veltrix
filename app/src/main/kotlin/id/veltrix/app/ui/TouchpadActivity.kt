package id.veltrix.app.ui

import android.content.res.Configuration
import android.os.Bundle
import android.widget.LinearLayout
import id.veltrix.app.R
import id.veltrix.app.api.ControllerListener
import id.veltrix.app.api.LinkState
import id.veltrix.app.bt.Hid
import id.veltrix.app.net.ControllerClient

/** Mouse-only control, over Bluetooth HID or (extra "wifi") over the Wi-Fi session. */
class TouchpadActivity : BaseActivity(), ControllerListener {
    private val wifi by lazy { intent.getBooleanExtra("wifi", false) }
    private val client by lazy { ControllerClient.get(this) }
    private var status: android.widget.TextView? = null

    private val sink = object : PointerSink {
        override fun move(dx: Int, dy: Int) = if (wifi) client.pointerMove(dx, dy) else Hid.move(dx, dy)
        override fun button(mask: Int, down: Boolean) {
            if (!wifi) Hid.button(mask, down)
            // Over Wi-Fi only the primary button can be held; the right button is a long press.
            else if (mask == 1) client.pointerButton(down)
            else if (mask == 2 && down) client.pointerLongPress()
        }
        override fun click(mask: Int) {
            if (!wifi) super.click(mask) else if (mask == 1) client.pointerClick() else client.pointerLongPress()
        }
        override fun scroll(steps: Int) = if (wifi) client.pointerScroll(steps) else Hid.move(0, 0, steps)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        build()
    }

    private fun build() {
        val root = column()
        root.button(R.string.disconnect) { if (wifi) client.disconnect() else Hid.disconnect(); finish() }
        if (wifi) status = root.label(getString(R.string.wifi_mouse_note), 13f).apply { setPadding(dp(12), 0, dp(12), 0) }
        val buttons = if (wifi) listOf(R.string.click_left to 1, R.string.long_press to 2)
        else listOf(R.string.click_left to 1, R.string.click_middle to 4, R.string.click_right to 2)
        root.addView(trackpadPanel(sink, buttons), LinearLayout.LayoutParams(MATCH, 0, 1f))
        setRoot(root)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        immersive()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) immersive()
    }

    override fun onStart() {
        super.onStart()
        if (wifi) client.addListener(this)
    }

    override fun onStop() {
        if (wifi) { client.pointerHide(); client.removeListener(this) } else Hid.releaseAll()
        super.onStop()
    }

    override fun onState(state: LinkState) {
        when (state) {
            is LinkState.Connected -> status?.setText(R.string.wifi_mouse_note)
            is LinkState.Reconnecting -> status?.text = getString(R.string.reconnecting, state.attempt)
            else -> finish()
        }
    }

    override fun onRemoteError(code: Int) { status?.setText(remoteErrorText(code)) }
}

fun remoteErrorText(code: Int) = when (code) {
    1 -> R.string.remote_a11y_off
    2 -> R.string.remote_a11y_dead
    3 -> R.string.remote_rejected
    4 -> R.string.remote_cancelled
    else -> R.string.remote_locked
}
