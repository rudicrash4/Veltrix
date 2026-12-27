package id.veltrix.app.api

import android.net.Uri
import android.view.Surface

/*
 * Contract between the UI (ui/, bt/) and the Wi-Fi layer (net/, target/).
 * UI obtains implementations from `id.veltrix.app.net.ControllerClient.get(context)` and
 * `id.veltrix.app.target.TargetController.get(context)` (process singletons).
 * All listener callbacks are delivered on the main thread. All methods are safe to call on the main thread.
 */

object Capability { const val TOUCH = 1; const val TEXT = 2; const val SCREEN = 4; const val FILE = 8; const val CLIPBOARD = 16; const val MEDIA = 32; const val POINTER = 64
    /** The target accepts KEY_EVENT; FULL_KEYS means its Veltrix keyboard is active. */
    const val KEY_EVENTS = 128; const val FULL_KEYS = 256
    /** Live touch streaming (TOUCH_STREAM) and video acknowledgements (VIDEO_ACK). */
    const val TOUCH_STREAM = 512; const val VIDEO_ACK = 1024 }

/** id = stable NSD name or cert fingerprint. fingerprint is hex and non-null when pinned (QR or saved). */
data class Peer(val id: String, val name: String, val host: String, val port: Int, val fingerprint: String? = null, val qrToken: String? = null)
/** `autoAccept` is only set on the target, by its user, for one trusted controller. */
data class SavedDevice(val fingerprint: String, val name: String, val host: String, val port: Int, val lastSeen: Long, val autoAccept: Boolean = false)
data class HistoryEntry(val time: Long, val name: String, val event: String)

sealed class LinkState {
    object Idle : LinkState()
    data class Connecting(val name: String) : LinkState()
    /**
     * The target user has to accept. Comparing `code` is optional; `changedIdentity` means a saved
     * phone with this name had a different key.
     */
    data class AwaitingApproval(val name: String, val code: String, val changedIdentity: Boolean = false) : LinkState()
    data class Connected(val name: String, val capabilities: Int) : LinkState()
    /** Link dropped unexpectedly; an authenticated resume is being attempted. */
    data class Reconnecting(val name: String, val attempt: Int) : LinkState()
    data class Failed(val reason: FailReason, val detail: String = "") : LinkState()
}
enum class FailReason { UNREACHABLE, REJECTED, TIMEOUT, BUSY, VERSION, AUTH, RATE_LIMIT, LOST }
enum class StreamState { OFF, WAITING_CONSENT, ACTIVE, DENIED }

data class Transfer(val id: Int, val name: String, val size: Long, val done: Long, val incoming: Boolean, val state: TransferState)
enum class TransferState { OFFERED, ACTIVE, COMPLETED, FAILED, CANCELLED, INTERRUPTED }

interface FileTransfers {
    fun list(): List<Transfer>
    /** Offer a document picked with ACTION_OPEN_DOCUMENT. */
    fun send(uri: Uri)
    /** Accept an OFFERED incoming transfer into a document created with ACTION_CREATE_DOCUMENT. Resumes if it already has a prefix. */
    fun accept(id: Int, destination: Uri)
    fun reject(id: Int)
    fun cancel(id: Int)
    var onChange: (() -> Unit)?
}

interface ControllerListener {
    fun onState(state: LinkState) {}
    fun onPeers(peers: List<Peer>) {}
    fun onStream(state: StreamState) {}
    /** Encoded video dimensions, after rotation. Use for aspect ratio and NativeCore.mapPoint. */
    fun onVideoSize(width: Int, height: Int) {}
    fun onClipboard(text: String) {}
    /** The target could not perform an action: 1 accessibility off, 2 not running, 3 rejected, 4 cancelled, 5 screen off. */
    fun onRemoteError(code: Int) {}
}

interface Controller {
    val state: LinkState
    val files: FileTransfers
    fun addListener(l: ControllerListener)
    fun removeListener(l: ControllerListener)

    fun startDiscovery()
    fun stopDiscovery()
    /** Parses a veltrix://pair URI, null if invalid. */
    fun parseQr(text: String): Peer?
    fun connect(peer: Peer, remember: Boolean)
    fun disconnect()
    fun savedDevices(): List<SavedDevice>
    fun forget(fingerprint: String)
    fun history(): List<HistoryEntry>

    // Input. x,y normalized 0..1. Silently ignored when not connected.
    fun tap(x: Float, y: Float)
    fun doubleTap(x: Float, y: Float)
    fun longPress(x: Float, y: Float)
    /** points = x0,y0,x1,y1,... (2..64 points; caller may pass more, it is downsampled). */
    fun stroke(points: FloatArray, durationMs: Int, drag: Boolean)
    fun scroll(x: Float, y: Float, dx: Float, dy: Float)
    /** Codes as in docs/WIRE_PROTOCOL.md */
    fun nav(action: Int)
    fun key(action: Int)
    fun text(value: String)
    fun media(action: Int)

    // Pointer mode (capability POINTER): a cursor is drawn on the target; no screen sharing needed.
    fun pointerMove(dx: Int, dy: Int)
    fun pointerButton(down: Boolean)
    fun pointerClick()
    fun pointerLongPress()
    fun pointerScroll(steps: Int)
    fun pointerHide()
    fun pointerPan(steps: Int)

    /** A HID usage with its modifiers, for targets with [Capability.KEY_EVENTS]. */
    fun keyEvent(usage: Int, modifiers: Int)
    /** A finger on the target: 1 down, 2 move, 3 up, 4 cancel. Needs [Capability.TOUCH_STREAM]. */
    fun touch(phase: Int, x: Float, y: Float)

    /** Decoder renders here; null detaches (stops the stream). */
    fun startStream(surface: Surface, maxShortSide: Int, fps: Int, bitrateKbps: Int)
    fun stopStream()

    fun sendClipboard(text: String)
}

/** Target side. */
data class PairRequest(val name: String, val fingerprint: String, val code: String, val remembered: Boolean)

data class TargetStatus(
    val enabled: Boolean,
    val addresses: List<String>,
    val port: Int,
    /** veltrix://pair URI for the QR code, null when disabled. Regenerated after use/expiry. */
    val qrUri: String?,
    val pending: PairRequest?,
    val connectedName: String?,
    val streaming: Boolean,
)

interface Target {
    val status: TargetStatus
    val files: FileTransfers
    fun addListener(l: (TargetStatus) -> Unit)
    fun removeListener(l: (TargetStatus) -> Unit)
    /** Starts/stops the foreground service and server. */
    fun enable()
    fun disable()
    fun approve(remember: Boolean)
    fun reject()
    fun stopSession()
    fun trustedControllers(): List<SavedDevice>
    fun revoke(fingerprint: String)
    /** Accept this remembered controller without asking. Off unless the target user turns it on. */
    fun setAutoAccept(fingerprint: String, on: Boolean)
    fun accessibilityEnabled(): Boolean
    /** Enabled in Settings is not enough: the system must also have connected the service. */
    fun accessibilityRunning(): Boolean
    fun imeEnabled(): Boolean
    var clipboardSync: Boolean
    fun sendClipboard(text: String)
}
