package id.veltrix.app.core

/** JNI boundary to the Rust core (rust/). Signatures are the contract; names are looked up by symbol. */
object NativeCore {
    init { System.loadLibrary("veltrix_core") }

    // HID: report bodies WITHOUT the report id byte. Ids: keyboard=1, mouse=2, consumer=3.
    external fun hidDescriptor(): ByteArray
    /** 8 bytes: modifiers, reserved, up to 6 usages. */
    external fun keyboardReport(modifiers: Int, usages: IntArray): ByteArray
    /** 5 bytes: buttons (1 left, 2 right, 4 middle), dx, dy, wheel, pan; deltas clamped to -127..127. */
    external fun mouseReport(buttons: Int, dx: Int, dy: Int, wheel: Int, pan: Int): ByteArray
    /** 2 bytes little-endian consumer usage, 0 = release. */
    external fun consumerReport(usage: Int): ByteArray
    /** US layout. One entry per code point: (modifiers shl 8) or usage, or -1 if not typeable. */
    external fun textToHid(text: String): IntArray

    // Framing (docs/WIRE_PROTOCOL.md). Throws IllegalArgumentException on invalid input.
    external fun encodeFrame(type: Int, seq: Int, payload: ByteArray): ByteArray
    external fun decoderNew(maxFrame: Int): Long
    /** Feeds `length` bytes; returns complete validated frames, each as [version,type,seq(4),payload]. */
    external fun decoderPush(handle: Long, data: ByteArray, length: Int): Array<ByteArray>
    external fun decoderFree(handle: Long)

    // Bounded priority queue of encoded frames. Lower priority value is sent first.
    external fun queueNew(capacityPerPriority: Int): Long
    /** false if that priority lane is full or the queue is closed. */
    external fun queuePush(handle: Long, priority: Int, frame: ByteArray): Boolean
    /** Blocks up to timeoutMs; null on timeout or closed. */
    external fun queuePop(handle: Long, timeoutMs: Int): ByteArray?
    external fun queueClose(handle: Long)
    external fun queueFree(handle: Long)

    // Incremental SHA-256.
    external fun hashNew(): Long
    external fun hashUpdate(handle: Long, data: ByteArray, offset: Int, length: Int)
    /** Returns digest and frees the handle. */
    external fun hashFinish(handle: Long): ByteArray
    external fun hashFree(handle: Long)

    /** 6 decimal digits, zero padded. */
    external fun pairingCode(targetFp: ByteArray, controllerFp: ByteArray, serverNonce: ByteArray, clientNonce: ByteArray): String

    /** Maps a view point onto letterboxed video. Returns [x,y] in 0..1, or null if outside the picture. */
    external fun mapPoint(x: Float, y: Float, viewW: Int, viewH: Int, frameW: Int, frameH: Int): FloatArray?
}
