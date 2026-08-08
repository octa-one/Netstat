package aam.netstat.api

import android.content.Context
import android.content.Intent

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
}

internal interface NetstatDelegate {
    fun onInit()
    fun logTransaction(request: NetstatRequest, response: NetstatResponse, tags: List<String>)
    fun writeBody(bytes: ByteArray): String
    fun extractBodyPreview(bytes: ByteArray?): String?
    fun getLaunchIntent(context: Context): Intent
    fun clearAll()
}
