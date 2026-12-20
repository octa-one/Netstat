package aam.netstat.okhttp.internal

/**
 * The row the application interceptor opened for this call, and when it started — in
 * [System.nanoTime] — so the network layer can time the whole call rather than its own hop.
 */
internal data class NetstatTransactionId(val id: Long, val startedAtNanos: Long)
