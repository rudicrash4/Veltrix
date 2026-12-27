package id.veltrix.app.ui

import android.content.Intent
import android.os.Bundle
import android.text.format.Formatter
import android.widget.LinearLayout
import android.widget.ProgressBar
import id.veltrix.app.R
import id.veltrix.app.api.FileTransfers
import id.veltrix.app.api.TransferState
import id.veltrix.app.net.ControllerClient
import id.veltrix.app.target.TargetController

/** Send and receive for either role; the extra "target" selects the side. */
class FilesActivity : BaseActivity() {
    private lateinit var files: FileTransfers
    private lateinit var list: LinearLayout
    private var accepting = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        files = if (intent.getBooleanExtra("target", false)) TargetController.get(this).files else ControllerClient.get(this).files
        accepting = savedInstanceState?.getInt("accepting", -1) ?: -1
        val c = screen(R.string.files)
        c.label(getString(R.string.files_note))
        c.button(R.string.send_file, R.drawable.ic_send) {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 1)
        }
        list = column().also { c.addView(it, MATCH, WRAP) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("accepting", accepting)
        super.onSaveInstanceState(outState)
    }

    override fun onStart() { super.onStart(); files.onChange = ::render; render() }
    override fun onStop() { files.onChange = null; super.onStop() }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val uri = data?.data ?: return
        if (resultCode != RESULT_OK) return
        if (requestCode == 1) files.send(uri) else files.accept(accepting, uri)
    }

    private fun render() {
        list.removeAllViews()
        for (t in files.list()) {
            val direction = getString(if (t.incoming) R.string.incoming else R.string.outgoing)
            val state = getString(when (t.state) {
                TransferState.OFFERED -> R.string.t_offered
                TransferState.ACTIVE -> R.string.t_active
                TransferState.COMPLETED -> R.string.t_done
                TransferState.FAILED -> R.string.t_failed
                TransferState.CANCELLED -> R.string.t_cancelled
                TransferState.INTERRUPTED -> R.string.t_interrupted
            })
            list.label("${t.name} (${Formatter.formatShortFileSize(this, t.size)})\n$direction · $state")
            if (t.state == TransferState.ACTIVE) {
                list.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 1000
                    progress = if (t.size == 0L) 0 else (t.done * 1000 / t.size).toInt()
                }, MATCH, WRAP)
            }
            if (t.incoming && t.state == TransferState.OFFERED) {
                list.grid(2, listOf(
                    Triple(getString(R.string.accept), R.drawable.ic_check) {
                        accepting = t.id
                        startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                            .setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, t.name), 2)
                    },
                    Triple(getString(R.string.reject), R.drawable.ic_close) { files.reject(t.id) },
                ))
            } else if (t.state == TransferState.ACTIVE || t.state == TransferState.OFFERED) {
                list.button(getString(android.R.string.cancel), R.drawable.ic_close) { files.cancel(t.id) }
            }
        }
    }
}
