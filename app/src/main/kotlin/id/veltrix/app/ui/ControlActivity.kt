package id.veltrix.app.ui

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import id.veltrix.app.R
import id.veltrix.app.api.Capability
import id.veltrix.app.api.ControllerListener
import id.veltrix.app.api.LinkState
import id.veltrix.app.bt.Hid
import id.veltrix.app.bt.HidState
import id.veltrix.app.input.ControlLink
import id.veltrix.app.input.WifiLink
import id.veltrix.app.net.ControllerClient
import id.veltrix.app.usb.UsbHid
import id.veltrix.app.usb.UsbState

/**
 * Mouse, keyboard and shortcuts over one connection ("bt", "usb" or "wifi"). Switching tabs swaps
 * the surface only; the session is not touched.
 */
class ControlActivity : BaseActivity(), ControllerListener {
    private val transport by lazy { intent.getStringExtra(TRANSPORT) ?: "bt" }
    private val client by lazy { ControllerClient.get(this) }
    private val wifi by lazy { WifiLink(client) }
    private val link: ControlLink by lazy { when (transport) { "wifi" -> wifi; "usb" -> UsbHid; else -> Hid } }
    private var tab = "mouse"
    private var status: TextView? = null
    private var capabilities = -1
    private var keys: KeyState? = null
    private val modifierViews = ArrayList<Pair<View, Int>>()
    internal var mouse = id.veltrix.app.input.MouseSettings()
        private set

    /** The pointer link: a modifier held or latched on the keyboard applies to clicks and scrolls. */
    private val pointer by lazy {
        object : ControlLink by link {
            override fun button(mask: Int, down: Boolean) {
                if (down) keys?.attach()
                link.button(mask, down)
                if (!down) { keys?.detach(); showLatched() }
            }
            override fun click(mask: Int) {
                keys?.attach()
                link.click(mask)
                keys?.detach(); showLatched()
            }
            override fun scroll(steps: Int) { keys?.attach(); link.scroll(steps) }
            override fun pan(steps: Int) { keys?.attach(); link.pan(steps) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tab = savedInstanceState?.getString(TAB) ?: intent.getStringExtra(TAB) ?: "mouse"
        apply(id.veltrix.app.input.MouseSettings.load(Prefs.of(this), transport))
        if (savedInstanceState == null && tab == "combo") requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE
        build()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(TAB, tab)
        super.onSaveInstanceState(outState)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        keys?.clear()
        link.releaseAll()
        build()
    }

    private fun apply(settings: id.veltrix.app.input.MouseSettings) {
        mouse = settings
        if (transport == "bt") Hid.reportRate = settings.reportRate
    }

    private fun show(next: String) {
        if (next == tab) return
        keys?.clear()
        link.releaseAll()
        // Combo is meant for landscape; the rotate button still switches it.
        if (next == "combo") requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE
        else if (tab == "combo") requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        tab = next
        build()
    }

    private fun build() {
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        keys = null
        modifierViews.clear()
        // The phone keyboard left open would squeeze the PC keyboard, above all after rotating.
        getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            .hideSoftInputFromWindow(window.decorView.windowToken, 0)
        val root = column().apply { isFocusableInTouchMode = true }
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(6), dp(4), dp(6), 0) }
        val height = dp(if (landscape) 40 else 48)
        fun add(icon: Int, label: Int, selected: Boolean = false, action: () -> Unit) {
            header.addView(iconButton(icon, getString(label), action).apply { isActivated = selected },
                LinearLayout.LayoutParams(0, height, 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        }
        add(R.drawable.ic_mouse, R.string.mouse, tab == "mouse") { show("mouse") }
        add(R.drawable.ic_keyboard, R.string.keyboard, tab == "keyboard") { show("keyboard") }
        add(R.drawable.ic_combo, R.string.combo, tab == "combo") { show("combo") }
        add(R.drawable.ic_bolt, R.string.shortcuts, tab == "shortcuts") { show("shortcuts") }
        if (transport == "wifi") {
            add(R.drawable.ic_screen, R.string.screen_control) { startActivity(Intent(this, ScreenActivity::class.java)); finish() }
        }
        if (tab == "keyboard" || tab == "combo") add(R.drawable.ic_rotate, R.string.rotate) {
            requestedOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
            else ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE
        }
        add(R.drawable.ic_power, R.string.disconnect) { disconnect() }
        // Always in the top corner while there is a pointer to tune.
        if (tab == "mouse" || tab == "combo") add(R.drawable.ic_settings, R.string.mouse_settings) {
            mouseSettingsDialog(transport, mouse, ::apply)
        }
        root.addView(header, MATCH, WRAP)
        status = TextView(this).apply {
            textSize = 12f
            setTextColor(getColor(R.color.text_dim))
            setPadding(dp(12), dp(2), dp(12), 0)
            visibility = View.GONE
        }
        root.addView(status, MATCH, WRAP)
        val content = when (tab) {
            "keyboard" -> keyboard(landscape, false)
            "combo" -> combo(landscape)
            "shortcuts" -> shortcuts()
            else -> mouse()
        }
        root.addView(content, LinearLayout.LayoutParams(MATCH, 0, 1f))
        setRoot(root)
        root.requestFocus() // not the text field, which would raise the phone keyboard
        immersive()
        checkConnection()
    }

    private fun say(text: CharSequence?) {
        status?.text = text
        status?.visibility = if (text.isNullOrEmpty()) View.GONE else View.VISIBLE
    }

    private fun disconnect() {
        keys?.clear()
        when (transport) {
            "wifi" -> client.disconnect()
            "usb" -> UsbHid.disconnect(this)
            else -> Hid.disconnect()
        }
        finish()
    }

    // --- mouse --------------------------------------------------------------------------------

    private fun buttons() = if (transport == "wifi") listOf(R.string.click_left to 1, R.string.long_press to 2)
    else listOf(R.string.click_left to 1, R.string.click_middle to 4, R.string.click_right to 2)

    private fun trackpad(maxShare: Float = 1f) = TrackpadFrame(this, pointer, buttons(), { mouse }, maxShare)

    private fun mouse(): View {
        if (transport != "wifi") return trackpad()
        val column = column()
        column.addView(trackpad(), LinearLayout.LayoutParams(MATCH, 0, 1f))
        column.addView(column().apply {
            setPadding(dp(7), 0, dp(7), dp(6))
            // Over Wi-Fi the target only receives touches; a connected HID link gives real mouse events.
            if (Hid.state == HidState.CONNECTED) button(R.string.real_mouse_bt, R.drawable.ic_bluetooth) { useReal("bt") }
            else if (UsbHid.state == UsbState.CONNECTED) button(R.string.real_mouse_usb, R.drawable.ic_usb) { useReal("usb") }
            else label(getString(R.string.touch_emulation_note), 12f)
            grid(3, listOf(R.string.nav_back to R.drawable.ic_back, R.string.nav_home to R.drawable.ic_home, R.string.recents to R.drawable.ic_recents)
                .mapIndexed { i, (text, icon) -> Triple(getString(text), icon) { client.nav(i + 1) } })
        }, MATCH, WRAP)
        return column
    }

    private fun useReal(other: String) {
        startActivity(intent(this, other, tab))
        finish()
    }

    // --- keyboard -----------------------------------------------------------------------------

    /** Keyboard on the left and the pad on the right; in portrait the pad sits above the keys. */
    private fun combo(landscape: Boolean): View {
        val keys = keyboard(landscape, true)
        val both = LinearLayout(this)
        if (landscape) {
            both.addView(keys, LinearLayout.LayoutParams(0, MATCH, 1f))
            both.addView(trackpad(maxShare = 0.38f), LinearLayout.LayoutParams(WRAP, MATCH))
        } else {
            both.orientation = LinearLayout.VERTICAL
            both.addView(trackpad(), LinearLayout.LayoutParams(MATCH, 0, 9f))
            both.addView(keys, LinearLayout.LayoutParams(MATCH, 0, 11f))
        }
        return both
    }

    private fun keyboard(landscape: Boolean, combined: Boolean): View {
        keys = KeyState(link::consumer, link::keys)
        val root = column().apply { setPadding(dp(4), dp(2), dp(4), dp(4)) }
        if (!landscape && !combined) {
            root.label(getString(if (transport == "wifi") R.string.wifi_keyboard_note else R.string.layout_note), 12f)
            root.addView(phoneInput(), MATCH, WRAP)
        }
        val rows = column()
        for (row in if (landscape) PcLayout.landscape else PcLayout.portrait) {
            val line = LinearLayout(this).apply { isBaselineAligned = false }
            for (key in row) {
                val gap = dp(if (combined) 1 else 2)
                line.addView(keyView(key, landscape && !combined), LinearLayout.LayoutParams(0, MATCH, key.weight).apply {
                    setMargins(gap, gap, gap, gap)
                })
            }
            rows.addView(line, LinearLayout.LayoutParams(MATCH, 0, 1f))
        }
        root.addView(rows, LinearLayout.LayoutParams(MATCH, 0, 1f))
        return root
    }

    private fun keyIcon(key: Key): Int = when {
        key.modifier == SHIFT -> R.drawable.ic_shift
        key.modifier == META -> R.drawable.ic_meta
        else -> when (key.usage) {
            0x2A -> R.drawable.ic_backspace
            0x28 -> R.drawable.ic_enter
            0x52 -> R.drawable.ic_up
            0x51 -> R.drawable.ic_down
            0x50 -> R.drawable.ic_left
            0x4F -> R.drawable.ic_right
            else -> 0
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun keyView(key: Key, landscape: Boolean): View {
        val icon = keyIcon(key)
        val view: View = if (icon != 0) ImageButton(this).apply {
            setImageDrawable(icon(icon))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(2), dp(6), dp(2), dp(6))
            contentDescription = key.label
        } else Button(this).apply {
            text = key.label
            asGlass()
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (key.label.length > 2) 11f else if (landscape) 13f else 15f)
            setPadding(0, 0, 0, 0)
            minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
        }
        view.background = glassButton(8)
        view.tag = key
        if (key.modifier != 0) modifierViews.add(view to key.modifier)
        else if (transport == "wifi" && !wifi.supports(key.usage)) {
            view.isEnabled = false
            view.alpha = 0.35f
        }
        // Separate views receive separate fingers, so chords such as Ctrl+Shift+Esc work.
        view.setOnTouchListener { v, e ->
            if (!v.isEnabled) return@setOnTouchListener false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { v.isPressed = true; v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); keys?.down(key) }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { v.isPressed = false; keys?.up(key) }
            }
            if (e.actionMasked != MotionEvent.ACTION_MOVE) showLatched()
            true
        }
        return view
    }

    private fun showLatched() = modifierViews.forEach { (view, mask) -> view.isActivated = (keys?.latched ?: 0) and mask != 0 }

    /** Typing with the phone's own keyboard, sent live. */
    private fun phoneInput() = EditText(this).apply {
        setHint(R.string.type_here)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        isSaveEnabled = false
        setTextColor(getColor(R.color.text))
        addTextChangedListener(object : TextWatcher {
            private var before = ""
            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) { before = s.toString() }
            override fun onTextChanged(s: CharSequence, start: Int, b: Int, count: Int) {}
            override fun afterTextChanged(s: Editable) {
                val now = s.toString()
                val same = now.commonPrefixWith(before).length
                repeat(before.length - same) { link.key(keys?.latched?.and(FN.inv()) ?: 0, 0x2A) }
                if (link.type(now.substring(same)) > 0) Toast.makeText(context, R.string.untypeable, Toast.LENGTH_SHORT).show()
            }
        })
    }

    // --- shortcuts ----------------------------------------------------------------------------

    private data class Shortcut(val name: String, val mods: Int, val usage: Int)

    /** Stored as "name\tmods\tusage", one per line. */
    private fun custom(): List<Shortcut> = Prefs.of(this).getString("shortcuts", "")!!.lines().mapNotNull {
        val p = it.split('\t')
        if (p.size == 3) Shortcut(p[0], p[1].toIntOrNull() ?: 0, p[2].toIntOrNull() ?: 0) else null
    }

    private fun save(list: List<Shortcut>) = Prefs.of(this).edit()
        .putString("shortcuts", list.joinToString("\n") { "${it.name}\t${it.mods}\t${it.usage}" }).apply()

    private fun shortcuts(): View {
        val c = column().apply { setPadding(dp(12), 0, dp(12), dp(16)) }
        if (transport == "wifi") {
            val card = c.card()
            val input = EditText(this).apply { setHint(R.string.text_to_send); isSaveEnabled = false; setTextColor(getColor(R.color.text)) }
            card.addView(input, MATCH, WRAP)
            card.button(R.string.send_text, R.drawable.ic_send) { client.text(input.text.toString()); input.text.clear() }
            card.button(R.string.send_clipboard, R.drawable.ic_clipboard) { sendClipboard() }
        }
        val presets = c.card()
        presets.label(getString(R.string.shortcut_note), 13f)
        presets.grid(4, listOf(
            "Ctrl+C" to (CTRL to 0x06), "Ctrl+V" to (CTRL to 0x19), "Ctrl+X" to (CTRL to 0x1B),
            "Ctrl+A" to (CTRL to 0x04), "Ctrl+Z" to (CTRL to 0x1D), "Alt+Tab" to (ALT to 0x2B),
            "Meta" to (META to 0), "Meta+Tab" to (META to 0x2B),
        ).map { (name, k) -> Triple(name, 0) { link.key(k.first, k.second) } })
        val media = c.card()
        media.label(getString(R.string.media_and_nav), 17f)
        val consumer = listOf(
            Triple(R.string.nav_back, R.drawable.ic_back, 0x224), Triple(R.string.nav_home, R.drawable.ic_home, 0x223),
            Triple(R.string.play_pause, R.drawable.ic_play, 0xCD), Triple(R.string.mute, R.drawable.ic_mute, 0xE2),
            Triple(R.string.previous, R.drawable.ic_previous, 0xB6), Triple(R.string.next, R.drawable.ic_next, 0xB5),
            Triple(R.string.volume_down, R.drawable.ic_volume_down, 0xEA), Triple(R.string.volume_up, R.drawable.ic_volume_up, 0xE9),
        ).map { (text, icon, usage) -> Triple(getString(text), icon) { link.consumer(usage) } }
        media.grid(4, consumer)
        if (transport == "wifi") {
            media.grid(3, listOf(
                Triple(getString(R.string.recents), R.drawable.ic_recents) { client.nav(3) },
                Triple(getString(R.string.notifications), R.drawable.ic_bell) { client.nav(4) },
                Triple(getString(R.string.quick_settings), R.drawable.ic_sliders) { client.nav(5) },
            ))
        }
        val own = c.card()
        own.label(getString(R.string.custom_shortcuts), 17f)
        for (s in custom()) {
            own.button(s.name, R.drawable.ic_bolt) { link.key(s.mods, s.usage) }.setOnLongClickListener {
                AlertDialog.Builder(this).setMessage(getString(R.string.delete_shortcut, s.name))
                    .setPositiveButton(R.string.delete) { _, _ -> save(custom() - s); build() }
                    .setNegativeButton(android.R.string.cancel, null).show()
                true
            }
        }
        own.button(R.string.add_shortcut, R.drawable.ic_plus) { addShortcut() }
        return ScrollView(this).apply { addView(c, MATCH, WRAP) }
    }

    private fun addShortcut() {
        val box = column().apply { setPadding(dp(16), 0, dp(16), 0) }
        val name = EditText(this).apply { setHint(R.string.name) }
        box.addView(name)
        val mods = listOf("Ctrl", "Shift", "Alt", "Meta").map { n -> CheckBox(this).apply { text = n }.also { box.addView(it) } }
        val choices = KEYS + ('A'..'Z').map { "$it" to 0x04 + (it - 'A') } + (1..9).map { "$it" to 0x1D + it } + ("0" to 0x27)
        val key = Spinner(this)
        key.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, choices.map { it.first })
        box.addView(key)
        AlertDialog.Builder(this).setTitle(R.string.add_shortcut).setView(box)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val m = mods.foldIndexed(0) { i, acc, b -> if (b.isChecked) acc or (1 shl i) else acc }
                val (label, usage) = choices[key.selectedItemPosition]
                val title = name.text.toString().replace(Regex("[\t\n]"), " ").trim().ifEmpty { label }
                save(custom() + Shortcut(title, m, usage))
                build()
            }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun sendClipboard() {
        if (!Prefs.of(this).getBoolean("clipboard", false)) {
            Toast.makeText(this, R.string.clipboard_off, Toast.LENGTH_SHORT).show()
        } else {
            getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.let { client.sendClipboard(it.toString()) }
        }
    }

    // --- connection ---------------------------------------------------------------------------

    private fun checkConnection() {
        when (transport) {
            "bt" -> {
                say(if (Hid.state == HidState.CONNECTED) null else getString(R.string.tap_to_reconnect))
                status?.setOnClickListener { reconnect() }
            }
            "usb" -> say(if (UsbHid.state == UsbState.CONNECTED) null else getString(R.string.not_connected))
        }
    }

    private fun reconnect() {
        if (Hid.state == HidState.CONNECTED || !Hid.hasPermission(this)) return
        Hid.start(this)
        val last = Hid.lastAddress(this)
        Hid.bonded(this).firstOrNull { it.address == last }?.let(Hid::connect)
    }

    override fun onStart() {
        super.onStart()
        when (transport) {
            "wifi" -> client.addListener(this)
            "usb" -> UsbHid.onChange = ::checkConnection
            else -> Hid.onChange = ::checkConnection
        }
        checkConnection()
    }

    override fun onStop() {
        keys?.clear()
        link.releaseAll()
        when (transport) {
            "wifi" -> client.removeListener(this)
            "usb" -> UsbHid.onChange = null
            else -> Hid.onChange = null
        }
        super.onStop()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) immersive()
    }

    override fun onState(state: LinkState) {
        when (state) {
            is LinkState.Connected -> {
                // Supported keys change when the target enables its keyboard.
                val changed = capabilities != -1 && capabilities != state.capabilities
                capabilities = state.capabilities
                if (changed) build()
                else if (state.capabilities and Capability.POINTER == 0 && tab == "mouse") say(getString(R.string.no_accessibility))
                else say(null)
            }
            is LinkState.Reconnecting -> say(getString(R.string.reconnecting, state.attempt))
            else -> finish()
        }
    }

    override fun onRemoteError(code: Int) = say(getString(remoteErrorText(code)))

    override fun onClipboard(text: String) {
        if (Prefs.of(this).getBoolean("clipboard", false)) {
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Veltrix", text))
        }
    }

    companion object {
        const val TRANSPORT = "transport"
        const val TAB = "tab"
        fun intent(c: Context, transport: String, tab: String = "mouse") =
            Intent(c, ControlActivity::class.java).putExtra(TRANSPORT, transport).putExtra(TAB, tab)
    }
}

fun remoteErrorText(code: Int) = when (code) {
    1 -> R.string.remote_a11y_off
    2 -> R.string.remote_a11y_dead
    3 -> R.string.remote_rejected
    4 -> R.string.remote_cancelled
    6 -> R.string.remote_needs_ime
    else -> R.string.remote_locked
}

/** The three control tiles offered by every connection screen. */
fun android.widget.LinearLayout.controlTiles(transport: String) {
    val c = context
    tile(R.drawable.ic_mouse, R.string.mouse, R.string.mouse_sub) { c.startActivity(ControlActivity.intent(c, transport, "mouse")) }
    tile(R.drawable.ic_keyboard, R.string.keyboard, R.string.keyboard_sub) { c.startActivity(ControlActivity.intent(c, transport, "keyboard")) }
    tile(R.drawable.ic_combo, R.string.combo, R.string.combo_sub) { c.startActivity(ControlActivity.intent(c, transport, "combo")) }
    tile(R.drawable.ic_bolt, R.string.shortcuts, R.string.shortcuts_sub) { c.startActivity(ControlActivity.intent(c, transport, "shortcuts")) }
}
