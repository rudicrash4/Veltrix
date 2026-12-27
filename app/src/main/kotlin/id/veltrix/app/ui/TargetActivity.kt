package id.veltrix.app.ui

import android.Manifest
import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.CheckBox
import android.widget.ImageView
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import id.veltrix.app.R
import id.veltrix.app.api.Target
import id.veltrix.app.api.TargetStatus
import id.veltrix.app.target.TargetController

class TargetActivity : BaseActivity() {
    private lateinit var target: Target
    private val listener: (TargetStatus) -> Unit = { render(it) }
    private var testResult = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        target = TargetController.get(this)
    }

    override fun onStart() { super.onStart(); target.addListener(listener) }
    override fun onStop() { target.removeListener(listener); super.onStop() }
    override fun onResume() { super.onResume(); render(target.status) }

    private fun render(s: TargetStatus) {
        val c = screen(R.string.target_mode)
        c.label(getString(if (s.enabled) R.string.target_on else R.string.target_off), 18f)
        s.pending?.let { p ->
            c.label(getString(R.string.pair_request, p.name, p.fingerprint.take(16)), 17f)
            c.label(getString(R.string.optional_code, p.code), 13f)
            val remember = CheckBox(this).apply { setText(R.string.remember_device); isChecked = p.remembered; minHeight = dp(48) }
            c.addView(remember)
            c.grid(2, listOf(
                Triple(getString(R.string.accept), R.drawable.ic_check) { target.approve(remember.isChecked) },
                Triple(getString(R.string.reject), R.drawable.ic_close) { target.reject() },
            ))
        }
        s.connectedName?.let { name ->
            c.label(getString(R.string.controlled_by, name), 18f)
            if (s.streaming) c.label(getString(R.string.screen_shared))
            c.button(R.string.stop_session, R.drawable.ic_close) { target.stopSession() }
            c.button(R.string.files, R.drawable.ic_files) { startActivity(Intent(this, FilesActivity::class.java).putExtra("target", true)) }
        }
        c.button(if (s.enabled) R.string.disable_target else R.string.enable_target, R.drawable.ic_power) {
            if (s.enabled) target.disable() else enable()
        }
        c.label(getString(R.string.permissions), 18f)
        accessibility(c)
        c.label(getString(R.string.capability_ime, state(target.imeEnabled())))
        c.button(R.string.open_ime) { explain(R.string.ime_why, Settings.ACTION_INPUT_METHOD_SETTINGS) }
        c.label(getString(R.string.capability_screen))
        val clipboard = CheckBox(this).apply { setText(R.string.clipboard_sync); isChecked = target.clipboardSync; minHeight = dp(48) }
        clipboard.setOnCheckedChangeListener { _, on -> target.clipboardSync = on }
        c.addView(clipboard)
        if (target.clipboardSync && s.connectedName != null) {
            c.button(R.string.send_clipboard) {
                getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.let { target.sendClipboard(it.toString()) }
            }
        }
        if (s.enabled) {
            c.label(getString(R.string.your_address, s.addresses.joinToString { "$it:${s.port}" }.ifEmpty { getString(R.string.no_network) }))
            s.qrUri?.let { uri ->
                c.addView(ImageView(this).apply {
                    setImageBitmap(qr(uri))
                    contentDescription = getString(R.string.qr_code)
                    adjustViewBounds = true
                }, MATCH, dp(280))
            }
        }
        val trusted = target.trustedControllers()
        if (trusted.isNotEmpty()) c.label(getString(R.string.saved_devices), 18f)
        trusted.forEach { d ->
            val card = c.card()
            card.label("${d.name}  ${d.fingerprint.take(16)}")
            card.addView(CheckBox(this).apply {
                setText(R.string.auto_accept)
                isChecked = d.autoAccept
                minHeight = dp(48)
                setOnCheckedChangeListener { _, on -> target.setAutoAccept(d.fingerprint, on) }
            })
            card.button(getString(R.string.revoke, d.name)) { target.revoke(d.fingerprint) }
        }
    }

    private fun accessibility(c: android.widget.LinearLayout) {
        val enabled = target.accessibilityEnabled()
        val running = target.accessibilityRunning()
        val label = if (running) R.string.a11y_running else if (enabled) R.string.a11y_not_running else R.string.a11y_off
        c.label(getString(R.string.capability_touch, getString(label)))
        if (enabled && !running) c.label(getString(R.string.a11y_restart_help))
        if (!enabled) {
            c.label(getString(R.string.restricted_help), 13f)
            c.button(R.string.open_app_info, R.drawable.ic_info) {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", packageName, null)))
            }
        }
        c.button(R.string.open_accessibility) { explain(R.string.accessibility_why, Settings.ACTION_ACCESSIBILITY_SETTINGS) }
        if (!running) {
            c.button(R.string.a11y_report, R.drawable.ic_clipboard) {
                getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(android.content.ClipData.newPlainText("Veltrix", Restriction.report(this)))
            }
            return
        }
        // Self test: the service taps this button exactly as a remote command would.
        var clicked = false
        val probe = c.button(R.string.a11y_test) {
            clicked = true
        }
        if (testResult != 0) c.label(getString(testResult))
        c.button(R.string.a11y_test_run) {
            val service = id.veltrix.app.target.VeltrixAccessibilityService.instance ?: return@button
            val at = IntArray(2).also { probe.getLocationOnScreen(it) }
            val size = android.graphics.Point()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealSize(size)
            clicked = false
            service.gesture(1, (at[0] + probe.width / 2f) / (size.x - 1), (at[1] + probe.height / 2f) / (size.y - 1))
            probe.postDelayed({
                testResult = if (clicked) R.string.a11y_test_ok else R.string.a11y_test_failed
                render(target.status)
            }, 1500)
        }
    }

    private fun state(on: Boolean) = getString(if (on) R.string.granted else R.string.permission_required)

    private fun enable() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        } else target.enable()
    }

    // Target Mode still works without notifications; Android then hides the alerts.
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) = target.enable()

    private fun explain(message: Int, action: String) {
        AlertDialog.Builder(this).setMessage(message)
            .setPositiveButton(android.R.string.ok) { _, _ -> startActivity(Intent(action)) }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun qr(text: String): Bitmap {
        val size = 512
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
        val pixels = IntArray(size * size) { if (matrix.get(it % size, it / size)) Color.BLACK else Color.WHITE }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.RGB_565)
    }
}
