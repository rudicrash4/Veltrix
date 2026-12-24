package id.veltrix.app.ui

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.text.format.DateFormat
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import id.veltrix.app.R
import id.veltrix.app.api.Capability
import id.veltrix.app.api.Controller
import id.veltrix.app.api.ControllerListener
import id.veltrix.app.api.FailReason
import id.veltrix.app.api.LinkState
import id.veltrix.app.api.Peer
import id.veltrix.app.net.ControllerClient

fun Controller.isConnected() = state is LinkState.Connected

/** Controller home for Wi-Fi: find a target, pair, then open a control surface. */
class DevicesActivity : BaseActivity(), ControllerListener {
    private lateinit var client: Controller
    private lateinit var status: LinearLayout
    private lateinit var found: LinearLayout
    private lateinit var saved: LinearLayout
    private lateinit var remember: CheckBox

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        client = ControllerClient.get(this)
        val c = screen(R.string.mode_wifi_controller)
        status = column().also { c.addView(it, MATCH, WRAP) }
        remember = CheckBox(this).apply { setText(R.string.remember_device); minHeight = dp(48) }
        c.addView(remember)
        c.label(getString(R.string.nearby_devices), 18f)
        found = column().also { c.addView(it, MATCH, WRAP) }
        c.button(R.string.scan_qr) { startActivityForResult(Intent(this, QrScanActivity::class.java), 1) }
        c.label(getString(R.string.manual_address), 18f)
        val host = EditText(this).apply { hint = "192.168.43.1:40000"; isSingleLine = true }
        c.addView(host, MATCH, WRAP)
        c.button(R.string.connect) {
            val text = host.text.toString().trim()
            val port = text.substringAfter(':', "").toIntOrNull()
            val address = text.substringBefore(':')
            if (port != null && port in 1..65535) client.connect(Peer(text, address, address, port), remember.isChecked)
            else host.error = getString(R.string.manual_address)
        }
        saved = column().also { c.addView(it, MATCH, WRAP) }
        intent?.data?.toString()?.let { confirmLink(it) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.data?.toString()?.let { confirmLink(it) }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        data?.getStringExtra("qr")?.let { confirmLink(it) }
    }

    private fun confirmLink(link: String) {
        val peer = client.parseQr(link)
        AlertDialog.Builder(this)
            .setMessage(if (peer == null) getString(R.string.bad_qr) else getString(R.string.confirm_connect, peer.name, peer.host))
            .setPositiveButton(android.R.string.ok) { _, _ -> if (peer != null) client.connect(peer, remember.isChecked) }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    override fun onStart() {
        super.onStart()
        client.addListener(this)
        client.startDiscovery()
        renderSaved()
    }

    override fun onStop() {
        client.stopDiscovery()
        client.removeListener(this)
        super.onStop()
    }

    override fun onPeers(peers: List<Peer>) {
        found.removeAllViews()
        if (peers.isEmpty()) found.label(getString(R.string.searching))
        peers.forEach { p ->
            // Reuse the pinned certificate when this address was remembered earlier.
            val pin = client.savedDevices().firstOrNull { it.host == p.host && it.port == p.port }?.fingerprint
            found.button("${p.name}  ${p.host}") { client.connect(p.copy(fingerprint = pin), remember.isChecked) }
        }
    }

    private fun renderSaved() {
        saved.removeAllViews()
        val devices = client.savedDevices()
        if (devices.isNotEmpty()) saved.label(getString(R.string.saved_devices), 18f)
        devices.forEach { d ->
            saved.button("${d.name}  ${d.host}") {
                client.connect(Peer(d.fingerprint, d.name, d.host, d.port, d.fingerprint), true)
            }.setOnLongClickListener {
                AlertDialog.Builder(this).setMessage(getString(R.string.forget_device, d.name))
                    .setPositiveButton(R.string.delete) { _, _ -> client.forget(d.fingerprint); renderSaved() }
                    .setNegativeButton(android.R.string.cancel, null).show()
                true
            }
        }
        val history = client.history().takeLast(10).asReversed()
        if (history.isNotEmpty()) saved.label(getString(R.string.history), 18f)
        history.forEach { saved.label("${DateFormat.format("dd/MM HH:mm", it.time)}  ${it.name}: ${it.event}", 13f) }
    }

    override fun onState(state: LinkState) {
        status.removeAllViews()
        when (state) {
            LinkState.Idle -> status.label(getString(R.string.wifi_intro))
            is LinkState.Connecting -> {
                status.label(getString(R.string.hid_connecting) + " " + state.name)
                status.button(android.R.string.cancel.let { getString(it) }) { client.disconnect() }
            }
            is LinkState.AwaitingApproval -> {
                status.label(state.code, 36f)
                status.label(getString(if (state.needsConfirm) R.string.compare_code else R.string.waiting_approval, state.name))
                if (state.needsConfirm) status.button(R.string.codes_match) { client.confirmCode() }
                status.button(getString(android.R.string.cancel)) { client.disconnect() }
            }
            is LinkState.Reconnecting -> {
                status.label(getString(R.string.reconnecting, state.attempt), 18f)
                status.button(getString(android.R.string.cancel)) { client.disconnect() }
            }
            is LinkState.Connected -> {
                status.label(getString(R.string.hid_connected, state.name), 18f)
                if (state.capabilities and Capability.POINTER != 0) {
                    status.button(R.string.mouse_only) {
                        startActivity(Intent(this, TouchpadActivity::class.java).putExtra("wifi", true))
                    }
                } else status.label(getString(R.string.no_accessibility))
                status.button(R.string.screen_control) { startActivity(Intent(this, ScreenActivity::class.java)) }
                status.button(R.string.remote_keys) { startActivity(Intent(this, RemoteActivity::class.java)) }
                status.button(R.string.files) { startActivity(Intent(this, FilesActivity::class.java)) }
                status.button(R.string.disconnect) { client.disconnect() }
                renderSaved()
            }
            is LinkState.Failed -> status.label(getString(when (state.reason) {
                FailReason.UNREACHABLE -> R.string.fail_unreachable
                FailReason.REJECTED -> R.string.fail_rejected
                FailReason.TIMEOUT -> R.string.fail_timeout
                FailReason.BUSY -> R.string.fail_busy
                FailReason.VERSION -> R.string.fail_version
                FailReason.AUTH -> R.string.fail_auth
                FailReason.RATE_LIMIT -> R.string.fail_rate
                FailReason.LOST -> R.string.fail_lost
            }), 18f)
        }
    }
}
