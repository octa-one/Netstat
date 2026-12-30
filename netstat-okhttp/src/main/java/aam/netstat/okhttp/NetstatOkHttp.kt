package aam.netstat.okhttp

import aam.netstat.api.Netstat
import aam.netstat.internal.NetstatRuntime
import aam.netstat.okhttp.NetstatOkHttp.configure
import aam.netstat.okhttp.NetstatOkHttp.interceptor
import aam.netstat.okhttp.NetstatOkHttp.newWebSocket
import aam.netstat.okhttp.internal.NetstatErrorInterceptor
import aam.netstat.okhttp.internal.NetstatEventListener
import aam.netstat.okhttp.internal.NetstatInterceptor
import aam.netstat.okhttp.internal.NetstatMockInterceptor
import aam.netstat.okhttp.internal.NetstatWebSocketListener

/**
 * OkHttp adapter for Netstat. Call [Netstat.init] first, then wire a client with [configure]
 * (interceptors + per-phase timing) or just [interceptor] (no timing).
 *
 * ### Certificate pinning
 *
 * An interceptor cannot reach the [okhttp3.OkHttpClient] it runs on, so the pinning state of a
 * connection is only recorded when the client's [okhttp3.CertificatePinner] is passed in — give
 * [configure] / [interceptor] the same instance you set on the builder. Without it the detail
 * screen shows no pinning card at all rather than claiming the host is unpinned. [newWebSocket]
 * has the client and reads the pinner itself.
 */
public object NetstatOkHttp {

    /**
     * Returns a network interceptor that captures requests with full TLS/certificate info.
     * Add via [okhttp3.OkHttpClient.Builder.addNetworkInterceptor].
     *
     * For error capture and per-phase timing as well, use [configure] instead — this
     * interceptor alone never sees connection failures and records no phase timings.
     *
     * @param certificatePinner the pinner set on the same client, to record pinning state.
     */
    @JvmOverloads
    public fun interceptor(certificatePinner: okhttp3.CertificatePinner? = null): okhttp3.Interceptor {
        checkInitialized()
        return networkInterceptor(certificatePinner)
    }

    /**
     * Returns an application interceptor that captures connection errors (DNS, timeout, etc.).
     * Add via [okhttp3.OkHttpClient.Builder.addInterceptor]. Usually wired by [configure].
     */
    @JvmOverloads
    public fun errorInterceptor(certificatePinner: okhttp3.CertificatePinner? = null): okhttp3.Interceptor {
        checkInitialized()
        return errorInterceptorFor(networkInterceptor(certificatePinner))
    }

    /**
     * Returns an application interceptor that applies the mock rules made in the inspector; it does
     * nothing unless `NetstatConfig.mockingEnabled` is set. Add via
     * [okhttp3.OkHttpClient.Builder.addInterceptor] right after [errorInterceptor], which is what
     * records the calls it answers. Already wired by [configure].
     *
     * It answers in place of everything added after it: those interceptors, and OkHttp's own cookies,
     * cache, redirects and authenticator, do not see a mocked call.
     */
    public fun mockInterceptor(): okhttp3.Interceptor {
        checkInitialized()
        return NetstatMockInterceptor()
    }

    /**
     * Configures the OkHttpClient builder with the full capture pipeline:
     * - An event listener factory for per-phase timing (replaces any previously set one)
     * - An application interceptor to capture connection errors (DNS, timeout, etc.)
     * - An application interceptor that applies the mock rules, if `NetstatConfig.mockingEnabled` is set
     * - A network interceptor to capture successful responses with TLS/certificate info
     *
     * An event listener factory set on the builder *after* this call replaces Netstat's: requests are
     * still recorded, but without phase timings, and `Netstat.tag` / `withTags` then reach only
     * calls run with `execute()`, not `enqueue()`.
     *
     * A mocked call is answered here, so an application interceptor added *after* this call does not see
     * it. One that has to (it decrypts a body, or refreshes a token on a 401) is added before. A mock
     * made from a captured call answers with the body as it came over the network, which is what an
     * interceptor added before expects. If that one proceeds twice, to retry with the new token, each
     * attempt is a request of its own in the list.
     *
     * A request body is captured by writing it once more ahead of the send, so one that is one-shot,
     * duplex or of unknown length is left out of the capture rather than used up.
     *
     * @param certificatePinner the pinner set on the same builder. Pass it to record which pins
     *   covered a host and whether the presented chain matched; omit it and pinning stays
     *   unrecorded (never reported as "not configured").
     */
    @JvmOverloads
    public fun configure(
        builder: okhttp3.OkHttpClient.Builder,
        certificatePinner: okhttp3.CertificatePinner? = null,
    ): okhttp3.OkHttpClient.Builder {
        checkInitialized()
        val networkInterceptor = networkInterceptor(certificatePinner)
        return builder
            .eventListenerFactory(NetstatEventListener.Factory)
            .addInterceptor(errorInterceptorFor(networkInterceptor))
            .addInterceptor(NetstatMockInterceptor())
            .addNetworkInterceptor(networkInterceptor)
    }

    /**
     * Wraps a [okhttp3.WebSocketListener] so Netstat records the connection and received frames.
     * Sent frames are only captured when the socket is created via [newWebSocket].
     *
     * The wrapped listener never sees the client, so the connection is recorded from its first
     * callback on — a handshake that fails before then is not captured, and neither the ping
     * interval nor the pinning state is known. Use [newWebSocket] for the full lifecycle.
     */
    public fun wrapWebSocketListener(listener: okhttp3.WebSocketListener): okhttp3.WebSocketListener {
        checkInitialized()
        if (NetstatRuntime.isPaused) return listener
        return netstatListener(listener, certificatePinner = null)
    }

    /**
     * Opens a WebSocket whose connection, received frames, and sent frames are all recorded.
     *
     * The transaction row exists from this call: it starts as "connecting", becomes "open" on the
     * handshake response, and ends as "closed" or "failed" — a socket that never reaches 101 is
     * recorded as a failure rather than dropped.
     */
    public fun newWebSocket(
        client: okhttp3.OkHttpClient,
        request: okhttp3.Request,
        listener: okhttp3.WebSocketListener,
    ): okhttp3.WebSocket {
        checkInitialized()
        if (NetstatRuntime.isPaused) return client.newWebSocket(request, listener)
        val netstatListener = netstatListener(
            listener,
            certificatePinner = client.certificatePinner,
            recordsSends = true,
        )
        netstatListener.onConnect(request)
        return netstatListener.adopt(client.newWebSocket(request, netstatListener))
    }

    /**
     * A [okhttp3.WebSocket.Factory] over [client] whose sockets are recorded as [newWebSocket]
     * records them — for a library that opens its own sockets through a `WebSocket.Factory` it is
     * handed. Pass this where such a library takes the factory, and its connections appear like the
     * app's own; name their messages with
     * `NetstatConfig.messageLabelers`.
     *
     * Capture is decided per socket, when the library opens it: one opened while capture is paused
     * goes straight to [client].
     */
    public fun webSocketFactory(client: okhttp3.OkHttpClient): okhttp3.WebSocket.Factory {
        checkInitialized()
        return object : okhttp3.WebSocket.Factory {
            override fun newWebSocket(
                request: okhttp3.Request,
                listener: okhttp3.WebSocketListener,
            ): okhttp3.WebSocket = this@NetstatOkHttp.newWebSocket(client, request, listener)
        }
    }

    private fun networkInterceptor(certificatePinner: okhttp3.CertificatePinner?): NetstatInterceptor =
        NetstatInterceptor(
            NetstatRuntime.repository(),
            NetstatRuntime.config(),
            NetstatRuntime.ioScope(),
            NetstatRuntime.notificationManager(),
            NetstatRuntime.bodyStorage(),
            certificatePinner,
        )

    private fun errorInterceptorFor(networkInterceptor: NetstatInterceptor): NetstatErrorInterceptor =
        NetstatErrorInterceptor(
            NetstatRuntime.repository(),
            NetstatRuntime.config(),
            networkInterceptor,
            NetstatRuntime.ioScope(),
            NetstatRuntime.notificationManager(),
            NetstatRuntime.bodyStorage(),
        )

    private fun netstatListener(
        delegate: okhttp3.WebSocketListener,
        certificatePinner: okhttp3.CertificatePinner?,
        recordsSends: Boolean = false,
    ): NetstatWebSocketListener =
        NetstatWebSocketListener(
            NetstatRuntime.repository(),
            NetstatRuntime.ioScope(),
            delegate,
            NetstatRuntime.currentTags(),
            certificatePinner,
            recordsSends,
        )

    private fun checkInitialized() {
        check(NetstatRuntime.isInitialized) { "Call Netstat.init() before using NetstatOkHttp" }
    }
}
