package id.veltrix.app.ui

import android.app.AlertDialog
import android.content.Context
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import id.veltrix.app.R
import id.veltrix.app.input.MouseSettings
import kotlin.math.roundToInt

private val RATES = listOf(45, 60, 90)

/** Sliders for one connection type. Every change is applied and stored at once. */
fun Context.mouseSettingsDialog(transport: String, current: MouseSettings, changed: (MouseSettings) -> Unit) {
    var value = current
    val box = column().apply { setPadding(dp(16), dp(4), dp(16), 0) }
    fun update(next: MouseSettings) {
        value = next
        next.save(Prefs.of(this), transport)
        changed(next)
    }
    fun fill() {
        box.removeAllViews()
        var speedBar: SeekBar? = null
        /** A slider over `from..to` in tenths. */
        fun factor(title: Int, from: Float, to: Float, now: Float, set: (Float) -> MouseSettings): SeekBar {
            val label = box.label("${getString(title)}: $now")
            return box.slider(getString(title), ((to - from) * 10).roundToInt(), ((now - from) * 10).roundToInt()) { step ->
                val v = ((from * 10).roundToInt() + step) / 10f
                label.text = "${getString(title)}: $v"
                update(set(v))
            }
        }
        factor(R.string.sensitivity, 0.3f, 4f, value.sensitivity) { value.copy(sensitivity = it) }
        box.addView(CheckBox(this).apply {
            setText(R.string.acceleration)
            isChecked = value.acceleration
            minHeight = dp(48)
            setOnCheckedChangeListener { _, on -> update(value.copy(acceleration = on)); speedBar?.isEnabled = on }
        })
        speedBar = factor(R.string.pointer_speed, 1f, 3f, value.speed) { value.copy(speed = it) }
        speedBar.isEnabled = value.acceleration
        factor(R.string.scroll_sensitivity, 0.3f, 3f, value.scroll) { value.copy(scroll = it) }
        factor(R.string.side_scroll_sensitivity, 0.3f, 3f, value.sideScroll) { value.copy(sideScroll = it) }
        if (transport == "bt") {
            val rate = box.label(getString(R.string.report_rate, value.reportRate))
            box.slider(getString(R.string.report_rate, value.reportRate), RATES.size - 1, RATES.indexOf(value.reportRate).coerceAtLeast(0)) {
                rate.text = getString(R.string.report_rate, RATES[it])
                update(value.copy(reportRate = RATES[it]))
            }
            box.label(getString(R.string.report_rate_help), 13f)
        }
    }
    fill()
    val dialog = AlertDialog.Builder(this).setTitle(R.string.mouse_settings)
        .setView(ScrollView(this).apply { addView(box, MATCH, WRAP) })
        .setPositiveButton(android.R.string.ok, null)
        .setNeutralButton(R.string.reset_default, null)
        .show()
    // Set after show() so that resetting does not close the dialog.
    dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { update(MouseSettings()); fill() }
}

private fun LinearLayout.slider(description: String, steps: Int, now: Int, changed: (Int) -> Unit) = SeekBar(context).also {
    it.max = steps
    it.progress = now
    it.contentDescription = description
    it.minimumHeight = context.dp(40)
    it.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(s: SeekBar, progress: Int, fromUser: Boolean) { if (fromUser) changed(progress) }
        override fun onStartTrackingTouch(s: SeekBar) {}
        override fun onStopTrackingTouch(s: SeekBar) {}
    })
    addView(it, MATCH, WRAP)
}
