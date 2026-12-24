package id.veltrix.app.core

import android.util.Log

/** Bounded in-memory diagnostic log. Never pass secrets, text input or file contents. */
object AppLog {
    private val lines = ArrayDeque<String>()

    @Synchronized
    fun add(message: String) {
        if (lines.size >= 200) lines.removeFirst()
        lines.addLast("%tT %s".format(System.currentTimeMillis(), message))
        Log.i("Veltrix", message)
    }

    @Synchronized
    fun dump(): String = lines.joinToString("\n")
}
