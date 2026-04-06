package aam.netstat.internal.ui.detail.tls

internal object TlsAnalyzer {

    private val weakCiphers = listOf("RC4", "DES", "3DES", "MD5", "NULL", "EXPORT", "anon")
    private val weakProtocols = listOf("TLSv1", "TLSv1.1", "SSLv3", "SSLv2", "SSL 3.0", "TLS 1.0", "TLS 1.1")

    fun isWeakCipher(cipherSuite: String?): Boolean {
        if (cipherSuite == null) return false
        return weakCiphers.any { cipherSuite.contains(it, ignoreCase = true) }
    }

    fun isWeakProtocol(tlsVersion: String?): Boolean {
        if (tlsVersion == null) return false
        return weakProtocols.any { tlsVersion.equals(it, ignoreCase = true) }
    }

    fun getCipherWarning(cipherSuite: String?): String? {
        if (!isWeakCipher(cipherSuite)) return null
        return "This cipher suite is considered weak and may be vulnerable to attacks."
    }

    fun getProtocolWarning(tlsVersion: String?): String? {
        if (!isWeakProtocol(tlsVersion)) return null
        return "This TLS version is deprecated and has known vulnerabilities. TLS 1.2+ is recommended."
    }
}
