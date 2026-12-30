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
import java.util.Collections
import java.util.WeakHashMap

/**
 * Correlates an OkHttp [Call] with its live [NetstatEventListener] so the interceptors — which
 * see the [Call] via `chain.call()` — can read the captured timing after `chain.proceed()`.
 * The listener registers itself when the call starts and leaves at `callEnd`/`callFailed`.
 *
 * The keys are weak, since a response body the app never closes never ends its call. An interceptor
 * must not remove the entry when it is done: an app interceptor above it may proceed again, and that
 * pass needs the tags and the timing too. A listener must not hold its call, or neither is ever freed.
 */
internal object CallTimingRegistry {
    private val listeners: MutableMap<Call, NetstatEventListener> = Collections.synchronizedMap(WeakHashMap())

    fun register(call: Call, listener: NetstatEventListener) {
        listeners[call] = listener
    }

    /**
     * Hold the result if its timing is needed after the call has ended: a body read after
     * `execute()` returns ends the call inside that read, and it is no longer found here.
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
    @Volatile private var lastPhaseStart = 0L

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
        dnsStart = enter(ConnectionPhase.DNS)
    }

    override fun dnsEnd(call: Call, domainName: String, inetAddressList: List<java.net.InetAddress>) {
        dnsEnd = System.nanoTime()
    }

    override fun connectStart(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy) {
        connectStart = enter(ConnectionPhase.TCP)
    }

    override fun secureConnectStart(call: Call) {
        secureStart = enter(ConnectionPhase.TLS)
    }

    override fun secureConnectEnd(call: Call, handshake: Handshake?) {
        secureEnd = System.nanoTime()
    }

    override fun connectEnd(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy, protocol: Protocol?) {
        connectEnd = System.nanoTime()
    }

    override fun requestHeadersStart(call: Call) {
        reqHeadersStart = enter(ConnectionPhase.REQUEST)
    }

    override fun responseHeadersStart(call: Call) {
        respHeadersStart = enter(ConnectionPhase.TTFB)
    }

    override fun responseBodyStart(call: Call) {
        respBodyStart = enter(ConnectionPhase.TRANSFER)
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

    /**
     * The phases of the pass that started at [since] ([System.nanoTime]), or of the whole call. A
     * second pass on the first one's connection has no DNS or connect of its own, and must not show
     * those of the first.
     */
    fun snapshot(since: Long? = null): PhaseTimingResult {
        fun phase(startNs: Long, endNs: Long): Long? =
            if (startNs != 0L && endNs != 0L && endNs >= startNs && isSince(startNs, since)) (endNs - startNs) / 1_000_000L else null
        return PhaseTimingResult(
            dnsMs = phase(dnsStart, dnsEnd),
            // TCP connect = start → TLS start (secure) or → connectEnd (cleartext).
            tcpMs = when {
                connectStart != 0L && secureStart != 0L -> phase(connectStart, secureStart)
                connectStart != 0L && connectEnd != 0L -> phase(connectStart, connectEnd)
                else -> null
            },
            tlsMs = phase(secureStart, secureEnd),
            ttfbMs = phase(reqHeadersStart, respHeadersStart),
            transferMs = phase(respBodyStart, respBodyEnd),
            lastPhase = lastPhase?.takeIf { isSince(lastPhaseStart, since) },
        )
    }

    /** Compared by difference, as nanoTime has to be: its origin is arbitrary. */
    private fun isSince(ns: Long, since: Long?) = since == null || ns - since >= 0

    private fun enter(phase: ConnectionPhase): Long {
        val now = System.nanoTime()
        lastPhase = phase
        lastPhaseStart = now
        return now
    }

    object Factory : EventListener.Factory {
        override fun create(call: Call): EventListener = NetstatEventListener()
    }
}
