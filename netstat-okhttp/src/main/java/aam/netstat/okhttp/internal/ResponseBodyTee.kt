package aam.netstat.okhttp.internal

import aam.netstat.internal.data.body.BodyStorage
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.buffer
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * What a response body left on disk once the app was done with it.
 *
 * [ref] is null when nothing was kept. [size] counts the bytes stored, never more than the cap;
 * [complete] is false when the app stopped before the end of the body, and then [size] holds only
 * what it read. An app that reads exactly `Content-Length` bytes and closes without asking for
 * more has still read all of it, so that counts as complete.
 */
internal class CapturedBody(
    val ref: String?,
    val size: Long,
    val preview: String?,
    val complete: Boolean,
    /** Bytes the app read, cap or no cap: [size] stops at the cap, this does not. */
    val appRead: Long = size,
    /** True when the cap, not the app, is why [size] is short of the body. */
    val truncated: Boolean = false,
    /** How large the body was, when it was cut and that is known. */
    val fullSize: Long? = null,
    /** The body's last bytes, kept past the cap too: a gzip body ends with its [inflatedSize]. */
    val tail: ByteArray = ByteArray(0),
) {
    /**
     * Where the app let go of the body, when it did so before the end: the stored
     * `bodyClosedAt`. A failed read is not the app letting go — that is recorded as the error.
     */
    fun closedAt(error: IOException?): Long? = if (complete || error != null) null else appRead

    /**
     * How large this gzip body is once inflated, as its trailer says: the length modulo 4 GB, little
     * endian. Null when the end was not seen.
     */
    fun inflatedSize(): Long? {
        if (!complete || tail.size < TAIL_BYTES) return null
        return tail.foldRight(0L) { byte, size -> (size shl 8) or (byte.toLong() and 0xFF) }
    }

    companion object {
        /** Length of the size field that ends a gzip stream. */
        const val TAIL_BYTES = 4

        val EMPTY = CapturedBody(ref = null, size = 0L, preview = null, complete = true)
    }
}

/**
 * Copies a response body into a body file *while the app reads it*, instead of reading it up front.
 *
 * Reading the whole body inside the interceptor — what this replaced — held every byte of it in
 * memory (several copies, briefly), ignored `maxBodySize` on the way to disk, made the app wait
 * for the last byte before it saw the first, and timed the call at its headers. The tee holds one
 * read slice at a time, stops copying at the cap, and hands the app the original stream.
 *
 * The capture ends exactly once — at end of stream, when the app closes the body, or when a read
 * throws — and [onEnd] is then called on whichever thread got there, with the failure if there was
 * one. It must only schedule work: it runs inside the app's own `read()` or `close()`.
 *
 * Nothing here may throw into the app. A disk error stops the capture, never the read.
 */
internal class ResponseBodyTee(
    private val bodyStorage: BodyStorage,
    private val maxBytes: Long,
) {

    fun tee(response: Response, onEnd: (CapturedBody, IOException?) -> Unit): Response {
        // A body that cannot have content is often never read or closed by the app — a HEAD, a 204,
        // a 304 revalidation. Waiting for its end would leave the row in progress until the next
        // launch, so it is finished now.
        if (!promisesBody(response)) {
            runCatching { onEnd(CapturedBody.EMPTY, null) }
            return response
        }
        val appender = runCatching { bodyStorage.openAppend(maxBytes) }.getOrNull()
        val body = response.body
        val capture = Capture(appender, body.contentLength(), onEnd)
        val source = object : ForwardingSource(body.source()) {
            override fun read(sink: Buffer, byteCount: Long): Long {
                val read = try {
                    super.read(sink, byteCount)
                } catch (e: IOException) {
                    capture.finish(reachedEnd = false, error = e)
                    throw e
                }
                if (read == -1L) {
                    capture.finish(reachedEnd = true, error = null)
                } else {
                    capture.copy(sink, read)
                }
                return read
            }

            override fun close() {
                capture.finish(reachedEnd = false, error = null)
                super.close()
            }
        }
        return response.newBuilder()
            .body(source.buffer().asResponseBody(body.contentType(), body.contentLength()))
            .build()
    }

    private inner class Capture(
        private val appender: BodyStorage.Appender?,
        private val contentLength: Long,
        private val onEnd: (CapturedBody, IOException?) -> Unit,
    ) {
        private val ended = AtomicBoolean(false)
        private val lock = Any()
        private var capturing = appender != null
        private val slice = Buffer()
        private var appRead = 0L
        private var tail = ByteArray(0)

        /** Copies the [read] bytes just added to the end of [sink], unless the cap is reached. */
        fun copy(sink: Buffer, read: Long) {
            synchronized(lock) {
                appRead += read
                keepTail(sink, read)
                val file = appender
                if (!capturing || ended.get() || file == null) return
                if (file.size >= maxBytes) {
                    // Past the cap there is nothing left to keep — stop paying for the copy.
                    capturing = false
                    return
                }
                try {
                    val wanted = minOf(read, maxBytes - file.size)
                    sink.copyTo(slice, sink.size - read, wanted)
                    val bytes = slice.readByteArray()
                    file.write(bytes, 0, bytes.size)
                } catch (_: Throwable) {
                    slice.clear()
                    capturing = false
                }
            }
        }

        private fun keepTail(sink: Buffer, read: Long) {
            val fresh = minOf(read, CapturedBody.TAIL_BYTES.toLong()).toInt()
            val kept = tail.takeLast(CapturedBody.TAIL_BYTES - fresh)
            tail = ByteArray(kept.size + fresh) { i ->
                if (i < kept.size) kept[i] else sink[sink.size - fresh + (i - kept.size)]
            }
        }

        fun finish(reachedEnd: Boolean, error: IOException?) {
            if (!ended.compareAndSet(false, true)) return
            val captured = synchronized(lock) {
                val complete = reachedEnd || (contentLength >= 0 && appRead >= contentLength)
                val file = appender
                if (file == null) {
                    CapturedBody(null, 0L, null, complete, appRead)
                } else {
                    file.flush()
                    file.close()
                    if (file.size == 0L) {
                        runCatching { bodyStorage.delete(file.ref) }
                        CapturedBody(null, 0L, null, complete, appRead)
                    } else {
                        val truncated = appRead > file.size
                        val fullSize = if (complete) appRead else contentLength.takeIf { it >= 0 }
                        CapturedBody(
                            file.ref, file.size, file.preview(), complete, appRead,
                            truncated, fullSize.takeIf { truncated }, tail,
                        )
                    }
                }
            }
            runCatching { onEnd(captured, error) }
        }
    }

    companion object {
        /**
         * Whether [response] can carry a body at all. OkHttp's own check is internal; this mirrors
         * it: no body for HEAD, 1xx, 204 or 304, and none when the length is declared as zero.
         */
        fun promisesBody(response: Response): Boolean {
            if (response.request.method == "HEAD") return false
            val code = response.code
            if (code in 100..199 || code == 204 || code == 304) return false
            return response.body.contentLength() != 0L
        }
    }
}
