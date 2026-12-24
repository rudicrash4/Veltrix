package id.veltrix.app.net

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import id.veltrix.app.api.FileTransfers
import id.veltrix.app.api.Transfer
import id.veltrix.app.api.TransferState
import id.veltrix.app.core.AppLog
import id.veltrix.app.core.NativeCore
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.zip.CRC32

private const val CHUNK = 65536
private const val WINDOW = 8L * CHUNK

/**
 * Chunked, checksummed, resumable transfers over the file link. Outgoing files are offered and only
 * sent after the peer accepts. `idBase` keeps the two sides' ids distinct (controller odd, target even).
 */
class FileEngine(context: Context, idBase: Int) : FileTransfers {
    private class Item(val id: Int, val name: String, val size: Long, val sha: ByteArray, val incoming: Boolean) {
        @Volatile var state = TransferState.OFFERED
        @Volatile var done = 0L
        @Volatile var acked = 0L
        var uri: Uri? = null
        var out: FileOutputStream? = null
        var hash = 0L
        val lock = Object()
    }

    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val items = ConcurrentHashMap<Int, Item>()
    private val partials = app.getSharedPreferences("veltrix-partials", Context.MODE_PRIVATE)
    private var nextId = idBase
    private var lastNotify = 0L

    @Volatile var link: Link? = null
    /** Main thread: an incoming file is waiting for confirmation. */
    var onOffer: ((String) -> Unit)? = null
    override var onChange: (() -> Unit)? = null

    override fun list(): List<Transfer> = items.values.sortedByDescending { it.id }
        .map { Transfer(it.id, it.name, it.size, it.done, it.incoming, it.state) }

    private fun changed(force: Boolean = true) {
        val now = System.currentTimeMillis()
        if (!force && now - lastNotify < 200) return
        lastNotify = now
        main.post { onChange?.invoke() }
    }

    override fun send(uri: Uri) {
        worker.execute {
            try {
                var name = "file"
                app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) name = it.getString(0) ?: name
                }
                name = name.replace(Regex("[/\\\\\u0000]"), "_").take(80).ifEmpty { "file" }
                if (name == "." || name == "..") name = "file"
                var size = 0L
                val sha = open(uri).use { hashStream(it, Long.MAX_VALUE) { n -> size += n } }.let { NativeCore.hashFinish(it) }
                val id = synchronized(this) { nextId.also { nextId += 2 } }
                val item = Item(id, name, size, sha, false).also { it.uri = uri }
                items[id] = item
                val ok = link?.send(Msg.FILE_OFFER, payload { writeInt(id); writeLong(size); write(sha); str(name, 255) }) == true
                if (!ok) item.state = TransferState.FAILED
            } catch (e: Exception) {
                AppLog.add("cannot read file: ${e.javaClass.simpleName}")
            }
            changed()
        }
    }

    private fun open(uri: Uri): InputStream = app.contentResolver.openInputStream(uri) ?: throw IOException("unreadable")

    /** Returns a live native hash of up to `limit` bytes. */
    private fun hashStream(input: InputStream, limit: Long, count: (Int) -> Unit): Long {
        val hash = NativeCore.hashNew()
        val buffer = ByteArray(CHUNK)
        var left = limit
        try {
            while (left > 0) {
                val n = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                if (n < 0) break
                NativeCore.hashUpdate(hash, buffer, 0, n)
                left -= n
                count(n)
            }
        } catch (e: IOException) {
            NativeCore.hashFree(hash)
            throw e
        }
        return hash
    }

    override fun accept(id: Int, destination: Uri) {
        val item = items[id] ?: return
        if (!item.incoming || item.state != TransferState.OFFERED) return
        item.state = TransferState.ACTIVE
        changed()
        worker.execute {
            try {
                val key = item.sha.hex()
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                var target = destination
                var offset = 0L
                // Resume into the partial file from an earlier interrupted attempt, if it still exists.
                val previous = partials.getString(key, null)?.let(Uri::parse)
                if (previous != null && previous != destination) {
                    val length = runCatching { app.contentResolver.openFileDescriptor(previous, "rw")?.use { it.statSize } }.getOrNull() ?: 0L
                    if (length in 1 until item.size) {
                        target = previous
                        offset = length
                        runCatching { DocumentsContract.deleteDocument(app.contentResolver, destination) }
                    }
                }
                runCatching { app.contentResolver.takePersistableUriPermission(target, flags) }
                var hash = 0L
                if (offset > 0) hash = open(target).use { hashStream(it, offset) {} } else hash = NativeCore.hashNew()
                val descriptor = app.contentResolver.openFileDescriptor(target, if (offset > 0) "rw" else "rwt")
                    ?: throw IOException("unwritable")
                val stream = android.os.ParcelFileDescriptor.AutoCloseOutputStream(descriptor)
                stream.channel.position(offset)
                synchronized(item.lock) {
                    item.uri = target; item.out = stream; item.hash = hash; item.done = offset
                }
                partials.edit().putString(key, target.toString()).apply()
                link?.send(Msg.FILE_ACCEPT, payload { writeInt(id); writeLong(offset) })
                if (offset == item.size) finish(item)
            } catch (e: Exception) {
                AppLog.add("cannot write file: ${e.javaClass.simpleName}")
                stop(item, TransferState.FAILED)
                link?.send(Msg.FILE_CANCEL, payload { writeInt(id) })
            }
        }
    }

    override fun reject(id: Int) {
        val item = items[id] ?: return
        if (item.state != TransferState.OFFERED) return
        stop(item, TransferState.CANCELLED)
        link?.send(Msg.FILE_REJECT, payload { writeInt(id) })
    }

    override fun cancel(id: Int) {
        val item = items[id] ?: return
        if (item.state != TransferState.OFFERED && item.state != TransferState.ACTIVE) return
        stop(item, TransferState.CANCELLED)
        link?.send(Msg.FILE_CANCEL, payload { writeInt(id) })
    }

    private fun stop(item: Item, state: TransferState) {
        synchronized(item.lock) {
            item.state = state
            runCatching { item.out?.close() }
            item.out = null
            if (item.hash != 0L) NativeCore.hashFree(item.hash)
            item.hash = 0
            item.lock.notifyAll()
        }
        changed()
    }

    /** The link dropped: unfinished transfers stay resumable. */
    fun interrupt() {
        link = null
        items.values.filter { it.state == TransferState.ACTIVE || it.state == TransferState.OFFERED }
            .forEach { stop(it, TransferState.INTERRUPTED) }
    }

    /** Called on the file link's reader thread. */
    fun handle(type: Int, data: ByteBuffer) {
        if (type == Msg.FILE_OFFER) {
            val id = data.int
            val size = data.long
            val sha = data.bytes(32)
            val name = data.str()
            val pending = items.values.count { it.state == TransferState.OFFERED }
            // Finished entries may be replaced: a restarted peer numbers its transfers from the start again.
            val busy = items[id]?.state.let { it == TransferState.OFFERED || it == TransferState.ACTIVE }
            if (size < 0 || busy || pending >= 16) return
            items[id] = Item(id, name, size, sha, true)
            main.post { onOffer?.invoke(name) }
            return changed()
        }
        val item = items[data.int] ?: return
        when (type) {
            Msg.FILE_ACCEPT -> {
                val offset = data.long
                if (item.incoming || item.state != TransferState.OFFERED || offset !in 0..item.size) return
                item.state = TransferState.ACTIVE
                item.done = offset
                item.acked = offset
                // Separate thread: the executor stays free and this reader keeps receiving ACKs.
                Thread({ upload(item, offset) }, "veltrix-file").start()
                changed()
            }
            Msg.FILE_REJECT, Msg.FILE_CANCEL -> if (item.state == TransferState.OFFERED || item.state == TransferState.ACTIVE) stop(item, TransferState.CANCELLED)
            Msg.FILE_ACK -> {
                val offset = data.long
                synchronized(item.lock) { item.acked = maxOf(item.acked, offset); item.lock.notifyAll() }
                changed(false)
            }
            Msg.FILE_CHUNK -> receive(item, data)
            Msg.FILE_COMPLETE -> if (!item.incoming && item.state == TransferState.ACTIVE) {
                stop(item, if (data.get().toInt() == 1) TransferState.COMPLETED else TransferState.FAILED)
            }
        }
    }

    private fun receive(item: Item, data: ByteBuffer) {
        val offset = data.long
        val crc = data.int
        val bytes = data.rest()
        synchronized(item.lock) {
            val out = item.out
            if (!item.incoming || item.state != TransferState.ACTIVE || out == null) return
            val valid = offset == item.done && offset + bytes.size <= item.size &&
                CRC32().apply { update(bytes) }.value.toInt() == crc
            try {
                if (!valid) throw IOException("bad chunk")
                out.write(bytes)
                NativeCore.hashUpdate(item.hash, bytes, 0, bytes.size)
                item.done += bytes.size
            } catch (e: IOException) {
                AppLog.add("transfer failed: ${e.message}")
                stop(item, TransferState.FAILED)
                link?.send(Msg.FILE_CANCEL, payload { writeInt(item.id) })
                return
            }
        }
        link?.send(Msg.FILE_ACK, payload { writeInt(item.id); writeLong(item.done) })
        if (item.done == item.size) finish(item) else changed(false)
    }

    private fun finish(item: Item) {
        val ok: Boolean
        synchronized(item.lock) {
            if (item.hash == 0L) return
            ok = runCatching { item.out?.flush() }.isSuccess && NativeCore.hashFinish(item.hash).contentEquals(item.sha)
            item.hash = 0
        }
        partials.edit().remove(item.sha.hex()).apply()
        if (!ok) runCatching { DocumentsContract.deleteDocument(app.contentResolver, item.uri!!) }
        stop(item, if (ok) TransferState.COMPLETED else TransferState.FAILED)
        link?.send(Msg.FILE_COMPLETE, payload { writeInt(item.id); writeByte(if (ok) 1 else 0) })
    }

    private fun upload(item: Item, offset: Long) {
        try {
            app.contentResolver.openFileDescriptor(item.uri!!, "r")!!.use { pfd ->
                FileInputStream(pfd.fileDescriptor).use { input ->
                    var toSkip = offset
                    val buffer = ByteArray(CHUNK)
                    while (toSkip > 0) {
                        val n = input.read(buffer, 0, minOf(toSkip, CHUNK.toLong()).toInt())
                        if (n < 0) throw IOException("file shrank")
                        toSkip -= n
                    }
                    var position = offset
                    while (position < item.size) {
                        synchronized(item.lock) {
                            val deadline = System.currentTimeMillis() + 30_000
                            while (item.state == TransferState.ACTIVE && position - item.acked >= WINDOW) {
                                val wait = deadline - System.currentTimeMillis()
                                if (wait <= 0) throw IOException("acknowledgement timeout")
                                item.lock.wait(wait)
                            }
                        }
                        if (item.state != TransferState.ACTIVE) return
                        val n = input.read(buffer, 0, minOf(item.size - position, CHUNK.toLong()).toInt())
                        if (n < 0) throw IOException("file shrank")
                        val crc = CRC32().apply { update(buffer, 0, n) }.value.toInt()
                        val sent = link?.send(Msg.FILE_CHUNK, payload { writeInt(item.id); writeLong(position); writeInt(crc); write(buffer, 0, n) })
                        if (sent != true) throw IOException("link closed")
                        position += n
                        item.done = position
                        changed(false)
                    }
                }
            }
        } catch (e: Exception) {
            if (item.state == TransferState.ACTIVE) {
                AppLog.add("upload failed: ${e.message}")
                stop(item, TransferState.FAILED)
                link?.send(Msg.FILE_CANCEL, payload { writeInt(item.id) })
            }
        }
    }
}
