package aam.netstat.api

import android.content.Context
import android.content.Intent

object Netstat {

    internal var config = NetstatConfig()
        private set

    @Volatile
    internal var isInitialized = false
        private set

    internal lateinit var appContext: Context
        private set

    private val currentTags = ThreadLocal<MutableList<String>>()
    private val customRenderers = mutableListOf<BodyRenderer>()

    @Volatile
    internal var isPaused = false

    fun init(context: Context, configure: NetstatConfig.() -> Unit = {}) {
        appContext = context.applicationContext
        config = NetstatConfig().apply(configure)
        aam.netstat.internal.NetstatDelegateImpl.install()
        isInitialized = true
        NetstatInitializer.onInit()
    }

    /**
     * Returns a network interceptor that captures requests with full TLS/certificate info.
     * Add via [okhttp3.OkHttpClient.Builder.addNetworkInterceptor].
     *
     * For both TLS info and error capture, use [configureOkHttp] instead.
     */
    fun okhttpInterceptor(): okhttp3.Interceptor {
        check(isInitialized) { "Call Netstat.init() before creating the interceptor" }
        return NetstatInitializer.createInterceptor()
    }

    /**
     * Configures the OkHttpClient builder with both interceptors:
     * - An application interceptor to capture connection errors (DNS, timeout, etc.)
     * - A network interceptor to capture successful responses with TLS/certificate info
     */
    fun configureOkHttp(builder: okhttp3.OkHttpClient.Builder): okhttp3.OkHttpClient.Builder {
        check(isInitialized) { "Call Netstat.init() before configuring OkHttp" }
        return NetstatInitializer.configureOkHttp(builder)
    }

    fun logTransaction(request: NetstatRequest, response: NetstatResponse) {
        check(isInitialized) { "Call Netstat.init() first" }
        if (isPaused) return
        val tags = getCurrentTags()
        NetstatInitializer.logTransaction(request, response, tags)
    }

    fun show(context: Context) {
        check(isInitialized) { "Call Netstat.init() first" }
        val intent = NetstatInitializer.getLaunchIntent(context)
        context.startActivity(intent)
    }

    fun tag(vararg tags: String) {
        currentTags.get()?.addAll(tags) ?: currentTags.set(tags.toMutableList())
    }

    fun clearTags() {
        currentTags.remove()
    }

    fun withTags(vararg tags: String, block: () -> Unit) {
        val prev = currentTags.get()?.toMutableList()
        tag(*tags)
        try {
            block()
        } finally {
            if (prev != null) currentTags.set(prev) else currentTags.remove()
        }
    }

    fun clearAll() {
        check(isInitialized) { "Call Netstat.init() first" }
        NetstatInitializer.clearAll()
    }

    fun wrapWebSocketListener(listener: okhttp3.WebSocketListener): okhttp3.WebSocketListener {
        check(isInitialized) { "Call Netstat.init() first" }
        if (isPaused) return listener
        return NetstatInitializer.wrapWebSocketListener(listener, getCurrentTags())
    }

    fun newWebSocket(
        client: okhttp3.OkHttpClient,
        request: okhttp3.Request,
        listener: okhttp3.WebSocketListener,
    ): okhttp3.WebSocket {
        check(isInitialized) { "Call Netstat.init() first" }
        if (isPaused) return client.newWebSocket(request, listener)
        return NetstatInitializer.newWebSocket(client, request, listener, getCurrentTags())
    }

    fun addBodyRenderer(renderer: BodyRenderer) {
        customRenderers.add(renderer)
    }

    internal fun getCurrentTags(): List<String> = currentTags.get()?.toList() ?: emptyList()

    internal fun getCustomRenderers(): List<BodyRenderer> = customRenderers.toList()
}
