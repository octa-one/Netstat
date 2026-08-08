package aam.netstat.okhttp.internal

import aam.netstat.internal.data.PhaseTimingResult
import aam.netstat.internal.data.db.ConnectionPhase
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.Handshake
import okhttp3.Protocol
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.ConcurrentHashMap

/**
 * Correlates an OkHttp [Call] with its live [NetstatEventListener] so the interceptors — which
 * see the [Call] via `chain.call()` — can read the captured timing after `chain.proceed()`.
 * The listener registers itself on creation and removes itself on `callEnd`/`callFailed`, so the
 * map never leaks even for skipped or paused calls.
 */
internal object CallTimingRegistry {
    private val listeners = ConcurrentHashMap<Call, NetstatEventListener>()

    fun register(call: Call, listener: NetstatEventListener) {
        listeners[call] = listener
    }

    /** Read the current timing for [call] without removing it (removal is the listener's job). */
    fun peek(call: Call): PhaseTimingResult? = listeners[call]?.snapshot()

    fun remove(call: Call) {
        listeners.remove(call)
    }
}

/**
 * Records connection-phase timestamps for a single call. Installed via
 * [okhttp3.OkHttpClient.Builder.eventListenerFactory] by `configureOkHttp`; the
 * `okhttpInterceptor()`-only path has no event listener and therefore no per-phase timing
 * (documented behavior). All callbacks for one call run on the same thread, so plain fields
 * (no synchronization) are sufficient; [snapshot] is read from an interceptor on that same thread.
 */
internal class NetstatEventListener private constructor() : EventListener() {

    private var dnsStart = 0L
    private var dnsEnd = 0L
    private var connectStart = 0L
    private var secureStart = 0L
    private var secureEnd = 0L
    private var connectEnd = 0L
    private var reqHeadersStart = 0L
    private var respHeadersStart = 0L
    private var respBodyStart = 0L
    private var respBodyEnd = 0L
    private var lastPhase: ConnectionPhase? = null

    override fun dnsStart(call: Call, domainName: String) {
        dnsStart = System.nanoTime(); lastPhase = ConnectionPhase.DNS
    }

    override fun dnsEnd(call: Call, domainName: String, inetAddressList: List<java.net.InetAddress>) {
        dnsEnd = System.nanoTime()
    }

    override fun connectStart(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy) {
        connectStart = System.nanoTime(); lastPhase = ConnectionPhase.TCP
    }

    override fun secureConnectStart(call: Call) {
        secureStart = System.nanoTime(); lastPhase = ConnectionPhase.TLS
    }

    override fun secureConnectEnd(call: Call, handshake: Handshake?) {
        secureEnd = System.nanoTime()
    }

    override fun connectEnd(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy, protocol: Protocol?) {
        connectEnd = System.nanoTime()
    }

    override fun requestHeadersStart(call: Call) {
        reqHeadersStart = System.nanoTime(); lastPhase = ConnectionPhase.REQUEST
    }

    override fun responseHeadersStart(call: Call) {
        respHeadersStart = System.nanoTime(); lastPhase = ConnectionPhase.TTFB
    }

    override fun responseBodyStart(call: Call) {
        respBodyStart = System.nanoTime(); lastPhase = ConnectionPhase.TRANSFER
    }

    override fun responseBodyEnd(call: Call, byteCount: Long) {
        respBodyEnd = System.nanoTime()
    }

    override fun callEnd(call: Call) {
        CallTimingRegistry.remove(call)
    }

    override fun callFailed(call: Call, ioe: IOException) {
        CallTimingRegistry.remove(call)
    }

    fun snapshot(): PhaseTimingResult = PhaseTimingResult(
        dnsMs = delta(dnsStart, dnsEnd),
        // TCP connect = start → TLS start (secure) or → connectEnd (cleartext).
        tcpMs = when {
            connectStart != 0L && secureStart != 0L -> delta(connectStart, secureStart)
            connectStart != 0L && connectEnd != 0L -> delta(connectStart, connectEnd)
            else -> null
        },
        tlsMs = delta(secureStart, secureEnd),
        ttfbMs = delta(reqHeadersStart, respHeadersStart),
        transferMs = delta(respBodyStart, respBodyEnd),
        lastPhase = lastPhase,
    )

    private fun delta(startNs: Long, endNs: Long): Long? =
        if (startNs != 0L && endNs != 0L && endNs >= startNs) (endNs - startNs) / 1_000_000L else null

    object Factory : EventListener.Factory {
        override fun create(call: Call): EventListener =
            NetstatEventListener().also { CallTimingRegistry.register(call, it) }
    }
}
