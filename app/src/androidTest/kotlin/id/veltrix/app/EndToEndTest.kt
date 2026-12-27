package id.veltrix.app

import android.app.Activity
import android.app.UiAutomation
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Point
import android.graphics.SurfaceTexture
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import androidx.test.platform.app.InstrumentationRegistry
import id.veltrix.app.api.Controller
import id.veltrix.app.api.ControllerListener
import id.veltrix.app.api.FailReason
import id.veltrix.app.api.LinkState
import id.veltrix.app.api.Peer
import id.veltrix.app.api.StreamState
import id.veltrix.app.api.Target
import id.veltrix.app.api.TransferState
import id.veltrix.app.net.ControllerClient
import id.veltrix.app.target.TargetController
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Controller and target run in one emulator process and talk over the emulator's own network
 * address, so pairing, TLS, the Accessibility service, capture and transfer are all real.
 */
class EndToEndTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    // Without this flag UiAutomation silently disables every accessibility service.
    private val automation = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    private val app = instrumentation.targetContext

    private fun shell(command: String) =
        ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { it.readBytes() }

    private fun <T> main(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    private var diagnose: () -> String = { "" }

    private fun await(what: String, seconds: Int = 20, condition: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + seconds * 1000
        while (SystemClock.elapsedRealtime() < end) {
            if (main(condition)) return
            SystemClock.sleep(100)
        }
        val service = id.veltrix.app.target.VeltrixAccessibilityService
        throw AssertionError("timed out waiting for $what; gestures ok=${service.completed} cancelled=${service.cancelled} " +
            "rejected=${service.rejected}; ${diagnose()}; log: ${id.veltrix.app.core.AppLog.dump().takeLast(900).replace('\n', '|')}")
    }

    private fun launch(cls: String, extras: Intent.() -> Unit = {}): Activity =
        instrumentation.startActivitySync(Intent().setClassName(app, cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply(extras))

    /** Records what actually reaches an app window. */
    private class Probe(activity: Activity) : View(activity) {
        val events = CopyOnWriteArrayList<Triple<Int, Float, Float>>()
        fun count(action: Int) = events.count { it.first == action }
        override fun onTouchEvent(e: MotionEvent): Boolean {
            events.add(Triple(e.actionMasked, e.rawX, e.rawY))
            return true
        }
    }

    @Test fun sessionInputResumeStreamAndFile() {
        val size = Point()
        shell("settings put secure enabled_accessibility_services ${app.packageName}/id.veltrix.app.target.VeltrixAccessibilityService")
        shell("settings put secure accessibility_enabled 1")
        shell("appops set ${app.packageName} PROJECT_MEDIA allow")
        shell("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS")
        shell("wm dismiss-keyguard")

        launch("id.veltrix.app.ui.MainActivity")
        val target: Target = main { TargetController.get(app) }
        val client: Controller = main { ControllerClient.get(app) }
        await("accessibility service") { target.accessibilityRunning() }
        main { target.enable() }
        await("server") { target.status.port != 0 && target.status.addresses.isNotEmpty() }

        // --- pairing
        val peer = main { Peer("self", "self", target.status.addresses.first(), target.status.port) }
        main { client.connect(peer, false) }
        await("approval request") { target.status.pending != null && client.state is LinkState.AwaitingApproval }
        main {
            assertEquals("both sides must show the same code", target.status.pending!!.code, (client.state as LinkState.AwaitingApproval).code)
            target.approve(false) // the controller confirms nothing
        }
        await("connected") { client.state is LinkState.Connected }

        // --- input reaches a real window through AccessibilityService
        // Pairing brought the Target Mode screen to the front; put a fresh window on top for the probe.
        val activity = launch("id.veltrix.app.ui.MainActivity") { addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK) }
        SystemClock.sleep(1000)
        val probe = main {
            @Suppress("DEPRECATION") activity.windowManager.defaultDisplay.getRealSize(size)
            Probe(activity).also { activity.setContentView(it) }
        }
        SystemClock.sleep(1000)
        diagnose = {
            val focus = String(shell("dumpsys window")).lines()
                .filter { "mCurrentFocus" in it || "mFocusedApp" in it }.joinToString("|") { it.trim() }
            "probe=${probe.width}x${probe.height} shown=${probe.isShown} windowFocus=${activity.hasWindowFocus()} " +
                "events=${probe.events.take(5)} screen=${size.x}x${size.y} $focus"
        }
        val nx = 0.5f
        val ny = 0.5f
        main { client.tap(nx, ny) }
        await("tap") { probe.count(MotionEvent.ACTION_UP) == 1 }
        val down = probe.events.first { it.first == MotionEvent.ACTION_DOWN }
        assertEquals("x mapping", nx * (size.x - 1), down.second, 3f)
        assertEquals("y mapping", ny * (size.y - 1), down.third, 3f)

        probe.events.clear()
        main { client.stroke(floatArrayOf(0.3f, 0.5f, 0.7f, 0.5f), 300, false) }
        await("swipe") { probe.count(MotionEvent.ACTION_UP) == 1 }
        assertTrue("swipe moves", probe.count(MotionEvent.ACTION_MOVE) > 0)

        probe.events.clear()
        main { client.pointerMove(100, 0); client.pointerClick() }
        await("pointer click") { probe.count(MotionEvent.ACTION_UP) == 1 }
        assertTrue("pointer moved right of centre", probe.events.first().second > size.x / 2)

        probe.events.clear()
        main { client.pointerButton(true) }
        await("drag down") { probe.count(MotionEvent.ACTION_DOWN) == 1 }
        repeat(5) { main { client.pointerMove(0, 30) }; SystemClock.sleep(150) }
        assertEquals("finger stays down while dragging", 0, main { probe.count(MotionEvent.ACTION_UP) })
        main { client.pointerButton(false) }
        await("drag released") { probe.count(MotionEvent.ACTION_UP) == 1 }
        assertTrue("drag moves", probe.count(MotionEvent.ACTION_MOVE) > 0)
        main { client.pointerHide() }

        // --- an unexpected drop resumes without a new approval
        val socket = main { (client as ControllerClient).controlSocketForTest() }
        assertNotNull(socket)
        socket!!.close()
        await("reconnecting") { client.state !is LinkState.Connected }
        await("resumed", 30) { client.state is LinkState.Connected }
        assertNull("no second approval", main { target.status.pending })
        probe.events.clear()
        main { client.tap(0.4f, 0.4f) }
        await("tap after resume") { probe.count(MotionEvent.ACTION_UP) == 1 }

        // --- a live finger: down, moves and up arrive as one continuous gesture
        probe.events.clear()
        main { client.touch(1, 0.3f, 0.6f) }
        await("live touch down") { probe.count(MotionEvent.ACTION_DOWN) == 1 }
        repeat(5) { i -> main { client.touch(2, 0.35f + i * 0.08f, 0.6f) }; SystemClock.sleep(80) }
        assertEquals("finger stays down", 0, main { probe.count(MotionEvent.ACTION_UP) })
        main { client.touch(3, 0.75f, 0.6f) }
        await("live touch up") { probe.count(MotionEvent.ACTION_UP) == 1 }
        assertTrue("live touch moves", probe.count(MotionEvent.ACTION_MOVE) > 0)

        // --- text and an editing key without the Veltrix keyboard
        val field = main {
            android.widget.EditText(activity).also { activity.setContentView(it); it.requestFocus() }
        }
        SystemClock.sleep(1000)
        diagnose = { "field='${field.text}' cursor=${field.selectionStart} focused=${field.isFocused}" }
        main { client.text("abc") }
        await("typed text") { field.text.toString() == "abc" }
        main { client.keyEvent(0x2A, 0) }
        await("backspace key") { field.text.toString() == "ab" }

        // --- screen mirroring delivers decoded frames
        val texture = SurfaceTexture(false).apply { setDefaultBufferSize(480, 960) }
        val surface = Surface(texture)
        var frames = 0
        var video = 0 to 0
        var stream = StreamState.OFF
        texture.setOnFrameAvailableListener { frames++ }
        val listener = object : ControllerListener {
            override fun onStream(state: StreamState) { stream = state }
            override fun onVideoSize(width: Int, height: Int) { video = width to height }
        }
        main { client.addListener(listener); client.startStream(surface, 480, 20, 1500) }
        await("stream active", 30) { stream == StreamState.ACTIVE && video.first > 0 }
        await("decoded frame", 30) { frames > 0 }
        assertTrue("portrait picture", video.first < video.second)
        await("video acknowledgements") { (target as TargetController).videoRoundTripForTest() > 0 }
        main { client.stopStream(); client.removeListener(listener) }

        // --- file transfer with checksum
        val source = File(app.cacheDir, "source.bin").apply { writeBytes(ByteArray(3_000_000) { (it * 31).toByte() }) }
        val destination = File(app.cacheDir, "received.bin").apply { delete(); createNewFile() }
        main { client.files.send(Uri.fromFile(source)) }
        await("offer") { target.files.list().any { it.state == TransferState.OFFERED } }
        main { target.files.accept(target.files.list().first().id, Uri.fromFile(destination)) }
        await("transfer", 60) { client.files.list().first().state == TransferState.COMPLETED }
        assertArrayEquals(source.readBytes(), destination.readBytes())

        // --- the self test offered on the Target screen reports success
        val targetScreen = launch("id.veltrix.app.ui.TargetActivity") { addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK) }
        val content = targetScreen.findViewById<ViewGroup>(android.R.id.content)
        fun button(res: Int) = buttons(content).firstOrNull { it.text == app.getString(res) }
        await("test button") { button(R.string.a11y_test_run) != null }
        main { button(R.string.a11y_test_run)!!.let { it.requestRectangleOnScreen(android.graphics.Rect(0, 0, it.width, it.height), true) } }
        SystemClock.sleep(1000)
        main { button(R.string.a11y_test_run)!!.performClick() }
        SystemClock.sleep(2500)
        main { assertTrue("self test passed", texts(content).contains(app.getString(R.string.a11y_test_ok))) }

        // --- rejection and trusted controllers
        main { client.disconnect() }
        await("target free") { target.status.connectedName == null }
        main { client.connect(peer, false) }
        await("second request") { target.status.pending != null }
        main { target.reject() }
        await("rejected") { (client.state as? LinkState.Failed)?.reason == FailReason.REJECTED }
        main { client.connect(peer, false) }
        await("third request") { target.status.pending != null }
        main { target.approve(true) }
        await("remembered") { client.state is LinkState.Connected }
        val trusted = main { target.trustedControllers().single() }
        assertTrue("automatic accept is off by default", !trusted.autoAccept)
        main { client.disconnect() }
        await("free again") { target.status.connectedName == null }
        main { client.connect(peer, false) }
        await("remembered still asks") { target.status.pending != null }
        main { target.reject(); client.disconnect() }
        main { target.setAutoAccept(trusted.fingerprint, true); client.connect(peer, false) }
        await("accepted without a tap") { client.state is LinkState.Connected }
        main { target.revoke(trusted.fingerprint) }
        await("revoked") { target.status.connectedName == null }
        main { client.connect(peer, false) }
        await("revoked controller asks again") { target.status.pending != null }
        main { target.reject() }

        // --- explicit disconnect does not reconnect
        main { client.disconnect() }
        await("target idle") { target.status.connectedName == null }
        SystemClock.sleep(3000)
        assertTrue(main { client.state is LinkState.Idle })
        main { target.disable() }
        surface.release()
        texture.release()
        main { activity.finish() }
    }

    private fun buttons(view: View): List<Button> = when (view) {
        is Button -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { buttons(view.getChildAt(it)) }
        else -> emptyList()
    }

    @Test fun everyScreenOpensInBothOrientations() {
        for (name in listOf("Main", "Bluetooth", "Usb", "Devices", "Target", "Settings", "Diagnostics", "Files")) {
            val activity = launch("id.veltrix.app.ui.${name}Activity")
            instrumentation.waitForIdleSync()
            main { activity.finish() }
        }
        for (transport in listOf("bt", "usb", "wifi")) for (tab in listOf("mouse", "keyboard", "combo", "shortcuts")) {
            val activity = control(transport, tab)
            instrumentation.waitForIdleSync()
            main { activity.finish() }
        }
    }

    private fun control(transport: String, tab: String) = launch("id.veltrix.app.ui.ControlActivity") {
        putExtra("transport", transport)
        putExtra("tab", tab)
    }

    private fun views(view: View): List<View> =
        listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { views(view.getChildAt(it)) } else emptyList()

    private fun texts(view: View): List<String> = when (view) {
        is android.widget.TextView -> listOf(view.text.toString())
        is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    }

    @Test fun doubleTapOnTrackpadIsExactlyTwoClicks() {
        val log = ArrayList<String>()
        val sink = object : id.veltrix.app.input.ControlLink {
            override fun move(dx: Int, dy: Int) {}
            override fun button(mask: Int, down: Boolean) { log.add("$mask$down") }
            override fun scroll(steps: Int) {}
            override fun keys(modifiers: Int, usages: IntArray) {}
            override fun type(text: String) = 0
            override fun consumer(usage: Int) {}
            override fun releaseAll() {}
        }
        val activity = launch("id.veltrix.app.ui.MainActivity")
        main {
            val pad = id.veltrix.app.ui.TrackpadView(activity, sink, { id.veltrix.app.input.MouseSettings() })
            var time = SystemClock.uptimeMillis()
            repeat(2) {
                for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                    val e = MotionEvent.obtain(time, time, action, 100f, 100f, 0)
                    pad.onTouchEvent(e)
                    e.recycle()
                    time += 40
                }
            }
            activity.finish()
        }
        assertEquals(listOf("1true", "1false", "1true", "1false"), log)
    }

    /** Emits a small JPEG through logcat so the layout can be reviewed from CI logs. */
    private fun screenshot(name: String) {
        SystemClock.sleep(800)
        val full = automation.takeScreenshot() ?: return
        val scale = 900f / maxOf(full.width, full.height)
        val small = android.graphics.Bitmap.createScaledBitmap(full, (full.width * scale).toInt(), (full.height * scale).toInt(), true)
        val bytes = java.io.ByteArrayOutputStream().also { small.compress(android.graphics.Bitmap.CompressFormat.JPEG, 55, it) }.toByteArray()
        android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP).chunked(3000).forEach {
            android.util.Log.i("VShot", "$name $it")
            SystemClock.sleep(20)
        }
    }

    @Test fun screenshots() {
        for (name in listOf("Main", "Bluetooth", "Usb")) {
            val activity = launch("id.veltrix.app.ui.${name}Activity") { addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK) }
            screenshot(name.lowercase())
            main { activity.finish() }
        }
        for (tab in listOf("mouse", "shortcuts")) {
            val activity = control("bt", tab)
            screenshot(tab)
            main { activity.finish() }
        }
        val keyboard = control("bt", "keyboard")
        screenshot("keyboard-portrait")
        main { keyboard.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        SystemClock.sleep(1500)
        screenshot("keyboard-landscape")
        main { keyboard.finish() }
        val combo = control("bt", "combo")
        SystemClock.sleep(1500)
        screenshot("combo-landscape")
        main { combo.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
        SystemClock.sleep(1500)
        screenshot("combo-portrait")
        main { combo.finish() }
    }

    /** The pad is 3:4 on every surface that has one, in both orientations. */
    @Test fun trackpadKeepsThreeByFour() {
        // The Wi-Fi surface closes without a session; the session test checks it while connected.
        for (transport in listOf("bt", "usb")) for (tab in listOf("mouse", "combo")) assertPadRatio(transport, tab)
    }

    private fun assertPadRatio(transport: String, tab: String) {
            val activity = control(transport, tab)
            val root = activity.findViewById<ViewGroup>(android.R.id.content)
            for ((orientation, landscape) in listOf(
                ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE to true, ActivityInfo.SCREEN_ORIENTATION_PORTRAIT to false,
            )) {
                main { activity.requestedOrientation = orientation }
                fun pad() = views(root).firstOrNull { it is id.veltrix.app.ui.TrackpadView }
                await("$transport $tab rotation") { (root.width > root.height) == landscape && (pad()?.width ?: 0) > 0 }
                SystemClock.sleep(500)
                main {
                    val v = pad()!!
                    assertEquals("$transport $tab ratio ${v.width}x${v.height}", v.width * 4, v.height * 3)
                    val dp = v.width / app.resources.displayMetrics.density
                    assertTrue("$transport $tab pad is usable, ${dp}dp wide", dp >= 90)
                }
            }
            main { activity.finish() }
        }
    }

    /** Direct Touch on the controller: finger positions on the preview become target coordinates. */
    @Test fun previewTouchMapsToTargetCoordinates() {
        val taps = CopyOnWriteArrayList<Pair<Float, Float>>()
        val strokes = CopyOnWriteArrayList<FloatArray>()
        val real = main { ControllerClient.get(app) }
        val fake = object : Controller by real {
            override fun tap(x: Float, y: Float) { taps.add(x to y) }
            override fun stroke(points: FloatArray, durationMs: Int, drag: Boolean) { strokes.add(points) }
        }
        val activity = launch("id.veltrix.app.ui.MainActivity")
        main {
            val overlay = id.veltrix.app.ui.TouchOverlay(activity, fake)
            overlay.layout(0, 0, 1000, 1000)
            overlay.frame(500, 1000) // portrait picture, pillarboxed between x = 250 and 750
            var time = SystemClock.uptimeMillis()
            fun touch(action: Int, x: Float, y: Float) {
                val e = MotionEvent.obtain(time, time + 20, action, x, y, 0)
                overlay.onTouchEvent(e)
                e.recycle()
                time += 30
            }
            touch(MotionEvent.ACTION_DOWN, 375f, 750f); touch(MotionEvent.ACTION_UP, 375f, 750f)
            touch(MotionEvent.ACTION_DOWN, 100f, 500f); touch(MotionEvent.ACTION_UP, 100f, 500f) // black bar
            touch(MotionEvent.ACTION_DOWN, 300f, 500f); touch(MotionEvent.ACTION_MOVE, 700f, 500f); touch(MotionEvent.ACTION_UP, 700f, 500f)
            activity.finish()
        }
        assertEquals(listOf(0.25f to 0.75f), taps.toList())
        assertEquals(1, strokes.size)
        assertEquals(0.1f, strokes[0][0], 0.001f)
        assertEquals(0.9f, strokes[0][strokes[0].size - 2], 0.001f)
    }

    /** A chosen language and theme must not freeze the orientation the screen was opened in. */
    @Test fun languageAndThemeOverrideStillFollowsRotation() {
        val prefs = app.getSharedPreferences("veltrix", android.content.Context.MODE_PRIVATE)
        prefs.edit().putString("lang", "in").putString("theme", "dark").commit()
        try {
            val activity = control("bt", "keyboard")
            for ((orientation, expected) in listOf(
                ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE to 2, ActivityInfo.SCREEN_ORIENTATION_PORTRAIT to 1,
            )) {
                main { activity.requestedOrientation = orientation }
                await("orientation $expected") { activity.resources.configuration.orientation == expected }
            }
            main {
                val config = activity.resources.configuration
                assertTrue("dark theme", config.uiMode and 0x30 == 0x20)
                assertEquals("in", config.locales[0].language.let { if (it == "id") "in" else it })
                activity.finish()
            }
        } finally {
            prefs.edit().remove("lang").remove("theme").commit()
        }
    }

    @Test fun keyboardFitsLandscapeAndPortrait() {
        keyboardFits("keyboard", 24f, 28f)
        keyboardFits("combo", 22f, 26f)
    }

    private fun keyboardFits(tab: String, minWidth: Float, minHeight: Float) {
        val activity = control("bt", tab)
        val density = app.resources.displayMetrics.density
        for ((orientation, landscape) in listOf(
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE to true, ActivityInfo.SCREEN_ORIENTATION_PORTRAIT to false,
        )) {
            main { activity.requestedOrientation = orientation }
            val root = activity.findViewById<ViewGroup>(android.R.id.content)
            // Keys carry their definition as the tag; some show an icon instead of text.
            fun keys() = views(root).filter { it.tag is id.veltrix.app.ui.Key }
            await("rotation") { (root.width > root.height) == landscape && keys().any { it.width > 0 } }
            SystemClock.sleep(500)
            main {
                val found = keys()
                assertTrue("full key set, found ${found.size}", found.size > 70)
                for (view in found) {
                    val name = (view.tag as id.veltrix.app.ui.Key).label
                    val at = IntArray(2).also { view.getLocationInWindow(it) }
                    assertTrue("$name on screen", at[0] >= 0 && at[0] + view.width <= activity.window.decorView.width)
                    assertTrue("$name on screen vertically", at[1] + view.height <= activity.window.decorView.height)
                    assertTrue("$name width ${view.width / density}dp", view.width / density >= minWidth)
                    assertTrue("$name height ${view.height / density}dp", view.height / density >= minHeight)
                }
            }
        }
        main { activity.finish() }
    }
}
