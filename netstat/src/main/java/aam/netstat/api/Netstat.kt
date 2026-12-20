package aam.netstat.api

import aam.netstat.api.Netstat.show
import android.content.Context

public object Netstat {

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

    public fun init(context: Context, configure: NetstatConfig.() -> Unit = {}) {
        appContext = context.applicationContext
        config = NetstatConfig().apply(configure)
        aam.netstat.internal.NetstatDelegateImpl.install()
        isInitialized = true
        NetstatInitializer.onInit()
    }

    public fun logTransaction(request: NetstatRequest, response: NetstatResponse) {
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
    public fun show(context: Context, preset: String? = null) {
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
    public const val EXTRA_PRESET: String = "aam.netstat.extra.PRESET"

    public fun tag(vararg tags: String) {
        currentTags.get()?.addAll(tags) ?: currentTags.set(tags.toMutableList())
    }

    public fun clearTags() {
        currentTags.remove()
    }

    public fun withTags(vararg tags: String, block: () -> Unit) {
        val prev = currentTags.get()?.toMutableList()
        tag(*tags)
        try {
            block()
        } finally {
            if (prev != null) currentTags.set(prev) else currentTags.remove()
        }
    }

    /**
     * Starts reporting a long-lived connection — see [NetstatConnection] for what to call on it.
     *
     * [url] is where it goes, with a scheme: `mqtt://broker.example.com:1883`. Host and path are what
     * the list shows and what "hide this connection's messages" remembers; a URL without
     * `scheme://host` is kept whole as the host. [protocol] names the protocol — `"mqtt"`,
     * `"stomp"` — and becomes the connection's badge; `"websocket"` gets the WebSocket screens, which
 * judge a socket by its upgrade, so report its open as `opened(101, headers)`.
     * [requestHeaders] are redacted by `NetstatConfig.redactHeaders`.
     * The connection carries the tags current on this thread ([tag], [withTags]).
     *
     * Never throws. Before [init], or while capture is paused, it returns a connection that records
     * nothing ([NetstatConnection.isRecording] is false).
     */
    @JvmOverloads
    public fun openConnection(
        url: String,
        protocol: String,
        requestHeaders: Map<String, List<String>> = emptyMap(),
    ): NetstatConnection {
        if (!isInitialized) {
            android.util.Log.w(LOG_TAG, "openConnection($url) before Netstat.init(): not recorded")
            return NetstatConnection(null)
        }
        if (isPaused) return NetstatConnection(null)
        val id = protocol.trim().lowercase().ifEmpty { "unknown" }
        val sink = try {
            NetstatInitializer.openConnection(url, id, requestHeaders, getCurrentTags())
        } catch (e: Exception) {
            android.util.Log.w(LOG_TAG, "openConnection($url) failed; not recorded", e)
            null
        }
        return NetstatConnection(sink)
    }

    private const val LOG_TAG = "Netstat"

    public fun clearAll() {
        check(isInitialized) { "Call Netstat.init() first" }
        NetstatInitializer.clearAll()
    }

    public fun addBodyRenderer(renderer: BodyRenderer) {
        customRenderers.add(renderer)
    }

    internal fun getCurrentTags(): List<String> = currentTags.get()?.toList() ?: emptyList()

    internal fun getCustomRenderers(): List<BodyRenderer> = customRenderers.toList()
}
