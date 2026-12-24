@file:Suppress("DEPRECATION") // android.hardware.Camera is far smaller than Camera2 for a one-off scan

package id.veltrix.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Camera
import android.os.Bundle
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.LinearLayout
import com.google.zxing.BinaryBitmap
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import id.veltrix.app.R

class QrScanActivity : BaseActivity(), SurfaceHolder.Callback {
    private var camera: Camera? = null
    private var holder: SurfaceHolder? = null
    private var frames = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = column()
        root.label(getString(R.string.scan_hint))
        val view = SurfaceView(this)
        view.holder.addCallback(this)
        root.addView(view, LinearLayout.LayoutParams(dp(300), dp(400)))
        setRoot(root)
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 1)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) open() else finish()
    }

    override fun surfaceCreated(h: SurfaceHolder) { holder = h; open() }
    override fun surfaceChanged(h: SurfaceHolder, format: Int, width: Int, height: Int) {}
    override fun surfaceDestroyed(h: SurfaceHolder) { holder = null; close() }

    private fun open() {
        val h = holder ?: return
        if (camera != null || checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return
        try {
            val c = Camera.open() ?: return finish()
            camera = c
            val params = c.parameters
            if (Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE in params.supportedFocusModes) {
                params.focusMode = Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE
            }
            c.parameters = params
            c.setDisplayOrientation(90)
            c.setPreviewDisplay(h)
            val size = c.parameters.previewSize
            c.setPreviewCallback { data, _ ->
                // Decoding every tenth frame is plenty and keeps CPU low.
                if (++frames % 10 != 0 || data == null) return@setPreviewCallback
                val source = PlanarYUVLuminanceSource(data, size.width, size.height, 0, 0, size.width, size.height, false)
                try {
                    val text = QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text
                    close()
                    setResult(RESULT_OK, Intent().putExtra("qr", text))
                    finish()
                } catch (e: ReaderException) {
                    // No code in this frame.
                }
            }
            c.startPreview()
        } catch (e: Exception) {
            close()
            finish()
        }
    }

    private fun close() {
        camera?.apply { setPreviewCallback(null); stopPreview(); release() }
        camera = null
    }

    override fun onStop() { close(); super.onStop() }
}
