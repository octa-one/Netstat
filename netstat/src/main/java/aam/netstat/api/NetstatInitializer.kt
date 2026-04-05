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

    fun createInterceptor(): okhttp3.Interceptor {
        return delegate?.createInterceptor()
            ?: error("Netstat internal module not initialized")
    }

    fun logTransaction(request: NetstatRequest, response: NetstatResponse, tags: List<String>) {
        delegate?.logTransaction(request, response, tags)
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
    fun createInterceptor(): okhttp3.Interceptor
    fun logTransaction(request: NetstatRequest, response: NetstatResponse, tags: List<String>)
    fun getLaunchIntent(context: Context): Intent
    fun clearAll()
}
