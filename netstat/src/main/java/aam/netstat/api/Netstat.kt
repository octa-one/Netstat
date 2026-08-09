package aam.netstat.api

import aam.netstat.api.Netstat.show
import android.content.Context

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

    fun logTransaction(request: NetstatRequest, response: NetstatResponse) {
        check(isInitialized) { "Call Netstat.init() first" }
        if (isPaused) return
        val tags = getCurrentTags()
        NetstatInitializer.logTransaction(request, response, tags)
    }

    /**
     * Opens the inspector.
     *
     * [preset] takes a filter preset string — the `netstat:1;method=POST;status=5xx` form the Share
     * sheet produces — and opens the list already filtered by it. The filter is applied and nothing
     * else: it is not saved as a preset and no sheet is opened over the list. Undo sits on the
     * confirmation snackbar, and a string that cannot be read leaves the list alone and says so.
     */
    @JvmOverloads
    fun show(context: Context, preset: String? = null) {
        check(isInitialized) { "Call Netstat.init() first" }
        val intent = NetstatInitializer.getLaunchIntent(context)
        preset?.takeIf { it.isNotBlank() }?.let { intent.putExtra(EXTRA_PRESET, it) }
        context.startActivity(intent)
    }

    /**
     * Intent extra [show] puts the preset string in. Exposed so a host app that builds the launch
     * intent itself — a dev-menu entry, its own deep link — can carry one too. The inspector's
     * activity is not exported, so this is an in-process handoff; there is no way in from `adb`.
     */
    const val EXTRA_PRESET = "aam.netstat.extra.PRESET"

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
