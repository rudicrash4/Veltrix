package id.veltrix.app.ui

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
}
