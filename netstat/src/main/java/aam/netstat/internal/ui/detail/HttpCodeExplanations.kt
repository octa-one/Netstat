package aam.netstat.internal.ui.detail

import aam.netstat.internal.ui.common.httpReasonPhrase
import aam.netstat.internal.ui.detail.HttpCodeExplanations.explanation
import aam.netstat.internal.ui.detail.HttpCodeExplanations.summary

/**
 * Human-readable meaning for HTTP status codes, companion to [ErrorExplanations] which covers
 * connection failures. [summary] is the one-liner; [explanation] is the longer copy behind the
 * status sheet (design 1s). Unknown codes fall back to their class (1xx–5xx).
 */
internal object HttpCodeExplanations {

    /**
     * Per-code copy for the status sheet. [description] and [causes] may contain `backticked`
     * runs — the sheet renders those in the mono family (header / field names).
     */
    internal data class Explanation(
        val description: String,
        val causes: List<String>,
        /** Response header names worth surfacing for this code; matched case-insensitively. */
        val relatedHeaders: List<String> = emptyList(),
    )

    fun summary(code: Int): String = when (code) {
        100 -> "Interim response — the server is ready for the request body"
        101 -> "The server is switching protocols (e.g. to WebSocket)"
        103 -> "Early hints — preload resources while the response is prepared"

        200 -> "The request succeeded"
        201 -> "The request succeeded and a new resource was created"
        202 -> "The request was accepted for asynchronous processing"
        204 -> "The request succeeded with no content to return"
        205 -> "The request succeeded — the client should reset its view"
        206 -> "The server returned part of the resource (range request)"

        300 -> "Multiple representations exist — the client should pick one"
        301 -> "The resource moved permanently to a new URL"
        302 -> "The resource is temporarily at a different URL"
        303 -> "The response is at a different URL (see other)"
        304 -> "Not modified — the cached copy is still valid"
        307 -> "Temporary redirect that keeps the original method"
        308 -> "Permanent redirect that keeps the original method"

        400 -> "The server rejected the request as malformed"
        401 -> "Authentication is required or the credentials are invalid"
        403 -> "The server understood the request but refuses to authorize it"
        404 -> "The requested resource does not exist on the server"
        405 -> "This HTTP method is not allowed for the endpoint"
        407 -> "A proxy on the route requires authentication first"
        408 -> "The server timed out waiting for the request"
        409 -> "The request conflicts with the server's current state"
        410 -> "The resource was permanently removed"
        413 -> "The request body is larger than the server accepts"
        415 -> "The server does not support the request's media type"
        418 -> "I'm a teapot — the server refuses to brew coffee"
        422 -> "The server could not process the request content"
        429 -> "The client sent too many requests"

        500 -> "The server hit an unexpected error"
        501 -> "The server does not support this functionality"
        502 -> "An upstream server sent the gateway an invalid response"
        503 -> "The server is temporarily unable to handle requests"
        504 -> "An upstream server did not respond to the gateway in time"

        in 100..199 -> "Informational interim response"
        in 200..299 -> "The request succeeded"
        in 300..399 -> "The server redirected the request"
        in 400..499 -> "The server rejected the request (client error)"
        else -> "The server failed to fulfill the request (server error)"
    }

    /** The chip above the reason phrase in the status sheet: "CLIENT ERROR", "REDIRECT", … */
    fun statusClass(code: Int): String = when (code) {
        in 100..199 -> "INFORMATIONAL"
        in 200..299 -> "SUCCESS"
        in 300..399 -> "REDIRECT"
        in 400..499 -> "CLIENT ERROR"
        else -> "SERVER ERROR"
    }

    /**
     * Standard reason phrase for [code], extending the shared [httpReasonPhrase] with the codes
     * it does not carry yet. Empty when the code has no registered phrase.
     */
    fun reasonPhrase(code: Int): String = httpReasonPhrase(code).ifEmpty { extraPhrases[code].orEmpty() }

    fun explanation(code: Int): Explanation =
        explanations[code] ?: Explanation("${summary(code)}.", classCauses(code))

    /** Reason phrases missing from `ui/common/HttpFormat.httpReasonPhrase`. */
    private val extraPhrases = mapOf(
        100 to "Continue",
        101 to "Switching Protocols",
        103 to "Early Hints",
        205 to "Reset Content",
        300 to "Multiple Choices",
        305 to "Use Proxy",
        402 to "Payment Required",
        406 to "Not Acceptable",
        407 to "Proxy Authentication Required",
        411 to "Length Required",
        412 to "Precondition Failed",
        413 to "Content Too Large",
        414 to "URI Too Long",
        415 to "Unsupported Media Type",
        416 to "Range Not Satisfiable",
        417 to "Expectation Failed",
        418 to "I'm a Teapot",
        421 to "Misdirected Request",
        423 to "Locked",
        424 to "Failed Dependency",
        426 to "Upgrade Required",
        428 to "Precondition Required",
        431 to "Request Header Fields Too Large",
        451 to "Unavailable For Legal Reasons",
        505 to "HTTP Version Not Supported",
        507 to "Insufficient Storage",
        511 to "Network Authentication Required",
    )

    private fun classCauses(code: Int): List<String> = when (code) {
        in 100..199 -> listOf("The server is reporting progress — the final response has not arrived yet.")
        in 300..399 -> listOf(
            "The server answered with a different location for the resource — follow `Location`.",
            "A redirect loop or a client that does not follow redirects leaves the call here.",
        )
        in 400..499 -> listOf(
            "The request itself is the problem — method, path, headers or body.",
            "Retrying the identical request will produce the identical response.",
        )
        in 500..599 -> listOf(
            "The failure is on the server side; the same request may succeed later.",
            "Check the server logs for the request id carried by this response.",
        )
        // A success has nothing to explain, and the sheet leaves the section out.
        else -> emptyList()
    }

    private val explanations: Map<Int, Explanation> = mapOf(
        201 to Explanation(
            "The request created a new resource. Its address is in the `Location` header, and the body usually carries the created representation.",
            listOf(
                "A POST that creates a record answers 201 rather than 200 — treat both as success.",
                "An empty body with 201 is legal; read `Location` instead of parsing the body.",
            ),
            listOf("location", "etag"),
        ),
        204 to Explanation(
            "The request succeeded and the server deliberately sent no body. A 204 must not carry content, so there is nothing to render or parse.",
            listOf(
                "DELETE and PUT endpoints commonly answer 204 on success.",
                "A client that always parses the body as JSON will throw here — check for 204 first.",
                "`Content-Length` is 0 (or absent); a body-length mismatch would be a server bug.",
            ),
            listOf("content-length", "date"),
        ),
        206 to Explanation(
            "The server returned only the requested byte range. `Content-Range` states which slice of the resource this is.",
            listOf(
                "The request carried a `Range` header — resumable downloads and media players send one.",
                "The client must stitch ranges together; a single 206 is not the whole resource.",
            ),
            listOf("content-range", "accept-ranges", "content-length"),
        ),
        301 to Explanation(
            "The resource has a new permanent address, given in the `Location` header. Clients and caches are expected to use that address from now on.",
            listOf(
                "http → https or apex → www upgrades are usually served as 301.",
                "Older clients rewrite POST to GET when following a 301 — use 308 to preserve the method.",
                "The redirect is cacheable, so a stale 301 can outlive the server change that caused it.",
            ),
            listOf("location", "cache-control"),
        ),
        302 to Explanation(
            "The resource is temporarily served from the URL in the `Location` header. The original address stays authoritative.",
            listOf(
                "Login and consent flows bounce through 302 redirects.",
                "Most clients rewrite the method to GET when following 302 — 307 preserves it.",
            ),
            listOf("location", "set-cookie"),
        ),
        304 to Explanation(
            "The cached copy is still current, so the server sent headers only. The client should reuse the body it already has.",
            listOf(
                "The request carried `If-None-Match` or `If-Modified-Since` and the validator still matches.",
                "A 304 never has a body — an empty response here is correct, not a truncation.",
            ),
            listOf("etag", "last-modified", "cache-control", "expires"),
        ),
        307 to Explanation(
            "A temporary redirect that preserves the method and the body. The target is in the `Location` header.",
            listOf(
                "Used where a 302 would wrongly turn a POST into a GET.",
                "The client must re-send the body to the new location.",
            ),
            listOf("location"),
        ),
        308 to Explanation(
            "A permanent redirect that preserves the method and the body — the 301 that does not rewrite POST to GET.",
            listOf(
                "The new address in `Location` should be adopted permanently.",
                "The redirect is cacheable; clear the cache after changing it server-side.",
            ),
            listOf("location", "cache-control"),
        ),
        400 to Explanation(
            "The server could not parse or accept the request as written — malformed syntax, an invalid parameter or a body that does not match the declared `Content-Type`.",
            listOf(
                "A required query parameter or body field is missing or has the wrong type.",
                "The body was serialized differently from what `Content-Type` promises.",
                "The response body usually names the offending field — check it before retrying.",
            ),
            listOf("content-type", "x-request-id"),
        ),
        401 to Explanation(
            "The request was not authenticated. The server states the accepted scheme in the `WWW-Authenticate` header; retrying without new credentials will fail the same way.",
            listOf(
                "The access token expired — refresh it and retry once.",
                "The `Authorization` header never left the client (interceptor order, or it was stripped on redirect).",
                "The token is valid but for a different environment or audience.",
            ),
            listOf("www-authenticate", "x-request-id"),
        ),
        403 to Explanation(
            "The server understood who the caller is and still refuses. Unlike 401 this is an authorization decision, so re-authenticating does not help.",
            listOf(
                "The account lacks the scope, role or plan the endpoint requires.",
                "Region, IP or referrer restrictions block the caller.",
                "A WAF or bot filter rejected the request before the application saw it.",
            ),
            listOf("x-request-id", "cf-ray"),
        ),
        404 to Explanation(
            "The server has no resource at this path. The route may never have existed, or the identifier in the URL may point at something deleted.",
            listOf(
                "A typo or an unresolved path template (`/users/{id}` sent literally).",
                "The record was deleted or belongs to another tenant, which many APIs mask as 404.",
                "The client is pointed at the wrong base URL or API version.",
            ),
            listOf("content-type", "x-request-id"),
        ),
        405 to Explanation(
            "The path exists but not for this method. The `Allow` header lists the methods the endpoint does accept.",
            listOf(
                "A POST sent to a read-only collection, or a PUT where the API expects PATCH.",
                "A redirect rewrote the method (302 turns POST into GET).",
            ),
            listOf("allow"),
        ),
        407 to Explanation(
            "A proxy between the device and the host refused the request until the client authenticates with the proxy itself — not with the API. The proxy states its scheme in the `Proxy-Authenticate` header.",
            listOf(
                "The device sits behind a corporate Wi-Fi or VPN that routes traffic through an authenticating proxy.",
                "The client never sends a `Proxy-Authorization` header — most HTTP clients do not add one by default.",
                "Cached proxy credentials expired, so requests that worked a minute ago start failing together.",
            ),
            listOf("proxy-authenticate", "via", "proxy-connection"),
        ),
        408 to Explanation(
            "The server gave up waiting for the request to arrive in full and closed the connection.",
            listOf(
                "A slow or stalled upload on a poor mobile link.",
                "A streamed body whose producer paused longer than the server's read timeout.",
                "An idle pooled connection the server had already decided to reap.",
            ),
            listOf("connection", "retry-after"),
        ),
        409 to Explanation(
            "The request collides with the current state of the resource — a duplicate, or an edit based on a version the server has since moved past.",
            listOf(
                "Creating a record whose unique key already exists.",
                "An optimistic-concurrency check failed: the `If-Match` / ETag no longer matches.",
                "Two clients wrote the same resource concurrently.",
            ),
            listOf("etag", "location"),
        ),
        410 to Explanation(
            "The resource existed and was intentionally removed for good. Unlike 404, the server is asserting the removal is permanent.",
            listOf(
                "A deprecated API version was switched off.",
                "User-deleted content the server keeps a tombstone for.",
            ),
            listOf("link", "sunset"),
        ),
        413 to Explanation(
            "The request body exceeds the limit the server (or a proxy in front of it) accepts.",
            listOf(
                "An upload above the endpoint's size cap — compress or chunk it.",
                "A reverse proxy's own body limit is lower than the application's.",
            ),
            listOf("content-length", "retry-after"),
        ),
        415 to Explanation(
            "The server refuses the body's media type. The `Accept` header of the response lists what it would take instead.",
            listOf(
                "`Content-Type` is missing, so the server assumed a default it cannot parse.",
                "A charset or a `+json` suffix the endpoint does not recognise.",
                "A multipart upload sent without a boundary parameter.",
            ),
            listOf("accept", "accept-encoding", "content-type"),
        ),
        422 to Explanation(
            "The request was well-formed but semantically wrong — the server parsed the body and rejected its contents. The response usually enumerates the invalid fields.",
            listOf(
                "Validation failed on one or more fields (format, range, required-if rules).",
                "A referenced id is syntactically valid but points at nothing.",
            ),
            listOf("content-type", "x-request-id"),
        ),
        429 to Explanation(
            "The caller exceeded a rate limit. `Retry-After` — and often `X-RateLimit-Reset` — say when the next request may go out.",
            listOf(
                "A burst of parallel requests from one client or one token.",
                "A retry loop without backoff turning one failure into many.",
                "The limit is shared per API key, so another instance may be consuming it.",
            ),
            listOf("retry-after", "x-ratelimit-limit", "x-ratelimit-remaining", "x-ratelimit-reset"),
        ),
        500 to Explanation(
            "The server hit an unhandled error while processing an otherwise valid request. Nothing in the request can be corrected client-side.",
            listOf(
                "An unhandled exception in the endpoint — the server logs carry the stack trace.",
                "A dependency (database, cache, queue) the endpoint needs is failing.",
                "Retry with backoff; an immediate retry usually reproduces it.",
            ),
            listOf("x-request-id", "content-type"),
        ),
        501 to Explanation(
            "The server does not implement this functionality at all — typically an unknown method, not a broken request.",
            listOf(
                "A method such as PATCH or PROPFIND the server never implemented.",
                "A feature gated off in this deployment or environment.",
            ),
            listOf("allow"),
        ),
        502 to Explanation(
            "A gateway or proxy reached the upstream server and got an invalid or truncated response back.",
            listOf(
                "The upstream process crashed or restarted mid-response.",
                "The upstream and the gateway disagree on protocol or keep-alive handling.",
                "A deploy is rolling and some instances are not serving yet.",
            ),
            listOf("via", "server", "retry-after"),
        ),
        503 to Explanation(
            "The server is up but deliberately not serving right now — overload, maintenance or a shed-load policy. `Retry-After` states when to come back.",
            listOf(
                "A maintenance window or a health check that marked the instance out of rotation.",
                "Load shedding under a traffic spike.",
                "Honour `Retry-After` instead of retrying immediately, or the outage lengthens.",
            ),
            listOf("retry-after", "via", "server"),
        ),
        504 to Explanation(
            "A gateway gave up waiting for the upstream server to answer. The request may still be running — and may still have taken effect — behind the gateway.",
            listOf(
                "An upstream query slower than the gateway's timeout.",
                "A non-idempotent request may have completed server-side despite the timeout — check before retrying.",
                "The upstream is saturated and queueing requests.",
            ),
            listOf("via", "server", "retry-after"),
        ),
    )
}
