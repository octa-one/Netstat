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

    fun okhttpInterceptor(): okhttp3.Interceptor {
        check(isInitialized) { "Call Netstat.init() before creating the interceptor" }
        return NetstatInitializer.createInterceptor()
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

    fun addBodyRenderer(renderer: BodyRenderer) {
        customRenderers.add(renderer)
    }

    internal fun getCurrentTags(): List<String> = currentTags.get()?.toList() ?: emptyList()

    internal fun getCustomRenderers(): List<BodyRenderer> = customRenderers.toList()
}
