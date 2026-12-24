package id.veltrix.app.target

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle

/** Shows the system screen-capture consent dialog and forwards the answer to the service. */
class ProjectionConsentActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            startActivityForResult(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent(), 1)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        startService(TargetService.intent(this, TargetService.PROJECTION)
            .putExtra("code", resultCode)
            .putExtra("data", if (resultCode == RESULT_OK) data else null))
        finish()
    }
}
