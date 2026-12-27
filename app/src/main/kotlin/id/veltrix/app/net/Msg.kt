package id.veltrix.app.net

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer

/** Message types and payload helpers, see docs/WIRE_PROTOCOL.md. */
object Msg {
    const val HELLO = 1; const val HELLO_ACK = 2; const val PAIR_REVEAL = 3; const val PAIR_ACCEPT = 4
    const val PAIR_REJECT = 5; const val SESSION_STOP = 6; const val HEARTBEAT = 7; const val ERROR = 8
    const val CAPABILITIES = 9; const val POINTER_GESTURE = 16; const val STROKE = 17; const val SCROLL = 18
    const val NAV_ACTION = 19; const val KEY_ACTION = 20; const val TEXT_COMMIT = 21; const val MEDIA_ACTION = 22
    const val POINTER = 23
    const val DISPLAY_INFO = 24; const val STREAM_CONFIG = 25; const val STREAM_STATUS = 26; const val CLIPBOARD = 27
    const val KEY_EVENT = 28; const val TOUCH_STREAM = 29; const val VIDEO_ACK = 42
    const val AUX_HELLO = 32; const val VIDEO_CONFIG = 40; const val VIDEO_FRAME = 41
    const val FILE_OFFER = 48; const val FILE_ACCEPT = 49; const val FILE_REJECT = 50; const val FILE_CHUNK = 51
    const val FILE_ACK = 52; const val FILE_COMPLETE = 53; const val FILE_CANCEL = 54

    const val MAX_CONTROL = 131072
    const val MAX_VIDEO = 4194304

    fun priority(type: Int) = when (type) {
        SESSION_STOP -> 0
        in 16..23, KEY_EVENT, TOUCH_STREAM, VIDEO_ACK -> 1
        VIDEO_CONFIG, VIDEO_FRAME -> 3
        FILE_CHUNK -> 4
        else -> 2
    }
}

fun payload(block: DataOutputStream.() -> Unit): ByteArray {
    val bytes = ByteArrayOutputStream()
    DataOutputStream(bytes).block()
    return bytes.toByteArray()
}

fun DataOutputStream.str(value: String, maxBytes: Int) {
    var text = value
    while (text.toByteArray().size > maxBytes) text = text.dropLast(1)
    val b = text.toByteArray()
    writeShort(b.size)
    write(b)
}

fun ByteBuffer.str(): String = String(bytes(short.toInt() and 0xFFFF))
fun ByteBuffer.bytes(n: Int): ByteArray = ByteArray(n).also { get(it) }
fun ByteBuffer.rest(): ByteArray = bytes(remaining())

fun ByteArray.hex(): String = joinToString("") { "%02x".format(it) }
fun String.unhex(): ByteArray = ByteArray(length / 2) { substring(it * 2, it * 2 + 2).toInt(16).toByte() }
