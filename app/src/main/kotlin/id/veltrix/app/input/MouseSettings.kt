package id.veltrix.app.input

import android.content.SharedPreferences

/**
 * Pointer feel for one connection type, edited while connected.
 * `sensitivity` is the gain of a slow, precise movement; with `acceleration` a fast swipe rises to
 * `sensitivity * speed`. The scroll factors scale wheel steps.
 */
data class MouseSettings(
    val sensitivity: Float = 1.5f,
    val speed: Float = 2.2f,
    val acceleration: Boolean = true,
    val scroll: Float = 1f,
    val sideScroll: Float = 1f,
    /** Bluetooth only: reports per second. */
    val reportRate: Int = 60,
) {
    fun save(prefs: SharedPreferences, transport: String) = prefs.edit()
        .putFloat("m_${transport}_sens", sensitivity).putFloat("m_${transport}_speed", speed)
        .putBoolean("m_${transport}_accel", acceleration).putFloat("m_${transport}_scroll", scroll)
        .putFloat("m_${transport}_side", sideScroll).putInt("m_${transport}_rate", reportRate).apply()

    companion object {
        fun load(prefs: SharedPreferences, transport: String): MouseSettings {
            val d = MouseSettings()
            // 0.3.0 had one sensitivity for everything.
            val old = prefs.getInt("sensitivity", 15) / 10f
            return MouseSettings(
                prefs.getFloat("m_${transport}_sens", old), prefs.getFloat("m_${transport}_speed", d.speed),
                prefs.getBoolean("m_${transport}_accel", d.acceleration), prefs.getFloat("m_${transport}_scroll", d.scroll),
                prefs.getFloat("m_${transport}_side", d.sideScroll), prefs.getInt("m_${transport}_rate", d.reportRate),
            )
        }
    }
}
