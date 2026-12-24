package id.veltrix.app.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale

class VeltrixApp : Application()

object Prefs {
    fun of(c: Context) = c.getSharedPreferences("veltrix", Context.MODE_PRIVATE)!!
}

val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

/** Applies language/theme preferences and window insets for every screen. */
open class BaseActivity : Activity() {
    override fun attachBaseContext(base: Context) {
        val p = Prefs.of(base)
        val config = Configuration(base.resources.configuration)
        p.getString("lang", "")!!.takeIf { it.isNotEmpty() }?.let { config.setLocale(Locale.forLanguageTag(it)) }
        val night = when (p.getString("theme", "")) {
            "light" -> Configuration.UI_MODE_NIGHT_NO
            "dark" -> Configuration.UI_MODE_NIGHT_YES
            else -> null
        }
        if (night != null) config.uiMode = config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv() or night
        super.attachBaseContext(base.createConfigurationContext(config))
    }

    /** Content below the status bar/cutout and above gesture areas. */
    fun setRoot(view: View) {
        view.setOnApplyWindowInsetsListener { v, insets ->
            val pad = if (android.os.Build.VERSION.SDK_INT >= 30) {
                val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
                intArrayOf(i.left, i.top, i.right, i.bottom)
            } else {
                @Suppress("DEPRECATION")
                intArrayOf(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            v.setPadding(pad[0], pad[1], pad[2], pad[3])
            insets
        }
        setContentView(view)
        view.requestApplyInsets()
    }

    /** Scrollable column screen with a title; returns the column. */
    fun screen(titleRes: Int): LinearLayout {
        val column = column().apply { setPadding(dp(16), dp(8), dp(16), dp(24)) }
        column.label(getString(titleRes), 24f)
        setRoot(ScrollView(this).apply { addView(column, MATCH, WRAP) })
        return column
    }

    /** Hides the navigation bar on control surfaces (Android may reveal it temporarily). */
    fun immersive() {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.let {
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                it.hide(WindowInsets.Type.navigationBars())
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        actionBar?.hide()
    }
}

fun Context.column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

fun LinearLayout.label(text: CharSequence, size: Float = 15f): TextView = TextView(context).also {
    it.text = text
    it.textSize = size
    it.setPadding(0, context.dp(6), 0, context.dp(6))
    addView(it, MATCH, WRAP)
}

fun LinearLayout.button(text: CharSequence, onClick: () -> Unit): Button = Button(context).also {
    it.text = text
    it.isAllCaps = false
    it.minHeight = context.dp(48)
    it.setOnClickListener { onClick() }
    addView(it, MATCH, WRAP)
}

fun LinearLayout.button(res: Int, onClick: () -> Unit) = button(context.getString(res), onClick)

/** Equal-width buttons, `columns` per row. */
fun LinearLayout.grid(columns: Int, items: List<Pair<String, () -> Unit>>) {
    for (chunk in items.chunked(columns)) {
        val row = LinearLayout(context)
        for ((text, action) in chunk) {
            row.addView(Button(context).apply {
                this.text = text
                isAllCaps = false
                minHeight = context.dp(48)
                setOnClickListener { action() }
            }, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        repeat(columns - chunk.size) { row.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f)) }
        addView(row, MATCH, WRAP)
    }
}
