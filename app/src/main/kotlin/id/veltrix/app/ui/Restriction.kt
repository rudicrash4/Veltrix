package id.veltrix.app.ui

import android.app.AppOpsManager
import android.content.Context
import android.content.pm.PackageInstaller
import android.os.Build

object Restriction {
    /**
     * Android 13+ greys out Accessibility for apps installed from a file until the user allows
     * restricted settings. There is no public query for the block itself, so this checks the source.
     */
    fun likely(c: Context): Boolean {
        if (Build.VERSION.SDK_INT < 33) return false
        val source = runCatching { c.packageManager.getInstallSourceInfo(c.packageName).packageSource }.getOrNull()
        return source == PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE || source == PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE
    }

    /** Facts about why the service might not start, to copy and send. Reads state only. */
    fun report(c: Context): String = buildString {
        val target = id.veltrix.app.target.TargetController.get(c)
        appendLine("${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.DISPLAY}")
        val declared = runCatching {
            c.getSystemService(android.view.accessibility.AccessibilityManager::class.java).installedAccessibilityServiceList
                .any { it.resolveInfo.serviceInfo.packageName == c.packageName }
        }.getOrNull()
        appendLine("Accessibility: listed=$declared enabled=${target.accessibilityEnabled()} connected=${target.accessibilityRunning()}")
        if (Build.VERSION.SDK_INT >= 30) {
            val info = runCatching { c.packageManager.getInstallSourceInfo(c.packageName) }.getOrNull()
            appendLine("Installed by: ${info?.installingPackageName} (started by ${info?.initiatingPackageName})")
            if (Build.VERSION.SDK_INT >= 33) appendLine("Package source: ${info?.packageSource}")
        }
        if (Build.VERSION.SDK_INT >= 33) {
            // 0 allowed, 1 ignored, 2 errored, 3 default. Not every system defines the operation.
            val mode = runCatching {
                c.getSystemService(AppOpsManager::class.java)
                    .unsafeCheckOpNoThrow("android:access_restricted_settings", android.os.Process.myUid(), c.packageName)
            }.getOrElse { "unavailable" }
            appendLine("Restricted settings op: $mode")
        }
    }
}
