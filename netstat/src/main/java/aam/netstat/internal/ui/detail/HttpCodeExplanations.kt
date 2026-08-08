package aam.netstat.internal.ui.detail

/**
 * One-line, human-readable meaning for HTTP status codes, companion to [ErrorExplanations]
 * which covers connection failures. Shown under the Status cell on the detail screen for every
 * code except plain 200. Unknown codes fall back to their class (1xx–5xx).
 */
internal object HttpCodeExplanations {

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
        408 -> "The server timed out waiting for the request"
        409 -> "The request conflicts with the server's current state"
        410 -> "The resource was permanently removed"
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
}
