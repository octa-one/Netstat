package aam.netstat.api

import android.app.NotificationManager

class NetstatConfig {
    var maxBodySize: Long = 250_000L

    /**
     * Largest body that the transaction list's free-text search will look inside.
     *
     * A match is only worth showing when it distinguishes: in a 10 MB feed almost any substring
     * occurs, so hits from one say little beyond "this response was large". Bodies at or under this
     * are searched **whole**; bodies above it are not searched from the list at all, and the search
     * screen says how many were left out — open one and use the body search, which handles any size.
     *
     * Set it to what your own payloads look like: an auth response, an error envelope or a single
     * entity is what "which request carried this value" is usually about, and those are small.
     * `0` turns list-level body search off entirely, leaving URL, method and headers.
     */
    var maxSearchableBodySize: Long = 32 * 1024L
    var redactHeaders: Set<String> = emptySet()
    var retentionPeriod: RetentionPeriod = RetentionPeriod.ONE_DAY
    var showNotification: Boolean = true
    var notificationImportance: Int = NotificationManager.IMPORTANCE_LOW
    var errorOnlyNotification: Boolean = false
    var skipPaths: List<Regex> = emptyList()
    var skipDomains: List<Regex> = emptyList()
    var tagRules: List<TagRule> = emptyList()

    /**
     * Filter presets the app ships with — the views its own developers keep coming back to
     * ("checkout 5xx", "anything slower than a second"), available from the first launch instead of
     * having to be rebuilt by hand on every device.
     *
     * They live in code, so the inspector treats them as read-only: they can be applied and shared
     * but not edited or deleted from the sheet, and they sit apart from the ones the user saved.
     */
    var presets: List<NetstatPreset> = emptyList()

    fun maxBodySize(size: Long) { maxBodySize = size }
    fun maxSearchableBodySize(size: Long) { maxSearchableBodySize = size }
    fun redactHeaders(vararg headers: String) { redactHeaders = headers.toSet() }
    fun retention(period: RetentionPeriod) { retentionPeriod = period }
    fun showNotification(show: Boolean) { showNotification = show }
    fun notificationImportance(importance: Int) { notificationImportance = importance }
    fun errorOnlyNotification(errorOnly: Boolean) { errorOnlyNotification = errorOnly }
    fun skipPaths(vararg patterns: Regex) { skipPaths = patterns.toList() }
    fun skipDomains(vararg patterns: Regex) { skipDomains = patterns.toList() }
    fun addTagRule(rule: TagRule) { tagRules = tagRules + rule }

    /**
     * Adds a built-in preset. [filter] is the preset string form the Share sheet produces:
     *
     * ```
     * preset("Checkout errors", "method=POST;status=4xx,5xx;path=/checkout")
     * preset("Slow calls", "dur>1s")
     * ```
     *
     * The `netstat:1;` header those strings carry when they are shared may be left off here — it is
     * there so a string pasted into a chat is recognisable as one, which a config file does not
     * need. A clause that cannot be read is skipped and logged rather than thrown: a typo in a
     * debug tool's config should cost you a preset, not the app's startup.
     */
    fun preset(name: String, filter: String) {
        presets = presets + NetstatPreset(name, filter)
    }
}

/** One app-supplied filter preset: a display [name] and the preset string it stands for. */
data class NetstatPreset(val name: String, val filter: String)
