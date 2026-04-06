package aam.netstat.internal.ui.detail

internal object ErrorExplanations {

    fun getExplanation(errorType: String?): String? = when (errorType) {
        "UnknownHostException" ->
            "DNS lookup failed. The device cannot resolve this hostname. Check internet connection or DNS settings."
        "SSLHandshakeException" ->
            "TLS/SSL handshake failed. The server's certificate may be invalid, expired, or not trusted."
        "SocketTimeoutException" ->
            "Connection timed out. The server took too long to respond."
        "ConnectException" ->
            "Connection refused. The server may be down or the port may be closed."
        "SSLPeerUnverifiedException" ->
            "Certificate verification failed. The server's certificate doesn't match the expected hostname."
        "EOFException" ->
            "Connection closed unexpectedly. The server dropped the connection before sending a complete response."
        "ProtocolException" ->
            "HTTP protocol error. The server sent a malformed or unexpected response."
        "NoRouteToHostException" ->
            "No route to host. The device cannot reach the server's network."
        "UnknownServiceException" ->
            "Cleartext HTTP traffic is not permitted. The server requires HTTPS or the app's network security config blocks cleartext."
        "SSLException" ->
            "A TLS/SSL error occurred. The secure connection could not be established."
        "InterruptedIOException" ->
            "The network operation was interrupted or cancelled."
        null -> null
        else -> "A network error occurred ($errorType)."
    }
}
