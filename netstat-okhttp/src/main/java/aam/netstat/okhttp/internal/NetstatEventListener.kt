package aam.netstat.okhttp.internal

import aam.netstat.internal.NetstatRuntime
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
 * The listener registers itself when the call starts, not when it is created: a call that is never
 * executed would stay here for good. It leaves at `callEnd`/`callFailed`, or when
 * [NetstatErrorInterceptor] is done with it, whichever is first — a response body the app never
 * closes never ends its call.
 */
internal object CallTimingRegistry {
    private val listeners = ConcurrentHashMap<Call, NetstatEventListener>()

    fun register(call: Call, listener: NetstatEventListener) {
        listeners[call] = listener
    }

    /** Read the current timing for [call] without removing it (removal is the listener's job). */
    fun peek(call: Call): PhaseTimingResult? = listeners[call]?.snapshot()

    /**
     * The listener itself, for a caller that needs its timing after the call has ended: a body read
     * after `execute()` returns ends the call inside that read, and [peek] then finds nothing.
     */
    fun get(call: Call): NetstatEventListener? = listeners[call]

    fun remove(call: Call) {
        listeners.remove(call)
    }
}

/**
 * Records connection-phase timestamps for a single call. Installed via
 * [okhttp3.OkHttpClient.Builder.eventListenerFactory] by `configureOkHttp`; the
 * `okhttpInterceptor()`-only path has no event listener and therefore no per-phase timing
 * (documented behavior). Callbacks for one call arrive in order, but [snapshot] can be read from
 * another thread once the body has been handed to the app, so the fields are volatile.
 */
internal class NetstatEventListener private constructor() : EventListener() {

    @Volatile private var dnsStart = 0L
    @Volatile private var dnsEnd = 0L
    @Volatile private var connectStart = 0L
    @Volatile private var secureStart = 0L
    @Volatile private var secureEnd = 0L
    @Volatile private var connectEnd = 0L
    @Volatile private var reqHeadersStart = 0L
    @Volatile private var respHeadersStart = 0L
    @Volatile private var respBodyStart = 0L
    @Volatile private var respBodyEnd = 0L
    @Volatile private var lastPhase: ConnectionPhase? = null

    /** The tags of the thread that started the call; an enqueued one runs on another. */
    @Volatile var callerTags: List<String> = emptyList()
        private set

    override fun callStart(call: Call) {
        // Runs inside the app's execute() or enqueue(), on its thread.
        callerTags = NetstatRuntime.currentTags()
        CallTimingRegistry.register(call, this)
    }

    /** [System.nanoTime] at the last byte of the response body; 0 until it has been read. */
    val responseBodyEndNanos: Long get() = respBodyEnd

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
        override fun create(call: Call): EventListener = NetstatEventListener()
    }
}
