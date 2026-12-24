package id.veltrix.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.os.Bundle
import android.os.Debug
import id.veltrix.app.R
import id.veltrix.app.bt.Hid
import id.veltrix.app.core.AppLog

class DiagnosticsActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val c = screen(R.string.diagnostics)
        val report = buildString {
            val info = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
            val rt = Runtime.getRuntime()
            appendLine("${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("PSS ${info.totalPss / 1024} MB, Java heap ${(rt.totalMemory() - rt.freeMemory()) / 1048576} MB, native heap ${Debug.getNativeHeapAllocatedSize() / 1048576} MB")
            appendLine("Bluetooth HID: ${Hid.state}, permission=${Hid.hasPermission(this@DiagnosticsActivity)}")
            val target = id.veltrix.app.target.TargetController.get(this@DiagnosticsActivity)
            val a11y = id.veltrix.app.target.VeltrixAccessibilityService
            appendLine("Accessibility: enabled=${target.accessibilityEnabled()} connected=${target.accessibilityRunning()} restrictedLikely=${Restriction.likely(this@DiagnosticsActivity)}")
            appendLine("Gestures: completed=${a11y.completed} cancelled=${a11y.cancelled} rejected=${a11y.rejected}")
            appendLine("Veltrix keyboard: ${target.imeEnabled()}")
            appendLine("Target Mode: ${target.status.enabled}")
            appendLine()
            append(AppLog.dump())
        }
        c.button(R.string.copy_log) {
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Veltrix", report))
        }
        c.label(report, 13f).setTextIsSelectable(true)
    }
}
