package id.veltrix.app.ui

const val CTRL = 1
const val SHIFT = 2
const val ALT = 4
const val META = 8
/** Local layer key: never sent. */
const val FN = 16

/** HID keyboard usages by label (used by custom shortcuts). */
val KEYS: List<Pair<String, Int>> = listOf(
    "Esc" to 0x29, "Tab" to 0x2B, "Enter" to 0x28, "Backspace" to 0x2A, "Delete" to 0x4C, "Space" to 0x2C,
    "Home" to 0x4A, "Up" to 0x52, "End" to 0x4D, "Left" to 0x50, "Down" to 0x51, "Right" to 0x4F,
    "PgUp" to 0x4B, "PgDn" to 0x4E, "Insert" to 0x49, "PrtSc" to 0x46, "CapsLock" to 0x39, "Menu" to 0x65,
) + (1..12).map { "F$it" to 0x39 + it }

/** One key of the on-screen PC keyboard. A key is either a usage or a modifier. */
data class Key(val label: String, val usage: Int = 0, val modifier: Int = 0, val weight: Float = 1f)

object PcLayout {
    private fun k(label: String, usage: Int, weight: Float = 1f) = Key(label, usage, 0, weight)
    private fun mod(label: String, mask: Int, weight: Float = 1.25f) = Key(label, 0, mask, weight)
    private fun letters(s: String) = s.map { k("$it", 0x04 + (it - 'A')) }
    private fun f(range: IntRange) = range.map { k("F$it", 0x39 + it) }

    private val digits = listOf("! 1", "@ 2", "# 3", "$ 4", "% 5", "^ 6", "& 7", "* 8", "( 9", ") 0")
        .mapIndexed { i, s -> k(s.replace(' ', '\n'), 0x1E + i) }
    private val grave = k("~\n`", 0x35)
    private val minus = k("_\n-", 0x2D)
    private val equal = k("+\n=", 0x2E)
    private val open = k("{\n[", 0x2F)
    private val close = k("}\n]", 0x30)
    private val backslash = k("|\n\\", 0x31)
    private val semicolon = k(":\n;", 0x33)
    private val quote = k("\"\n'", 0x34)
    private val comma = k("<\n,", 0x36)
    private val dot = k(">\n.", 0x37)
    private val slash = k("?\n/", 0x38)
    private val esc = k("Esc", 0x29)
    private val tab = k("Tab", 0x2B, 1.5f)
    private val caps = k("Caps", 0x39, 1.75f)
    private val back = k("⌫", 0x2A, 1.75f)
    private val enter = k("Enter", 0x28, 2f)
    private val del = k("Del", 0x4C)
    private val ins = k("Ins", 0x49)
    private val home = k("Home", 0x4A)
    private val end = k("End", 0x4D)
    private val pageUp = k("PgUp", 0x4B)
    private val pageDown = k("PgDn", 0x4E)
    private val print = k("PrtSc", 0x46)
    private val menu = k("Menu", 0x65)
    private val up = k("↑", 0x52)
    private val down = k("↓", 0x51)
    private val left = k("←", 0x50)
    private val right = k("→", 0x4F)
    private val ctrl = mod("Ctrl", CTRL)
    private val shift = mod("Shift", SHIFT, 2.25f)
    private val alt = mod("Alt", ALT)
    private val meta = mod("Meta", META)
    private val fn = mod("Fn", FN)

    val landscape: List<List<Key>> = listOf(
        listOf(esc) + f(1..12) + listOf(print, ins, del),
        listOf(grave) + digits + listOf(minus, equal, back, home),
        listOf(tab) + letters("QWERTYUIOP") + listOf(open, close, backslash.copy(weight = 1.5f), end),
        listOf(caps) + letters("ASDFGHJKL") + listOf(semicolon, quote, enter.copy(weight = 2.25f), pageUp),
        listOf(shift) + letters("ZXCVBNM") + listOf(comma, dot, slash, shift.copy(weight = 1.75f), up, pageDown),
        listOf(ctrl, fn, meta, alt, Key("Space", 0x2C, 0, 5f), alt, menu, ctrl, left, down, right),
    )

    val portrait: List<List<Key>> = listOf(
        listOf(esc) + f(1..6),
        f(7..12) + del,
        listOf(grave) + digits,
        listOf(minus, equal, open, close, backslash, semicolon, quote, back),
        listOf(tab.copy(weight = 1.2f)) + letters("QWERTYUIOP"),
        listOf(caps.copy(weight = 1.2f)) + letters("ASDFGHJKL") + enter.copy(weight = 1.5f),
        listOf(shift.copy(weight = 1.5f)) + letters("ZXCVBNM") + listOf(comma, dot, slash),
        listOf(ctrl, fn, meta, alt, Key("Space", 0x2C, 0, 3f), menu),
        listOf(ins, home, pageUp, print, up),
        listOf(end, pageDown, left, down, right),
    )
}

/** What a key does while Fn is active: another key, or a consumer (media) usage. */
object FnLayer {
    /** F1..F8: mute, volume down/up, previous, play/pause, next, home, back. */
    private val MEDIA = intArrayOf(0xE2, 0xEA, 0xE9, 0xB6, 0xCD, 0xB5, 0x223, 0x224)
    fun consumer(usage: Int): Int? = MEDIA.getOrNull(usage - 0x3A)
    fun key(usage: Int): Int = when (usage) {
        0x50 -> 0x4A // Left -> Home
        0x4F -> 0x4D // Right -> End
        0x52 -> 0x4B // Up -> PgUp
        0x51 -> 0x4E // Down -> PgDn
        0x2A -> 0x4C // Backspace -> Delete
        else -> usage
    }
}

/**
 * Keyboard state. A modifier tapped on its own is latched for the next key and is not sent alone,
 * so tapping Alt or Meta has no side effect; a modifier held while typing works like a real one.
 */
class KeyState(
    private val consumer: (usage: Int) -> Unit = {},
    private val send: (modifiers: Int, usages: IntArray) -> Unit,
) {
    /** Physical key usage to the usage actually sent (they differ under Fn). */
    private val pressed = LinkedHashMap<Int, Int>()
    private var held = 0
    private var used = 0
    var latched = 0
        private set
    private var attached = false

    /** A mouse button or the wheel is about to be used: the host must see the modifiers now. */
    fun attach() {
        if ((held or latched) and FN.inv() == 0) return
        used = used or held
        attached = true
        report()
    }

    /** The click or drag ended: latched modifiers are used up, as after a key. */
    fun detach() {
        if (!attached) return
        attached = false
        latched = 0
        report()
    }

    private fun report() = send((held or latched) and FN.inv(), pressed.values.toList().take(6).toIntArray())

    fun down(key: Key) {
        if (key.modifier != 0) {
            held = held or key.modifier
            used = used and key.modifier.inv()
            return
        }
        used = used or held
        var usage = key.usage
        if ((held or latched) and FN != 0) {
            FnLayer.consumer(usage)?.let { latched = 0; return consumer(it) }
            usage = FnLayer.key(usage)
        }
        pressed[key.usage] = usage
        report()
    }

    fun up(key: Key) {
        if (key.modifier != 0) {
            held = held and key.modifier.inv()
            if (used and key.modifier == 0) {
                latched = latched xor key.modifier
                // A latched modifier switched off again after a scroll used it.
                if (attached && (held or latched) == 0) { attached = false; report() }
            } else if (key.modifier != FN) report()
        } else if (pressed.remove(key.usage) != null) {
            if (pressed.isEmpty()) latched = 0
            report()
        }
    }

    fun clear() {
        pressed.clear()
        held = 0; used = 0; latched = 0; attached = false
        send(0, IntArray(0))
    }
}
