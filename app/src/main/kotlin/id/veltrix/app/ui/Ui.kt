package id.veltrix.app.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import id.veltrix.app.R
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
        val language = p.getString("lang", "")!!
        val night = when (p.getString("theme", "")) {
            "light" -> Configuration.UI_MODE_NIGHT_NO
            "dark" -> Configuration.UI_MODE_NIGHT_YES
            else -> 0
        }
        if (language.isEmpty() && night == 0) return super.attachBaseContext(base)
        // Only the chosen fields: copying the whole configuration would pin orientation and size,
        // so a rotated screen would still report the old ones.
        val override = Configuration()
        override.fontScale = 0f // unset, keeps the system font size
        if (language.isNotEmpty()) override.setLocale(Locale.forLanguageTag(language))
        if (night != 0) override.uiMode = night
        super.attachBaseContext(base.createConfigurationContext(override))
    }

    /** Content below the status bar/cutout and above gesture areas, over the backdrop. */
    fun setRoot(view: View) {
        view.setOnApplyWindowInsetsListener { v, insets ->
            val pad = if (Build.VERSION.SDK_INT >= 30) {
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
        val column = column().apply { setPadding(dp(16), dp(12), dp(16), dp(24)) }
        column.label(getString(titleRes), 28f).apply { typeface = android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL) }
        setRoot(ScrollView(this).apply { addView(column, MATCH, WRAP) })
        return column
    }

    /** Hides the navigation bar on control surfaces (Android may reveal it temporarily). */
    fun immersive() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.let {
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                it.hide(WindowInsets.Type.navigationBars())
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        }
    }

    /** One short fade on entry; cheap, and skipped when the system turns animations off. */
    override fun onPostCreate(savedInstanceState: Bundle?) {
        super.onPostCreate(savedInstanceState)
        val content = findViewById<View>(android.R.id.content)
        content.alpha = 0f
        content.translationY = dp(8).toFloat()
        content.animate().alpha(1f).translationY(0f).setDuration(160).start()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        actionBar?.hide()
    }
}

// --- glass components ----------------------------------------------------------------------------

private fun Context.panel(fill: Int, edge: Int, radius: Int) = GradientDrawable().apply {
    cornerRadius = dp(radius).toFloat()
    setColor(getColor(fill))
    setStroke(maxOf(1, dp(1)), getColor(edge))
}

/** A translucent panel with a hairline edge. */
fun Context.glass(radius: Int = 16): Drawable = panel(R.color.glass, R.color.glass_edge, radius)

/** Glass that ripples when pressed and tints when activated (selected tab, latched key). */
fun Context.glassButton(radius: Int = 14): Drawable {
    val states = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_activated), panel(R.color.accent_soft, R.color.accent, radius))
        addState(intArrayOf(android.R.attr.state_pressed), panel(R.color.accent_soft, R.color.glass_edge, radius))
        addState(intArrayOf(), glass(radius))
    }
    return RippleDrawable(ColorStateList.valueOf(getColor(R.color.accent_soft)), states, null)
}

fun Context.icon(res: Int, color: Int = R.color.text): Drawable =
    getDrawable(res)!!.mutate().apply { setTint(getColor(color)) }

fun View.margins(left: Int = 0, top: Int = 0, right: Int = 0, bottom: Int = 0) {
    (layoutParams as ViewGroup.MarginLayoutParams).setMargins(context.dp(left), context.dp(top), context.dp(right), context.dp(bottom))
}

fun Button.asGlass(): Button = apply {
    background = context.glassButton()
    stateListAnimator = null
    isAllCaps = false
    setTextColor(context.getColorStateList(R.color.text))
}

fun Context.iconButton(res: Int, description: CharSequence, onClick: () -> Unit) = ImageButton(this).apply {
    setImageDrawable(icon(res))
    background = glassButton()
    contentDescription = description
    tooltipText = description
    scaleType = ImageView.ScaleType.CENTER
    setOnClickListener { onClick() }
}

fun Context.column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

fun LinearLayout.label(text: CharSequence, size: Float = 15f): TextView = TextView(context).also {
    it.text = text
    it.textSize = size
    it.setTextColor(context.getColor(if (size < 15f) R.color.text_dim else R.color.text))
    it.setPadding(context.dp(2), context.dp(6), context.dp(2), context.dp(6))
    addView(it, MATCH, WRAP)
}

/** A glass panel that groups related content. */
fun LinearLayout.card(): LinearLayout = context.column().also {
    it.background = context.glass(20)
    it.setPadding(context.dp(12), context.dp(8), context.dp(12), context.dp(12))
    addView(it, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = context.dp(10) })
}

fun LinearLayout.button(text: CharSequence, iconRes: Int = 0, onClick: () -> Unit): Button = Button(context).also {
    it.text = text
    it.asGlass()
    it.minHeight = context.dp(52)
    if (iconRes != 0) {
        it.gravity = Gravity.CENTER_VERTICAL or Gravity.START
        it.setPadding(context.dp(16), 0, context.dp(16), 0)
        it.compoundDrawablePadding = context.dp(12)
        it.setCompoundDrawablesRelativeWithIntrinsicBounds(context.icon(iconRes, R.color.accent), null, null, null)
    }
    it.setOnClickListener { onClick() }
    addView(it, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = context.dp(6) })
}

fun LinearLayout.button(res: Int, onClick: () -> Unit) = button(context.getString(res), 0, onClick)
fun LinearLayout.button(res: Int, iconRes: Int, onClick: () -> Unit) = button(context.getString(res), iconRes, onClick)

/** A large navigation entry: icon, title and one line of explanation. */
fun LinearLayout.tile(iconRes: Int, title: Int, subtitle: Int, onClick: () -> Unit): View {
    val row = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(context.dp(16), context.dp(14), context.dp(16), context.dp(14))
        background = context.glassButton(20)
        isClickable = true
        isFocusable = true
        contentDescription = context.getString(title)
        setOnClickListener { onClick() }
    }
    row.addView(ImageView(context).apply { setImageDrawable(context.icon(iconRes, R.color.accent)) }, context.dp(28), context.dp(28))
    val texts = context.column()
    texts.label(context.getString(title), 17f).setPadding(0, 0, 0, 0)
    texts.label(context.getString(subtitle), 13f).setPadding(0, context.dp(2), 0, 0)
    row.addView(texts, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = context.dp(16) })
    addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = context.dp(10) })
    return row
}

/** Equal-width cells with an icon above a label, `columns` per row. */
fun LinearLayout.grid(columns: Int, items: List<Triple<String, Int, () -> Unit>>) {
    for (chunk in items.chunked(columns)) {
        val row = LinearLayout(context)
        for ((text, iconRes, action) in chunk) {
            row.addView(Button(context).apply {
                this.text = text
                asGlass()
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                minHeight = context.dp(56)
                minWidth = 0; minimumWidth = 0
                setPadding(context.dp(4), context.dp(8), context.dp(4), context.dp(8))
                if (iconRes != 0) setCompoundDrawablesWithIntrinsicBounds(null, context.icon(iconRes, R.color.accent), null, null)
                setOnClickListener { action() }
            }, LinearLayout.LayoutParams(0, MATCH, 1f).apply { setMargins(context.dp(3), context.dp(3), context.dp(3), context.dp(3)) })
        }
        repeat(columns - chunk.size) { row.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f)) }
        addView(row, MATCH, WRAP)
    }
}
