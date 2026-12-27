package id.veltrix.app.target

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.media.projection.MediaProjectionManager
import android.net.wifi.WifiManager
import android.os.PowerManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Display
import android.view.KeyEvent
import android.view.inputmethod.InputMethodManager
import id.veltrix.app.R
import id.veltrix.app.api.Capability
import id.veltrix.app.api.PairRequest
import id.veltrix.app.api.SavedDevice
import id.veltrix.app.api.Target
import id.veltrix.app.api.TargetStatus
import id.veltrix.app.core.AppLog
import id.veltrix.app.core.NativeCore
import id.veltrix.app.net.Discovery
import id.veltrix.app.net.FileEngine
import id.veltrix.app.net.Identity
import id.veltrix.app.net.Link
import id.veltrix.app.net.Msg
import id.veltrix.app.net.QrLink
import id.veltrix.app.net.RateLimiter
import id.veltrix.app.net.Store
import id.veltrix.app.net.bytes
import id.veltrix.app.net.hex
import id.veltrix.app.net.payload
import id.veltrix.app.net.str
import java.io.IOException
import java.net.Inet4Address
import java.net.NetworkInterface
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket

/** Target side server and session. State is confined to the main thread. */
class TargetController private constructor(private val context: Context) : Target {
    /** Lets the same controller come back after a dropped link without a new approval tap. */
    private class Resumable(val fingerprint: String, val token: String, val expiry: Long)

    private class Session(val control: Link, val fingerprint: String, val source: String) {
        var resumed = false
        var name = ""
        var commit = ByteArray(0)
        val serverNonce = ByteArray(32).also { SecureRandom().nextBytes(it) }
        var code = ""
        var token = ""
        var approved = false
        var id = ByteArray(0)
        var video: Link? = null
        var file: Link? = null
        var stream: StreamConfig? = null
    }

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newCachedThreadPool()
    private val listeners = ArrayList<(TargetStatus) -> Unit>()
    private val store = Store(context, "target")
    private val limiter = RateLimiter()
    private val handshakes = Semaphore(4)
    private val discovery by lazy { Discovery(context) }
    private var service: TargetService? = null
    private var server: SSLServerSocket? = null
    private var session: Session? = null
    private var capture: ScreenCapture? = null
    internal fun videoRoundTripForTest() = capture?.window?.lastRoundTripMs ?: 0L
    private var consentPending = false
    private var resumable: Resumable? = null
    private val dropGrace = Runnable { endGrace() }
    private var lastError = 0L
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var qrToken = ""
    private var qrExpiry = 0L
    private val refreshQr = Runnable { newToken(); publish() }

    override val files = FileEngine(context, 2).apply {
        onOffer = { name ->
            val open = Intent(context, id.veltrix.app.ui.FilesActivity::class.java)
                .putExtra("target", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            service?.alert(context.getString(R.string.notify_file, name), open)
        }
    }
    override var status = TargetStatus(false, emptyList(), 0, null, null, null, false)
        private set

    override var clipboardSync: Boolean
        get() = store.let { context.getSharedPreferences("veltrix", Context.MODE_PRIVATE).getBoolean("clipboard", false) }
        set(value) {
            context.getSharedPreferences("veltrix", Context.MODE_PRIVATE).edit().putBoolean("clipboard", value).apply()
            sendCapabilities()
        }

    override fun addListener(l: (TargetStatus) -> Unit) { listeners.add(l); publish() }
    override fun removeListener(l: (TargetStatus) -> Unit) { listeners.remove(l) }

    private fun addresses(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>()
            .mapNotNull { it.hostAddress }.filter(QrLink::isLocal)
    }.getOrDefault(emptyList())

    private fun publish() {
        val port = server?.localPort ?: 0
        val ips = if (port != 0) addresses() else emptyList()
        val qr = ips.firstOrNull()?.takeIf { qrToken.isNotEmpty() }
            ?.let { QrLink(it, port, Identity.ownFingerprint.hex(), qrToken, Build.MODEL).build() }
        val s = session
        val pending = s?.takeIf { !it.approved && it.code.isNotEmpty() }
            ?.let { PairRequest(it.name, it.fingerprint, it.code, store.devices().any { d -> d.fingerprint == it.fingerprint }) }
        status = TargetStatus(port != 0, ips, port, qr, pending, s?.takeIf { it.approved }?.name, s?.stream != null && capture != null)
        service?.refresh(capture != null)
        listeners.toList().forEach { it(status) }
    }

    private fun newToken() {
        main.removeCallbacks(refreshQr)
        if (server == null) { qrToken = ""; return }
        qrToken = ByteArray(16).also { SecureRandom().nextBytes(it) }.hex()
        qrExpiry = SystemClock.elapsedRealtime() + 120_000
        main.postDelayed(refreshQr, 120_000)
    }

    override fun enable() {
        context.startForegroundService(TargetService.intent(context, TargetService.START))
    }

    fun serviceStarted(s: TargetService) {
        service = s
        if (server != null) return publish()
        try {
            val factory = Identity.context().serverSocketFactory
            // A stable port lets saved devices reconnect; fall back to any free port if it is taken.
            val socket = (runCatching { factory.createServerSocket(PORT) }.getOrNull() ?: factory.createServerSocket(0)) as SSLServerSocket
            socket.enabledProtocols = arrayOf("TLSv1.3")
            socket.needClientAuth = true
            server = socket
            io.execute { acceptLoop(socket) }
            discovery.register("Veltrix ${Build.MODEL}".take(60), socket.localPort)
            newToken()
            publish()
        } catch (e: Exception) {
            AppLog.add("cannot start server: ${e.javaClass.simpleName}")
            disable()
        }
    }

    private fun acceptLoop(socket: SSLServerSocket) {
        while (!socket.isClosed) {
            try {
                val client = socket.accept() as SSLSocket
                if (!handshakes.tryAcquire()) { client.close(); continue }
                io.execute {
                    try {
                        client.soTimeout = 10000
                        client.tcpNoDelay = true
                        client.sendBufferSize = 262144
                        client.startHandshake()
                        val fingerprint = Identity.peerFingerprint(client).hex()
                        main.post { if (server === socket) greet(client, fingerprint) else runCatching { client.close() } }
                    } catch (e: IOException) {
                        runCatching { client.close() }
                    } finally {
                        handshakes.release()
                    }
                }
            } catch (e: IOException) {
                if (!socket.isClosed) AppLog.add("accept failed: ${e.javaClass.simpleName}")
            }
        }
    }

    /** The first frame decides whether this is a new pairing or an extra channel of the session. */
    private fun greet(socket: SSLSocket, fingerprint: String) {
        val source = socket.inetAddress?.hostAddress.orEmpty()
        lateinit var link: Link
        var first = true
        link = Link(socket, Msg.MAX_CONTROL, 16, { type, data ->
            main.post {
                if (first) {
                    first = false
                    when (type) {
                        Msg.HELLO -> hello(link, fingerprint, source, data)
                        Msg.AUX_HELLO -> aux(link, fingerprint, data)
                        else -> link.close()
                    }
                }
            }
        }, {})
        link.start()
        // Drop connections that never introduce themselves.
        main.postDelayed({ if (first) link.close() }, 10_000)
    }

    private fun refuse(link: Link, reason: Int) {
        link.send(Msg.PAIR_REJECT, byteArrayOf(reason.toByte()))
        link.close()
    }

    private fun hello(link: Link, fingerprint: String, source: String, data: ByteBuffer) {
        val now = SystemClock.elapsedRealtime()
        if (!limiter.allowed(source, now)) return refuse(link, 6)
        val major = data.get().toInt()
        data.get()
        val name = data.str()
        val commit = data.bytes(32)
        val token = data.str()
        if (major != 1) return refuse(link, 4)
        // The controller noticed a dead link before we did.
        session?.let { old ->
            if (old.approved && old.fingerprint == fingerprint && same(token, old.id.hex())) end(old, "lost")
        }
        if (session != null) return refuse(link, 3)
        val previous = resumable
        val resumed = previous != null && previous.fingerprint == fingerprint && now < previous.expiry && same(token, previous.token)
        if (resumed) resumable = null // single use
        else endGrace() // a different or new controller never inherits the previous session
        if (!resumed && token.isNotEmpty()) {
            val valid = now < qrExpiry && MessageDigest.isEqual(token.toByteArray(), qrToken.toByteArray())
            if (!valid) { limiter.fail(source, now); return refuse(link, 5) }
            newToken() // single use
        }
        val s = Session(link, fingerprint, source)
        s.resumed = resumed
        s.name = name.ifBlank { "?" }
        s.commit = commit
        session = s
        link.onMessage = { type, body -> main.post { if (session === s) onControl(s, type, body) } }
        link.onClosed = { main.post { if (session === s) end(s, "lost") } }
        link.send(Msg.HELLO_ACK, payload {
            writeByte(1); writeByte(0); str(Build.MODEL, 64); write(s.serverNonce)
            writeByte(if (store.devices().any { it.fingerprint == fingerprint }) 1 else 0)
        })
        main.postDelayed({
            if (session === s && !s.approved) {
                limiter.fail(source, SystemClock.elapsedRealtime())
                s.control.send(Msg.PAIR_REJECT, byteArrayOf(2))
                end(s, "timeout")
            }
        }, 60_000)
    }

    private fun aux(link: Link, fingerprint: String, data: ByteBuffer) {
        val channel = data.get().toInt()
        val id = data.bytes(16)
        val s = session
        if (s == null || !s.approved || s.fingerprint != fingerprint || !MessageDigest.isEqual(id, s.id)) return link.close()
        if (channel == 1) {
            s.video?.close()
            s.video = link
            // Video only flows target -> controller.
            link.onMessage = { _, _ -> }
            link.onClosed = { main.post { if (session === s && s.video === link) { s.video = null; capture?.pause(); publish() } } }
            startCapture(s)
        } else {
            s.file?.close()
            s.file = link
            link.onMessage = { type, body -> if (type in Msg.FILE_OFFER..Msg.FILE_CANCEL) files.handle(type, body) }
            link.onClosed = { main.post { if (files.link === link) files.interrupt() } }
            files.link = link
        }
    }

    private fun onControl(s: Session, type: Int, data: ByteBuffer) {
        if (type == Msg.SESSION_STOP) return end(s, "disconnected")
        if (!s.approved) {
            // Nothing but the nonce reveal is accepted before the user approves.
            if (type != Msg.PAIR_REVEAL || s.code.isNotEmpty()) return
            val nonce = data.bytes(32)
            if (!MessageDigest.isEqual(MessageDigest.getInstance("SHA-256").digest(nonce), s.commit)) {
                limiter.fail(s.source, SystemClock.elapsedRealtime())
                s.control.send(Msg.PAIR_REJECT, byteArrayOf(5))
                return end(s, "auth")
            }
            s.code = NativeCore.pairingCode(Identity.ownFingerprint, s.fingerprint.chunked(2).map { it.toInt(16).toByte() }.toByteArray(), s.serverNonce, nonce)
            if (s.resumed) {
                AppLog.add("session resumed")
                main.removeCallbacks(dropGrace)
                return approve(false)
            }
            if (store.devices().any { it.fingerprint == s.fingerprint && it.autoAccept }) {
                // The TLS handshake proved the controller holds the key the user trusted.
                AppLog.add("trusted controller accepted")
                return approve(false)
            }
            publish()
            val open = Intent(context, id.veltrix.app.ui.TargetActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            service?.alert(context.getString(R.string.notify_pairing, s.name, s.code), open)
            runCatching { context.startActivity(open) }
            return
        }
        val access = VeltrixAccessibilityService.instance
        if (type == Msg.VIDEO_ACK) { capture?.window?.acked(data.long, SystemClock.elapsedRealtime()); return }
        if (type in Msg.POINTER_GESTURE..Msg.NAV_ACTION || type == Msg.POINTER || type == Msg.TOUCH_STREAM) {
            when {
                access == null -> return remoteError(if (accessibilityEnabled()) 2 else 1)
                !context.getSystemService(PowerManager::class.java).isInteractive -> return remoteError(5)
            }
        }
        if ((type == Msg.TEXT_COMMIT || type == Msg.KEY_ACTION || type == Msg.KEY_EVENT) && access == null && VeltrixImeService.instance == null) {
            return remoteError(if (accessibilityEnabled()) 2 else 1)
        }
        when (type) {
            Msg.POINTER -> access?.pointer(data.get().toInt(), data.float, data.float)
            Msg.POINTER_GESTURE -> access?.gesture(data.get().toInt(), data.float, data.float)
            Msg.STROKE -> {
                val drag = data.get().toInt() == 2
                val ms = data.short.toInt() and 0xFFFF
                val points = List(data.short.toInt()) { data.float to data.float }
                access?.move(points, ms, drag)
            }
            Msg.SCROLL -> access?.scroll(data.float, data.float, data.float, data.float)
            Msg.NAV_ACTION -> access?.nav(data.get().toInt())
            Msg.KEY_ACTION -> {
                val action = data.get().toInt()
                if (VeltrixImeService.instance?.key(action) != true) access?.key(action)
            }
            Msg.TEXT_COMMIT -> {
                val text = data.str()
                if (VeltrixImeService.instance?.type(text) != true) access?.type(text)
            }
            Msg.KEY_EVENT -> {
                val usage = data.short.toInt()
                val modifiers = data.get().toInt()
                if (VeltrixImeService.instance?.keyEvent(usage, modifiers) != true && access?.keyEvent(usage, modifiers) != true) {
                    remoteError(6)
                }
            }
            Msg.TOUCH_STREAM -> access?.touch(data.get().toInt(), data.float, data.float)
            Msg.MEDIA_ACTION -> media(data.get().toInt())
            Msg.STREAM_CONFIG -> {
                val start = data.get().toInt() == 1
                val config = StreamConfig(data.short.toInt(), data.get().toInt(), data.int)
                if (start) { s.stream = config; startCapture(s) } else { s.stream = null; capture?.pause(); publish() }
            }
            Msg.CLIPBOARD -> if (clipboardSync) {
                val text = String(data.bytes(data.int))
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Veltrix", text))
            }
        }
    }

    private fun media(action: Int) {
        val audio = context.getSystemService(AudioManager::class.java)
        val volume = when (action) { 4 -> AudioManager.ADJUST_RAISE; 5 -> AudioManager.ADJUST_LOWER; 6 -> AudioManager.ADJUST_TOGGLE_MUTE; else -> null }
        if (volume != null) return audio.adjustVolume(volume, AudioManager.FLAG_SHOW_UI)
        val code = when (action) { 1 -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE; 2 -> KeyEvent.KEYCODE_MEDIA_NEXT; else -> KeyEvent.KEYCODE_MEDIA_PREVIOUS }
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    private fun streamStatus(s: Session, state: Int) = s.control.send(Msg.STREAM_STATUS, byteArrayOf(state.toByte()))

    /** Needs both the request and the video channel, which arrive in either order. */
    private fun startCapture(s: Session) {
        val config = s.stream ?: return
        val video = s.video ?: return
        val running = capture
        if (running != null) {
            streamStatus(s, if (running.start(video, config)) 2 else 4)
        } else if (!consentPending) {
            consentPending = true
            streamStatus(s, 1)
            val consent = Intent(context, ProjectionConsentActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            // Background activity starts may be blocked, so a notification is posted as well.
            service?.alert(context.getString(R.string.notify_consent, s.name), consent)
            runCatching { context.startActivity(consent) }
        }
        publish()
    }

    fun projectionResult(code: Int, data: Intent?) {
        consentPending = false
        service?.clearAlert()
        val s = session?.takeIf { it.approved } ?: return service?.foreground(false) ?: Unit
        val projection = data?.let { runCatching { context.getSystemService(MediaProjectionManager::class.java).getMediaProjection(code, it) }.getOrNull() }
        if (projection == null) {
            s.stream = null
            streamStatus(s, 3)
            service?.foreground(false)
            return publish()
        }
        capture = ScreenCapture(context, projection) { main.post { stopCapture(true) } }
        sendDisplayInfo(s)
        startCapture(s)
    }

    private fun stopCapture(notify: Boolean) {
        val running = capture ?: return
        capture = null
        running.release()
        session?.let { it.stream = null; if (notify) streamStatus(it, 4) }
        service?.foreground(false)
        publish()
    }

    @Suppress("DEPRECATION")
    private fun sendDisplayInfo(s: Session) {
        val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        val size = android.graphics.Point().also { display.getRealSize(it) }
        s.control.send(Msg.DISPLAY_INFO, payload { writeShort(size.x); writeShort(size.y); writeByte(display.rotation) })
    }

    private fun capabilities(): Int {
        var c = Capability.SCREEN or Capability.FILE or Capability.MEDIA or Capability.VIDEO_ACK
        if (accessibilityRunning()) c = c or Capability.TOUCH or Capability.TEXT or Capability.POINTER or
            Capability.TOUCH_STREAM or Capability.KEY_EVENTS
        if (VeltrixImeService.instance != null) c = c or Capability.TEXT or Capability.KEY_EVENTS or Capability.FULL_KEYS
        if (clipboardSync) c = c or Capability.CLIPBOARD
        return c
    }

    private fun sendCapabilities() {
        session?.takeIf { it.approved }?.control?.send(Msg.CAPABILITIES, payload { writeInt(capabilities()) })
    }

    override fun approve(remember: Boolean) {
        val s = session ?: return
        if (s.approved || s.code.isEmpty()) return
        s.approved = true
        s.id = ByteArray(16).also { SecureRandom().nextBytes(it) }
        s.control.send(Msg.PAIR_ACCEPT, payload { write(s.id); writeInt(capabilities()) })
        if (remember) {
            val auto = store.devices().any { it.fingerprint == s.fingerprint && it.autoAccept }
            store.save(SavedDevice(s.fingerprint, s.name, s.source, 0, System.currentTimeMillis(), auto))
        }
        store.log(s.name, "connected")
        service?.clearAlert()
        holdLocks(true)
        publish()
    }

    override fun reject() {
        val s = session?.takeIf { !it.approved } ?: return
        limiter.fail(s.source, SystemClock.elapsedRealtime())
        s.control.send(Msg.PAIR_REJECT, byteArrayOf(1))
        end(s, "rejected")
    }

    override fun stopSession() {
        val s = session ?: return endGrace()
        s.control.send(Msg.SESSION_STOP)
        end(s, "stopped")
    }

    private fun end(s: Session, event: String) {
        if (session !== s) return
        session = null
        store.log(s.name, event)
        consentPending = false
        VeltrixAccessibilityService.instance?.release()
        if (event == "lost" && s.approved) {
            // Screen sharing consent survives a short drop, but nothing is captured meanwhile.
            resumable = Resumable(s.fingerprint, s.id.hex(), SystemClock.elapsedRealtime() + GRACE_MS)
            capture?.pause()
            main.removeCallbacks(dropGrace)
            main.postDelayed(dropGrace, GRACE_MS)
        } else {
            endGrace()
        }
        files.interrupt()
        s.video?.close()
        s.file?.close()
        s.control.close()
        holdLocks(false)
        service?.clearAlert()
        publish()
    }

    private fun endGrace() {
        main.removeCallbacks(dropGrace)
        resumable = null
        if (session == null) stopCapture(false)
    }

    /** CPU and Wi-Fi stay awake only while an approved controller is connected. */
    private fun holdLocks(hold: Boolean) {
        if (hold) {
            if (wakeLock == null) {
                wakeLock = context.getSystemService(PowerManager::class.java)
                    .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "veltrix:target").apply { setReferenceCounted(false) }
                wifiLock = context.getSystemService(WifiManager::class.java)
                    .createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "veltrix:target").apply { setReferenceCounted(false) }
            }
            wakeLock?.acquire(4 * 60 * 60 * 1000L)
            wifiLock?.acquire()
        } else {
            wakeLock?.takeIf { it.isHeld }?.release()
            wifiLock?.takeIf { it.isHeld }?.release()
        }
    }

    private fun same(a: String, b: String) = a.isNotEmpty() && MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

    /** Tells the controller why its action did nothing (at most once per 2 s). */
    fun remoteError(code: Int) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastError < 2000) return
        lastError = now
        AppLog.add("action not performed, reason $code")
        session?.takeIf { it.approved }?.control?.send(Msg.ERROR, payload { writeShort(code); str("", 8) })
    }

    override fun disable() {
        shutdown()
        service?.stopSelf()
        service = null
        context.stopService(Intent(context, TargetService::class.java))
        publish()
    }

    private fun shutdown() {
        stopSession()
        endGrace()
        discovery.unregister()
        runCatching { server?.close() }
        server = null
        newToken()
    }

    fun serviceDestroyed() {
        service = null
        shutdown()
        publish()
    }

    override fun trustedControllers() = store.devices()

    override fun setAutoAccept(fingerprint: String, on: Boolean) {
        store.devices().firstOrNull { it.fingerprint == fingerprint }?.let { store.save(it.copy(autoAccept = on)) }
        publish()
    }

    override fun revoke(fingerprint: String) {
        store.forget(fingerprint)
        if (session?.fingerprint == fingerprint) stopSession()
        if (resumable?.fingerprint == fingerprint) endGrace()
        publish()
    }

    override fun accessibilityRunning() = VeltrixAccessibilityService.instance != null

    override fun accessibilityEnabled(): Boolean {
        if (VeltrixAccessibilityService.instance != null) return true
        val component = ComponentName(context, VeltrixAccessibilityService::class.java)
        return Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().split(':').any { ComponentName.unflattenFromString(it) == component }
    }

    override fun imeEnabled(): Boolean = context.getSystemService(InputMethodManager::class.java)
        .enabledInputMethodList.any { it.packageName == context.packageName }

    override fun sendClipboard(text: String) {
        val bytes = text.toByteArray()
        if (clipboardSync && bytes.size <= 65536) {
            session?.takeIf { it.approved }?.control?.send(Msg.CLIPBOARD, payload { writeInt(bytes.size); write(bytes) })
        }
    }

    companion object {
        private const val PORT = 47113
        private const val GRACE_MS = 120_000L
        @SuppressLint("StaticFieldLeak") // application context only
        private var instance: TargetController? = null

        fun hub(context: Context): TargetController =
            instance ?: TargetController(context.applicationContext).also { instance = it }

        fun get(context: Context): Target = hub(context)

        fun gestureFailed(code: Int) { instance?.remoteError(code) }

        fun capabilitiesChanged() {
            instance?.let { it.main.post { it.sendCapabilities(); it.publish() } }
        }
    }
}
