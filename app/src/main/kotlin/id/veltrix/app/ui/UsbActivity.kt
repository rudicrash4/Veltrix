package id.veltrix.app.ui

import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import id.veltrix.app.R
import id.veltrix.app.usb.UsbHid
import id.veltrix.app.usb.UsbState

/** Mouse and keyboard for a phone on the other end of a USB-C cable. */
class UsbActivity : BaseActivity() {
    private lateinit var status: TextView
    private lateinit var content: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val c = screen(R.string.mode_usb)
        c.label(getString(R.string.usb_intro), 13f)
        status = c.card().label("", 17f)
        content = column().also { c.addView(it, MATCH, WRAP) }
        c.card().label(getString(R.string.usb_help), 13f)
    }

    override fun onStart() {
        super.onStart()
        UsbHid.onChange = ::render
        UsbHid.refresh(this)
        render()
    }

    override fun onStop() {
        UsbHid.onChange = null
        super.onStop()
    }

    private fun render() {
        val s = UsbHid.state
        status.text = when (s) {
            UsbState.UNSUPPORTED -> getString(R.string.usb_unsupported)
            UsbState.NO_DEVICE -> getString(R.string.usb_none)
            UsbState.FOUND -> getString(R.string.usb_found, UsbHid.deviceName())
            UsbState.ASKING -> getString(R.string.usb_asking)
            UsbState.CONNECTING -> getString(R.string.hid_connecting)
            UsbState.CONNECTED -> getString(R.string.hid_connected, UsbHid.deviceName())
            UsbState.REFUSED -> getString(R.string.usb_refused)
            UsbState.NOT_ANDROID -> getString(R.string.usb_not_android)
        }
        content.removeAllViews()
        when (s) {
            UsbState.FOUND, UsbState.REFUSED, UsbState.NOT_ANDROID ->
                content.button(R.string.connect, R.drawable.ic_usb) { UsbHid.connect(this) }
            UsbState.NO_DEVICE -> content.button(R.string.retry, R.drawable.ic_rotate) { UsbHid.refresh(this) }
            UsbState.CONNECTED -> {
                content.controlTiles("usb")
                content.button(R.string.disconnect, R.drawable.ic_power) { UsbHid.disconnect(this) }
            }
            else -> {}
        }
    }
}
