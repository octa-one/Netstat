package aam.netstat.internal.ui.detail.tls

internal object TlsAnalyzer {

    /** Tokens that make a cipher suite weak. CBC is included: it is the design 3a example. */
    private val weakCiphers = listOf("RC4", "3DES", "DES", "MD5", "NULL", "EXPORT", "anon", "CBC")
    private val weakProtocols = listOf("TLSv1", "TLSv1.1", "SSLv3", "SSLv2", "SSL 3.0", "TLS 1.0", "TLS 1.1")

    fun isWeakCipher(cipherSuite: String?): Boolean = weakCipherToken(cipherSuite) != null

    fun isWeakProtocol(tlsVersion: String?): Boolean {
        if (tlsVersion == null) return false
        return weakProtocols.any { tlsVersion.equals(it, ignoreCase = true) }
    }

    /** The weak token found in a cipher suite ("CBC", "RC4", …), or null when it is sound. */
    fun weakCipherToken(cipherSuite: String?): String? {
        if (cipherSuite == null) return null
        return weakCiphers.firstOrNull { cipherSuite.contains(it, ignoreCase = true) }
    }

    /**
     * Key exchange derived from a TLS ≤ 1.2 cipher-suite name
     * (`TLS_RSA_WITH_AES_128_CBC_SHA` → `RSA`). TLS 1.3 suites don't name one, so this is null.
     */
    fun keyExchange(cipherSuite: String?): String? {
        val name = cipherSuite?.removePrefix("TLS_")?.removePrefix("SSL_") ?: return null
        val idx = name.indexOf("_WITH_")
        return if (idx > 0) name.substring(0, idx) else null
    }

    /** Static RSA key exchange: no forward secrecy, so a captured session stays decryptable. */
    fun isWeakKeyExchange(keyExchange: String?): Boolean = keyExchange.equals("RSA", ignoreCase = true)

    /** True when the negotiated protocol, cipher or key exchange is below current practice. */
    fun isWeakConfiguration(tlsVersion: String?, cipherSuite: String?): Boolean =
        isWeakProtocol(tlsVersion) || isWeakCipher(cipherSuite) ||
            isWeakKeyExchange(keyExchange(cipherSuite))

    /**
     * One-line summary of the concrete finding for the "Weak configuration" banner (3a),
     * e.g. "TLS 1.0 with a CBC cipher suite". Null when nothing is wrong.
     */
    fun weaknessSummary(tlsVersion: String?, cipherSuite: String?): String? {
        val protocol = if (isWeakProtocol(tlsVersion)) tlsVersionLabel(tlsVersion) else null
        val cipher = weakCipherToken(cipherSuite)
        return when {
            protocol != null && cipher != null -> "$protocol with a $cipher cipher suite"
            protocol != null -> "$protocol is deprecated and no longer trusted"
            cipher != null -> "Negotiated a $cipher cipher suite"
            isWeakKeyExchange(keyExchange(cipherSuite)) -> "Static RSA key exchange · no forward secrecy"
            else -> null
        }
    }
}
