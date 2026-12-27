package id.veltrix.app.usb

/**
 * Android Open Accessory 2.0 HID requests (Android-free, unit tested). The USB host registers a HID
 * device on the connected phone, which treats it like a plugged-in keyboard and mouse.
 */
object Aoa {
    const val VENDOR_OUT = 0x40
    const val VENDOR_IN = 0xC0
    const val GET_PROTOCOL = 51
    const val REGISTER_HID = 54
    const val UNREGISTER_HID = 55
    const val SET_HID_REPORT_DESC = 56
    const val SEND_HID_EVENT = 57
    const val HID_ID = 1
    private const val CHUNK = 64

    class Request(val request: Int, val value: Int, val index: Int, val data: ByteArray)

    /** Registers the device and uploads its report descriptor in endpoint-0 sized pieces. */
    fun register(descriptor: ByteArray): List<Request> =
        listOf(Request(REGISTER_HID, HID_ID, descriptor.size, ByteArray(0))) +
            (descriptor.indices step CHUNK).map {
                Request(SET_HID_REPORT_DESC, HID_ID, it, descriptor.copyOfRange(it, minOf(descriptor.size, it + CHUNK)))
            }

    /** The descriptor uses report ids, so each event starts with one. */
    fun event(reportId: Int, body: ByteArray) =
        Request(SEND_HID_EVENT, HID_ID, 0, byteArrayOf(reportId.toByte()) + body)

    fun unregister() = Request(UNREGISTER_HID, HID_ID, 0, ByteArray(0))

    /** GET_PROTOCOL answers with a little-endian version; HID needs 2 or newer. */
    fun supportsHid(reply: ByteArray, length: Int) = length >= 2 && (reply[0].toInt() and 0xFF) + ((reply[1].toInt() and 0xFF) shl 8) >= 2
}
