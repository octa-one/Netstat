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

    fun createErrorInterceptor(): okhttp3.Interceptor {
        return delegate?.createErrorInterceptor()
            ?: error("Netstat internal module not initialized")
    }

    fun configureOkHttp(builder: okhttp3.OkHttpClient.Builder): okhttp3.OkHttpClient.Builder {
        return delegate?.configureOkHttp(builder)
            ?: error("Netstat internal module not initialized")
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

    fun wrapWebSocketListener(listener: okhttp3.WebSocketListener, tags: List<String>): okhttp3.WebSocketListener {
        return delegate?.wrapWebSocketListener(listener, tags)
            ?: error("Netstat internal module not initialized")
    }

    fun newWebSocket(
        client: okhttp3.OkHttpClient,
        request: okhttp3.Request,
        listener: okhttp3.WebSocketListener,
        tags: List<String>,
    ): okhttp3.WebSocket {
        return delegate?.newWebSocket(client, request, listener, tags)
            ?: error("Netstat internal module not initialized")
    }
}

internal interface NetstatDelegate {
    fun onInit()
    fun createInterceptor(): okhttp3.Interceptor
    fun createErrorInterceptor(): okhttp3.Interceptor
    fun configureOkHttp(builder: okhttp3.OkHttpClient.Builder): okhttp3.OkHttpClient.Builder
    fun logTransaction(request: NetstatRequest, response: NetstatResponse, tags: List<String>)
    fun writeBody(bytes: ByteArray): String
    fun extractBodyPreview(bytes: ByteArray?): String?
    fun getLaunchIntent(context: Context): Intent
    fun clearAll()
    fun wrapWebSocketListener(listener: okhttp3.WebSocketListener, tags: List<String>): okhttp3.WebSocketListener
    fun newWebSocket(client: okhttp3.OkHttpClient, request: okhttp3.Request, listener: okhttp3.WebSocketListener, tags: List<String>): okhttp3.WebSocket
}
