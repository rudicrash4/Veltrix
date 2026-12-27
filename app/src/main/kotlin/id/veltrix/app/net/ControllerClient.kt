package id.veltrix.app.net

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.widget.Toast
import id.veltrix.app.R
import id.veltrix.app.api.Capability
import id.veltrix.app.api.Controller
import id.veltrix.app.api.ControllerListener
import id.veltrix.app.api.FailReason
import id.veltrix.app.api.LinkState
import id.veltrix.app.api.Peer
import id.veltrix.app.api.SavedDevice
import id.veltrix.app.api.StreamState
import id.veltrix.app.core.AppLog
import id.veltrix.app.core.NativeCore
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Executors
import javax.net.ssl.SSLSocket

/** Controller side of a Wi-Fi session. State is confined to the main thread. */
class ControllerClient private constructor(private val context: Context) : Controller {
    /** Present on automatic reconnect attempts. `peer.qrToken` carries the previous session id. */
    private data class Resume(val peer: Peer, val name: String, val remember: Boolean, val attempt: Int)

    private class Session(val peer: Peer, val remember: Boolean, val resume: Resume? = null) {
        var videoRetries = 0
        var control: Link? = null
        var file: Link? = null
        @Volatile var video: Link? = null
        var fingerprint = ""
        var sessionId = ByteArray(0)
        var name = peer.name
        var accepted = false
        var confirmed = false
        var capabilities = 0
    }

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newCachedThreadPool()
    private val listeners = ArrayList<ControllerListener>()
    private val store = Store(context, "controller")
    private val discovery by lazy { Discovery(context) }
    @Volatile private var session: Session? = null
    private var videoRequest: Pair<Surface, ByteArray>? = null
    private var retry: Runnable? = null
    @Volatile private var surface: Surface? = null
    private var decoder: VideoDecoder? = null
    private val decoderLock = Any()

    @Volatile override var state: LinkState = LinkState.Idle
        private set
    override val files = FileEngine(context, 1).apply {
        onOffer = { name -> Toast.makeText(context, context.getString(R.string.notify_file, name), Toast.LENGTH_LONG).show() }
    }

    override fun addListener(l: ControllerListener) { listeners.add(l); l.onState(state) }
    override fun removeListener(l: ControllerListener) { listeners.remove(l) }
    private fun emit(block: (ControllerListener) -> Unit) = listeners.toList().forEach(block)

    private fun set(s: LinkState) {
        state = s
        // Keeps the process and Wi-Fi awake for as long as a session exists.
        when (s) {
            is LinkState.Connected -> ControllerService.start(context, "wifi")
            is LinkState.Idle, is LinkState.Failed -> ControllerService.stop(context, "wifi")
            else -> {}
        }
        emit { it.onState(s) }
    }

    override fun startDiscovery() = discovery.start { peers -> emit { it.onPeers(peers) } }
    override fun stopDiscovery() = discovery.stop()

    override fun parseQr(text: String): Peer? = QrLink.parse(text)?.let {
        Peer(it.fingerprint, it.name, it.host, it.port, it.fingerprint, it.token)
    }

    private fun openSocket(peer: Peer, pin: String?): SSLSocket {
        val raw = Socket()
        try {
            raw.connect(InetSocketAddress(peer.host, peer.port), 6000)
            raw.tcpNoDelay = true
            val socket = Identity.context(pin).socketFactory.createSocket(raw, peer.host, peer.port, true) as SSLSocket
            socket.enabledProtocols = arrayOf("TLSv1.3")
            socket.soTimeout = 10000
            socket.startHandshake()
            return socket
        } catch (e: Exception) {
            runCatching { raw.close() }
            throw e
        }
    }

    override fun connect(peer: Peer, remember: Boolean) {
        disconnect()
        if (!QrLink.isLocal(peer.host)) return set(LinkState.Failed(FailReason.UNREACHABLE, peer.host))
        set(LinkState.Connecting(peer.name))
        open(Session(peer, remember))
    }

    private fun open(s: Session) {
        val peer = s.peer
        session = s
        io.execute {
            try {
                val socket = openSocket(peer, peer.fingerprint)
                main.post { if (session === s) hello(s, socket) else runCatching { socket.close() } }
            } catch (e: javax.net.ssl.SSLException) {
                main.post { fail(s, FailReason.AUTH) }
            } catch (e: IOException) {
                main.post { fail(s, FailReason.UNREACHABLE) }
            } catch (e: Exception) {
                AppLog.add("connect failed: ${e.javaClass.simpleName}")
                main.post { fail(s, FailReason.AUTH) }
            }
        }
    }

    private fun link(socket: SSLSocket, s: Session, max: Int, onMessage: (Int, ByteBuffer) -> Unit, onClosed: () -> Unit): Link =
        Link(socket, max, 256, onMessage, onClosed)

    private fun hello(s: Session, socket: SSLSocket) {
        val targetFp = Identity.peerFingerprint(socket)
        s.fingerprint = targetFp.hex()
        val nonce = ByteArray(32).also { SecureRandom().nextBytes(it) }
        lateinit var control: Link
        control = link(socket, s, Msg.MAX_CONTROL, { type, data ->
            if (type == Msg.HELLO_ACK) {
                data.short
                val name = data.str()
                val serverNonce = data.bytes(32)
                val code = NativeCore.pairingCode(targetFp, Identity.ownFingerprint, serverNonce, nonce)
                control.send(Msg.PAIR_REVEAL, nonce)
                main.post {
                    if (session !== s) return@post
                    s.name = name
                    // QR and saved devices are already pinned by fingerprint.
                    s.confirmed = s.peer.fingerprint != null
                    if (s.resume == null) set(LinkState.AwaitingApproval(name, code, !s.confirmed))
                }
            } else main.post { if (session === s) onControl(s, type, data) }
        }, { main.post { fail(s, FailReason.LOST) } })
        s.control = control
        control.start()
        control.send(Msg.HELLO, payload {
            writeByte(1); writeByte(0)
            str(Build.MODEL, 64)
            write(MessageDigest.getInstance("SHA-256").digest(nonce))
            str(s.peer.qrToken.orEmpty(), 64)
        })
        // Pairing must finish within the target's 60 s window.
        main.postDelayed({ if (session === s && state !is LinkState.Connected) fail(s, FailReason.TIMEOUT) }, if (s.resume != null) 8_000 else 65_000)
    }

    override fun confirmCode() {
        val s = session ?: return
        s.confirmed = true
        val current = state
        if (s.accepted) connected(s)
        else if (current is LinkState.AwaitingApproval) set(current.copy(needsConfirm = false))
    }

    private fun onControl(s: Session, type: Int, data: ByteBuffer) {
        if (type == Msg.PAIR_ACCEPT && !s.accepted) {
            s.sessionId = data.bytes(16)
            s.capabilities = data.int
            s.accepted = true
            if (s.confirmed) connected(s)
        } else if (type == Msg.PAIR_REJECT) {
            val reason = when (data.get().toInt()) {
                2 -> FailReason.TIMEOUT; 3 -> FailReason.BUSY; 4 -> FailReason.VERSION
                5 -> FailReason.AUTH; 6 -> FailReason.RATE_LIMIT; else -> FailReason.REJECTED
            }
            fail(s, reason)
        } else if (s.accepted) {
            when (type) {
                Msg.CAPABILITIES -> {
                    s.capabilities = data.int
                    if (state is LinkState.Connected) set(LinkState.Connected(s.name, s.capabilities))
                }
                Msg.SESSION_STOP -> disconnect()
                Msg.STREAM_STATUS -> {
                    val stream = when (data.get().toInt()) {
                        1 -> StreamState.WAITING_CONSENT; 2 -> StreamState.ACTIVE; 3 -> StreamState.DENIED; else -> StreamState.OFF
                    }
                    emit { it.onStream(stream) }
                }
                Msg.ERROR -> {
                    val code = data.short.toInt()
                    emit { it.onRemoteError(code) }
                }
                Msg.CLIPBOARD -> {
                    val text = String(data.bytes(data.int))
                    emit { it.onClipboard(text) }
                }
            }
        }
    }

    private fun connected(s: Session) {
        if (state is LinkState.Connected) return
        set(LinkState.Connected(s.name, s.capabilities))
        store.log(s.name, "connected")
        if (s.remember) store.save(SavedDevice(s.fingerprint, s.name, s.peer.host, s.peer.port, System.currentTimeMillis()))
        openAux(s, 2)
    }

    /** channel 1 = video, 2 = file. Same pinned certificate as the control link. */
    private fun openAux(s: Session, channel: Int) {
        io.execute {
            try {
                val socket = openSocket(s.peer, s.fingerprint)
                lateinit var aux: Link
                aux = link(socket, s, if (channel == 1) Msg.MAX_VIDEO else Msg.MAX_CONTROL, { type, data ->
                    if (channel == 1) onVideo(type, data) else files.handle(type, data)
                }, {
                    main.post {
                        if (channel == 2) { if (files.link === aux) files.interrupt() }
                        else reopenVideo(s, aux)
                    }
                })
                main.post {
                    if (session !== s) { runCatching { socket.close() }; return@post }
                    aux.start()
                    aux.send(Msg.AUX_HELLO, payload { writeByte(channel); write(s.sessionId) })
                    if (channel == 1) { s.video?.close(); s.video = aux; sendStreamConfig(s) } else { s.file = aux; files.link = aux }
                }
            } catch (e: Exception) {
                AppLog.add("channel $channel failed: ${e.javaClass.simpleName}")
                main.post { if (session === s && channel == 1) emit { it.onStream(StreamState.OFF) } }
            }
        }
    }

    /** The video channel dropped while the session is alive: open it again a few times. */
    private fun reopenVideo(s: Session, old: Link) {
        if (session !== s || s.video !== old || videoRequest == null) return
        s.video = null
        if (s.videoRetries++ < 3) main.postDelayed({ if (session === s && videoRequest != null && s.video == null) openAux(s, 1) }, 1000)
        else emit { it.onStream(StreamState.OFF) }
    }

    /** Video reader thread. */
    private fun onVideo(type: Int, data: ByteBuffer) {
        if (type == Msg.VIDEO_CONFIG) {
            val w = data.short.toInt() and 0xFFFF
            val h = data.short.toInt() and 0xFFFF
            val csd = data.bytes(data.int)
            synchronized(decoderLock) {
                decoder?.release()
                decoder = null
                val target = surface ?: return
                decoder = runCatching { VideoDecoder(target, w, h, csd) }
                    .onFailure { AppLog.add("decoder unavailable: ${it.javaClass.simpleName}") }.getOrNull()
            }
            main.post { session?.videoRetries = 0; emit { it.onVideoSize(w, h) } }
        } else if (type == Msg.VIDEO_FRAME) {
            val key = data.get().toInt() == 1
            val pts = data.long
            synchronized(decoderLock) { decoder }?.feed(data.rest(), key, pts)
            if (has(Capability.VIDEO_ACK)) session?.control?.send(Msg.VIDEO_ACK, payload { writeLong(pts) })
        }
    }

    override fun startStream(surface: Surface, maxShortSide: Int, fps: Int, bitrateKbps: Int) {
        val s = session ?: return
        this.surface = surface
        videoRequest = surface to payload { writeByte(1); writeShort(maxShortSide); writeByte(fps); writeInt(bitrateKbps) }
        // A new video link per start guarantees a fresh VIDEO_CONFIG and keyframe.
        s.video?.close()
        s.video = null
        openAux(s, 1)
    }

    private fun sendStreamConfig(s: Session) { videoRequest?.let { s.control?.send(Msg.STREAM_CONFIG, it.second) } }

    override fun stopStream() {
        val s = session
        videoRequest = null
        surface = null
        s?.control?.send(Msg.STREAM_CONFIG, payload { writeByte(2); writeShort(480); writeByte(15); writeInt(1000) })
        s?.video?.close()
        s?.video = null
        synchronized(decoderLock) { decoder?.release(); decoder = null }
    }

    override fun disconnect() {
        retry?.let { main.removeCallbacks(it) }
        retry = null
        val s = session ?: run { if (state !is LinkState.Idle) set(LinkState.Idle); return }
        s.control?.send(Msg.SESSION_STOP)
        close(s)
        store.log(s.name, "disconnected")
        set(LinkState.Idle)
    }

    private fun fail(s: Session, reason: FailReason) {
        if (session !== s) return
        val transient = reason == FailReason.LOST || reason == FailReason.UNREACHABLE || reason == FailReason.TIMEOUT
        val plan = when {
            reason == FailReason.LOST && state is LinkState.Connected ->
                Resume(s.peer.copy(fingerprint = s.fingerprint, qrToken = s.sessionId.hex()), s.name, s.remember, 0)
            transient -> s.resume
            else -> null
        }
        close(s)
        val delay = plan?.let { Backoff.delay(it.attempt) }
        if (plan != null && delay != null) {
            set(LinkState.Reconnecting(plan.name, plan.attempt + 1))
            val next = Runnable {
                retry = null
                open(Session(plan.peer, plan.remember, plan.copy(attempt = plan.attempt + 1)))
            }
            retry = next
            main.postDelayed(next, delay)
            return
        }
        val final = if (s.resume != null) FailReason.LOST else reason
        store.log(s.name, final.name.lowercase())
        set(LinkState.Failed(final))
    }

    private fun close(s: Session) {
        stopStream()
        session = null
        files.interrupt()
        s.file?.close()
        s.control?.close()
    }

    /** Instrumented tests close this to simulate a lost network. */
    internal fun controlSocketForTest(): java.net.Socket? = session?.control?.socket

    override fun savedDevices() = store.devices()
    override fun forget(fingerprint: String) = store.forget(fingerprint)
    override fun history() = store.history()

    private fun input(type: Int, body: ByteArray) {
        if (state is LinkState.Connected) session?.control?.send(type, body)
    }

    private fun unit(v: Float) = if (v.isNaN()) 0f else v.coerceIn(0f, 1f)
    private fun gesture(kind: Int, x: Float, y: Float) =
        input(Msg.POINTER_GESTURE, payload { writeByte(kind); writeFloat(unit(x)); writeFloat(unit(y)) })

    override fun tap(x: Float, y: Float) = gesture(1, x, y)
    override fun doubleTap(x: Float, y: Float) = gesture(2, x, y)
    override fun longPress(x: Float, y: Float) = gesture(3, x, y)

    override fun stroke(points: FloatArray, durationMs: Int, drag: Boolean) {
        val total = points.size / 2
        if (total < 2) return
        val n = minOf(total, 64)
        input(Msg.STROKE, payload {
            writeByte(if (drag) 2 else 1); writeShort(durationMs.coerceIn(1, 10000)); writeShort(n)
            for (i in 0 until n) {
                val j = i * (total - 1) / (n - 1)
                writeFloat(unit(points[j * 2])); writeFloat(unit(points[j * 2 + 1]))
            }
        })
    }

    override fun scroll(x: Float, y: Float, dx: Float, dy: Float) = input(Msg.SCROLL, payload {
        writeFloat(unit(x)); writeFloat(unit(y)); writeFloat(dx.coerceIn(-1f, 1f)); writeFloat(dy.coerceIn(-1f, 1f))
    })

    override fun nav(action: Int) = input(Msg.NAV_ACTION, byteArrayOf(action.toByte()))
    override fun key(action: Int) = input(Msg.KEY_ACTION, byteArrayOf(action.toByte()))
    override fun media(action: Int) = input(Msg.MEDIA_ACTION, byteArrayOf(action.toByte()))
    override fun text(value: String) {
        if (value.isNotEmpty()) input(Msg.TEXT_COMMIT, payload { str(value, 4096) })
    }

    private fun pointer(action: Int, dx: Float = 0f, dy: Float = 0f) = input(Msg.POINTER, payload {
        writeByte(action); writeFloat(dx.coerceIn(-1f, 1f)); writeFloat(dy.coerceIn(-1f, 1f))
    })

    // Trackpad units are thousandths of the target's shorter side.
    override fun pointerMove(dx: Int, dy: Int) = pointer(1, dx / 1000f, dy / 1000f)
    override fun pointerButton(down: Boolean) = pointer(if (down) 4 else 5)
    override fun pointerClick() = pointer(2)
    override fun pointerLongPress() = pointer(3)
    override fun pointerScroll(steps: Int) = pointer(6, 0f, steps * 0.05f)
    override fun pointerHide() = pointer(7)

    override fun keyEvent(usage: Int, modifiers: Int) {
        if (has(Capability.KEY_EVENTS)) input(Msg.KEY_EVENT, payload { writeShort(usage); writeByte(modifiers and 15) })
    }

    override fun touch(phase: Int, x: Float, y: Float) {
        if (has(Capability.TOUCH_STREAM)) input(Msg.TOUCH_STREAM, payload { writeByte(phase); writeFloat(unit(x)); writeFloat(unit(y)) })
    }

    /** A message the peer does not know closes the link, so new ones are only sent when announced. */
    private fun has(capability: Int) = ((state as? LinkState.Connected)?.capabilities ?: 0) and capability != 0

    override fun sendClipboard(text: String) {
        val bytes = text.toByteArray()
        if (bytes.size <= 65536) input(Msg.CLIPBOARD, payload { writeInt(bytes.size); write(bytes) })
    }

    companion object {
        @SuppressLint("StaticFieldLeak") // application context only
        private var instance: ControllerClient? = null
        fun get(context: Context): Controller =
            instance ?: ControllerClient(context.applicationContext).also { instance = it }
    }
}
