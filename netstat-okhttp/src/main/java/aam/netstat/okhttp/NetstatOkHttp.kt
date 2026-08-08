package aam.netstat.okhttp

import aam.netstat.api.Netstat
import aam.netstat.internal.NetstatRuntime
import aam.netstat.okhttp.internal.NetstatErrorInterceptor
import aam.netstat.okhttp.internal.NetstatEventListener
import aam.netstat.okhttp.internal.NetstatInterceptor
import aam.netstat.okhttp.internal.NetstatWebSocket
import aam.netstat.okhttp.internal.NetstatWebSocketListener

/**
 * OkHttp adapter for Netstat. Call [Netstat.init] first, then wire a client with [configure]
 * (interceptors + per-phase timing) or just [interceptor] (no timing).
 */
object NetstatOkHttp {

    /**
     * Returns a network interceptor that captures requests with full TLS/certificate info.
     * Add via [okhttp3.OkHttpClient.Builder.addNetworkInterceptor].
     *
     * For error capture and per-phase timing as well, use [configure] instead — this
     * interceptor alone never sees connection failures and records no phase timings.
     */
    fun interceptor(): okhttp3.Interceptor {
        checkInitialized()
        return networkInterceptor()
    }

    /**
     * Returns an application interceptor that captures connection errors (DNS, timeout, etc.).
     * Add via [okhttp3.OkHttpClient.Builder.addInterceptor]. Usually wired by [configure].
     */
    fun errorInterceptor(): okhttp3.Interceptor {
        checkInitialized()
        return NetstatErrorInterceptor(
            NetstatRuntime.repository(),
            NetstatRuntime.config(),
            networkInterceptor(),
            NetstatRuntime.ioScope(),
            NetstatRuntime.notificationManager(),
            NetstatRuntime.bodyStorage(),
        )
    }

    /**
     * Configures the OkHttpClient builder with the full capture pipeline:
     * - An event listener factory for per-phase timing (replaces any previously set one)
     * - An application interceptor to capture connection errors (DNS, timeout, etc.)
     * - A network interceptor to capture successful responses with TLS/certificate info
     */
    fun configure(builder: okhttp3.OkHttpClient.Builder): okhttp3.OkHttpClient.Builder {
        checkInitialized()
        return builder
            .eventListenerFactory(NetstatEventListener.Factory)
            .addInterceptor(errorInterceptor())
            .addNetworkInterceptor(interceptor())
    }

    /**
     * Wraps a [okhttp3.WebSocketListener] so Netstat records the connection and received frames.
     * Sent frames are only captured when the socket is created via [newWebSocket].
     */
    fun wrapWebSocketListener(listener: okhttp3.WebSocketListener): okhttp3.WebSocketListener {
        checkInitialized()
        if (NetstatRuntime.isPaused) return listener
        return netstatListener(listener)
    }

    /**
     * Opens a WebSocket whose connection, received frames, and sent frames are all recorded.
     */
    fun newWebSocket(
        client: okhttp3.OkHttpClient,
        request: okhttp3.Request,
        listener: okhttp3.WebSocketListener,
    ): okhttp3.WebSocket {
        checkInitialized()
        if (NetstatRuntime.isPaused) return client.newWebSocket(request, listener)
        val netstatListener = netstatListener(listener)
        val webSocket = client.newWebSocket(request, netstatListener)
        return NetstatWebSocket(webSocket, netstatListener)
    }

    private fun networkInterceptor(): NetstatInterceptor = NetstatInterceptor(
        NetstatRuntime.repository(),
        NetstatRuntime.config(),
        NetstatRuntime.ioScope(),
        NetstatRuntime.notificationManager(),
        NetstatRuntime.bodyStorage(),
    )

    private fun netstatListener(delegate: okhttp3.WebSocketListener): NetstatWebSocketListener =
        NetstatWebSocketListener(
            NetstatRuntime.repository(),
            NetstatRuntime.bodyStorage(),
            NetstatRuntime.ioScope(),
            delegate,
            NetstatRuntime.currentTags(),
        )

    private fun checkInitialized() {
        check(NetstatRuntime.isInitialized) { "Call Netstat.init() before using NetstatOkHttp" }
    }
}
