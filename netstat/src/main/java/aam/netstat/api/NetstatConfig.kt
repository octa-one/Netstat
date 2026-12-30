package aam.netstat.api

import android.app.NotificationManager

/**
 * What Netstat captures and how it presents itself, set once in [Netstat.init]:
 *
 * ```
 * Netstat.init(this) {
 *     maxBodySize = 500_000
 *     redactHeaders = setOf("Authorization", "Cookie")
 *     retentionPeriod = RetentionPeriod.ONE_DAY
 *     preset("Failures", "error=true")
 * }
 * ```
 *
 * Every option is a property, set by assignment. The exceptions are built-in [preset]s, which are
 * added one at a time because each one is parsed and checked on its own.
 */
public class NetstatConfig internal constructor() {
    /** Largest body, in bytes, kept per request or response; the rest is cut off and marked so. */
    public var maxBodySize: Long = 250_000L

    /**
     * Roughly how much disk the whole capture may take, in bytes. Past it the oldest finished calls
     * are deleted, with their messages and bodies, until about a fifth of it is free again. A call or
     * connection still running is never deleted, so one very long connection can go over.
     * `Long.MAX_VALUE` turns the limit off; [retentionPeriod] still applies.
     */
    public var maxStorageSize: Long = 100L * 1024 * 1024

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
    public var maxSearchableBodySize: Long = 32 * 1024L

    /**
     * Header names (any case) whose values are stored as `**`, on requests and responses alike, for
     * what an adapter captures and for [Netstat.openConnection]. [Netstat.logTransaction] stores the
     * headers it is given: leave the secret ones out there.
     */
    public var redactHeaders: Set<String> = emptySet()

    /**
     * Query parameters (any case) whose values are stored as `**`: `setOf("access_token", "sig")`.
     * Applies to every captured URL, whichever way it was captured. Not to URLs inside headers
     * (`Location`, `Referer`) — name those headers in [redactHeaders].
     */
    public var redactQueryParams: Set<String> = emptySet()

    /**
     * Fields (any case, at any depth) whose values are stored as `**` in JSON and form bodies, and in
     * the text messages of connections: `setOf("password", "refreshToken")`. An
     * object or array is replaced whole. The app's own traffic is never touched.
     *
     * Multipart bodies, binary messages and JSON packed into a string inside JSON are not searched.
     */
    public var redactBodyFields: Set<String> = emptySet()

    /** How long captured traffic is kept before it is deleted at startup. */
    public var retentionPeriod: RetentionPeriod = RetentionPeriod.ONE_DAY

    /** Whether the capture-status notification (counts, Pause · Clear · Open) is posted. */
    public var showNotification: Boolean = true

    /** Importance of the notification channel; Android only honours it when the channel is created. */
    public var notificationImportance: Int = NotificationManager.IMPORTANCE_LOW

    /**
     * Quiet mode: the status notification stays hidden until something fails, and each failing call
     * (a status of 400 and up, or no response at all) is announced in a notification of its own —
     * `500 · POST /api/v2/checkout`. Needs [showNotification].
     */
    public var errorOnlyNotification: Boolean = false

    /** Requests whose path matches any of these are not captured. */
    public var skipPaths: List<Regex> = emptyList()

    /** Requests whose host matches any of these are not captured. */
    public var skipDomains: List<Regex> = emptyList()

    /** Tags applied to captured calls by rule, alongside the ones set with [Netstat.tag]. */
    public var tagRules: List<TagRule> = emptyList()

    /**
     * Name the messages of protocols Netstat does not know — STOMP, socket.io, Phoenix channels —
     * as they are stored. Asked in order, before Netstat's own graphql-ws labelling; the first that
     * returns a label for a message wins. See [MessageLabeler].
     */
    public var messageLabelers: List<MessageLabeler> = emptyList()

    /**
     * Whether the inspector may change traffic, not only show it: rules made on the device that answer
     * a call themselves, fail it or hold it back. Off by default. Leave it off in any build that
     * reaches users: the rules are kept between launches.
     *
     * Applies to the calls of clients set up with an adapter's `configure`.
     */
    public var mockingEnabled: Boolean = false

    /** The built-in presets, added with [preset]; read by the list screen. */
    internal var presets: List<NetstatPreset> = emptyList()
        private set

    /**
     * Adds a built-in preset — a filter view the app ships with ("checkout 5xx", "anything slower
     * than a second"), available from the first launch instead of having to be rebuilt by hand on
     * every device. Read-only in the UI: it can be applied and shared, not edited or deleted, and it
     * is listed apart from the presets the user saved.
     *
     * [filter] is the preset string form the Share sheet produces:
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
    public fun preset(name: String, filter: String) {
        presets = presets + NetstatPreset(name, filter)
    }
}

/** One app-supplied filter preset: a display [name] and the preset string it stands for. */
internal class NetstatPreset(val name: String, val filter: String)
