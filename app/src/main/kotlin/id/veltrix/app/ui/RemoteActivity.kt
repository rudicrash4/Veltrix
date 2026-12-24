package id.veltrix.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.widget.EditText
import android.widget.Toast
import id.veltrix.app.R
import id.veltrix.app.api.Capability
import id.veltrix.app.api.Controller
import id.veltrix.app.api.ControllerListener
import id.veltrix.app.api.LinkState
import id.veltrix.app.net.ControllerClient

/** Wi-Fi keyboard, shortcuts, navigation and media: only actions Android lets the target perform. */
class RemoteActivity : BaseActivity(), ControllerListener {
    private lateinit var client: Controller

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        client = ControllerClient.get(this)
        val c = screen(R.string.remote_keys)
        c.button(R.string.disconnect) { client.disconnect() }
        val caps = (client.state as? LinkState.Connected)?.capabilities ?: 0
        if (caps and Capability.TOUCH == 0) c.label(getString(R.string.no_accessibility))
        c.label(getString(R.string.wifi_keys_note))
        val input = EditText(this).apply { setHint(R.string.text_to_send); isSaveEnabled = false }
        c.addView(input, MATCH, WRAP)
        c.button(R.string.send_text) { client.text(input.text.toString()); input.text.clear() }
        val keys = listOf(
            R.string.key_enter to 1, R.string.key_backspace to 2, R.string.key_delete to 3, R.string.key_tab to 4,
            R.string.key_left to 5, R.string.key_right to 6, R.string.key_up to 7, R.string.key_down to 8,
            R.string.key_home to 9, R.string.key_end to 10, R.string.select_all to 11, R.string.copy to 12,
            R.string.cut to 13, R.string.paste to 14,
        )
        c.grid(3, keys.map { (res, code) -> getString(res) to { client.key(code) } })
        c.label(getString(R.string.media_and_nav), 18f)
        c.grid(3, listOf(R.string.nav_back to 1, R.string.nav_home to 2, R.string.recents to 3, R.string.notifications to 4, R.string.quick_settings to 5)
            .map { (res, code) -> getString(res) to { client.nav(code) } })
        c.grid(3, listOf(R.string.play_pause to 1, R.string.previous to 3, R.string.next to 2, R.string.volume_down to 5, R.string.volume_up to 4, R.string.mute to 6)
            .map { (res, code) -> getString(res) to { client.media(code) } })
        c.button(R.string.send_clipboard) {
            if (!Prefs.of(this).getBoolean("clipboard", false)) {
                Toast.makeText(this, R.string.clipboard_off, Toast.LENGTH_SHORT).show()
            } else {
                getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.let { client.sendClipboard(it.toString()) }
            }
        }
    }

    override fun onStart() { super.onStart(); client.addListener(this) }
    override fun onStop() { client.removeListener(this); super.onStop() }
    override fun onState(state: LinkState) {
        if (state is LinkState.Reconnecting) Toast.makeText(this, getString(R.string.reconnecting, state.attempt), Toast.LENGTH_SHORT).show()
        else if (state !is LinkState.Connected) finish()
    }

    override fun onRemoteError(code: Int) = Toast.makeText(this, remoteErrorText(code), Toast.LENGTH_LONG).show()

    override fun onClipboard(text: String) {
        if (Prefs.of(this).getBoolean("clipboard", false)) {
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Veltrix", text))
        }
    }
}
