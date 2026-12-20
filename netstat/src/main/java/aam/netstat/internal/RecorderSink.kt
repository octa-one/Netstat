package aam.netstat.internal

import aam.netstat.api.ConnectionSink
import aam.netstat.internal.data.ConnectionRecorder
import aam.netstat.internal.data.TransactionRepository
import android.os.SystemClock

/** The public [aam.netstat.api.NetstatConnection]'s calls, as [ConnectionRecorder] calls. */
internal class RecorderSink(
    private val recorder: ConnectionRecorder,
    private val repository: TransactionRepository,
    private val redactHeaders: Set<String>,
) : ConnectionSink {

    private val startedAt = SystemClock.elapsedRealtime()

    override fun opened(statusCode: Int?, responseHeaders: Map<String, List<String>>) {
        // Taken here, on the caller's thread: the time the connection took to open.
        val durationMs = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(0L)
        val headers = responseHeaders.mapValues { (name, values) ->
            // Copied now, as the request headers are: the write runs later, on the writer.
            if (redactHeaders.any { it.equals(name, ignoreCase = true) }) listOf("**") else values.toList()
        }
        recorder.write { id -> repository.markConnectionOpened(id, statusCode, headers, durationMs) }
    }

    override fun message(sent: Boolean, text: String?, bytes: ByteArray?, label: String?, name: String?) {
        when {
            sent && text != null -> recorder.sent(text, label, name)
            sent && bytes != null -> recorder.sent(bytes, label, name)
            text != null -> recorder.received(text, label, name)
            bytes != null -> recorder.received(bytes, label, name)
        }
    }

    override fun closed(code: Int?, reason: String?) {
        recorder.closed(code = code, reason = reason)
    }

    override fun failed(error: Throwable) {
        // An anonymous or lambda exception class has an empty simple name.
        val type = error.javaClass.simpleName.ifEmpty { error.javaClass.name }
        recorder.failed(type, error.message)
    }
}
