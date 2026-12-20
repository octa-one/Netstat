package aam.netstat.api

import android.content.Context
import android.content.Intent
import java.io.IOException

internal object NetstatInitializer {

    private var delegate: NetstatDelegate? = null

    fun install(delegate: NetstatDelegate) {
        this.delegate = delegate
    }

    fun onInit() {
        delegate?.onInit()
    }

    fun logTransaction(request: NetstatRequest, response: NetstatResponse, tags: List<String>) {
        delegate?.logTransaction(request, response, tags)
    }

    fun writeBody(bytes: ByteArray): String {
        return delegate?.writeBody(bytes)
            ?: error("Netstat internal module not initialized")
    }

    fun extractBodyPreview(bytes: ByteArray?): String? {
        return delegate?.extractBodyPreview(bytes)
    }

    fun getLaunchIntent(context: Context): Intent {
        return delegate?.getLaunchIntent(context)
            ?: error("Netstat internal module not initialized")
    }

    fun clearAll() {
        delegate?.clearAll()
    }

    fun openConnection(
        url: String,
        protocol: String,
        requestHeaders: Map<String, List<String>>,
        tags: List<String>,
    ): ConnectionSink? = delegate?.openConnection(url, protocol, requestHeaders, tags)
}

/** A body handed to `fromBody` once stored: cut at `maxBodySize`, and then with its [fullSize]. */
internal class StoredBody(val ref: String?, val size: Long, val preview: String?, val fullSize: Long?)

/** Stores what `maxBodySize` allows of [body]. A disk that refuses it costs the body, not the call. */
internal fun storeBody(body: ByteArray?): StoredBody {
    if (body == null) return StoredBody(null, 0L, null, null)
    val max = Netstat.config.maxBodySize.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
    val kept = if (body.size > max) body.copyOf(max) else body
    val ref = try {
        NetstatInitializer.writeBody(kept)
    } catch (_: IOException) {
        null
    }
    return StoredBody(
        ref = ref,
        size = kept.size.toLong(),
        preview = NetstatInitializer.extractBodyPreview(kept),
        fullSize = body.size.toLong().takeIf { kept.size < body.size },
    )
}

internal interface NetstatDelegate {
    fun onInit()
    fun logTransaction(request: NetstatRequest, response: NetstatResponse, tags: List<String>)
    fun writeBody(bytes: ByteArray): String
    fun extractBodyPreview(bytes: ByteArray?): String?
    fun getLaunchIntent(context: Context): Intent
    fun clearAll()
    fun openConnection(
        url: String,
        protocol: String,
        requestHeaders: Map<String, List<String>>,
        tags: List<String>,
    ): ConnectionSink
}
