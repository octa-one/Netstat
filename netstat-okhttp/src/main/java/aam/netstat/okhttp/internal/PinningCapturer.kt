package aam.netstat.okhttp.internal

import aam.netstat.internal.data.db.PinnedKeyCapture
import aam.netstat.internal.data.db.PinningCapture
import android.net.http.X509TrustManagerExtensions
import okhttp3.CertificatePinner
import java.security.KeyStore
import java.security.cert.Certificate
import java.security.cert.X509Certificate
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Turns the client's [CertificatePinner] plus the chain a server presented into the
 * [PinningCapture] stored on the response.
 *
 * Null is the answer whenever we did not positively observe the pinner — it was never handed to
 * the capture site, the connection had no TLS handshake, or the pinner could not be read. A null
 * column means "never captured" and shows no card; only a stored capture may be rendered as
 * "NOT CONFIGURED", so an uninspected pinner must never be reported as an unpinned host.
 */
internal object PinningCapturer {

    fun capture(
        pinner: CertificatePinner?,
        hostname: String,
        peerCertificates: List<Certificate>?,
    ): PinningCapture? {
        if (pinner == null || peerCertificates == null) return null

        val presented = peerCertificates.filterIsInstance<X509Certificate>()
        val matching = runCatching { pinner.findMatchingPins(hostname) }.getOrElse { return null }
        val configured = runCatching { pinner.pins.isNotEmpty() }.getOrElse { return null }

        // OkHttp checks pins against the CLEANED chain, not the wire chain: the cleaner appends the
        // trust anchor from the system store and may drop certificates the server sent. Pinning a
        // root the server never transmits is a standard configuration, so a pin missing from the
        // presented chain is only re-checked against the cleaned one — built lazily, since a pin
        // found on the wire needs no verification at all.
        val cleaned: List<X509Certificate>? by lazy(LazyThreadSafetyMode.NONE) {
            CleanedChain.of(presented, hostname)
        }

        return PinningCapture(
            enforced = matching.isNotEmpty(),
            pinnerConfigured = configured,
            pins = matching.map { pin ->
                // SPKI pin, the same hash CertificatePinner itself compares — deliberately not
                // CertificateSerializer's fingerprint, which hashes the whole encoded certificate.
                val text = "${pin.hashAlgorithm}/${pin.hash.base64()}"
                val presentedAt = presented.indexOfMatch(pin)
                when {
                    presentedAt >= 0 -> PinnedKeyCapture(
                        pin = text,
                        matched = true,
                        matchedAt = chainPosition(presented, presentedAt),
                    )
                    // Chain OkHttp validated against is unavailable: absent from the wire chain is
                    // no evidence the pin went unused, so the match stays unknown rather than false.
                    cleaned == null -> PinnedKeyCapture(pin = text, matched = null)
                    else -> {
                        val chain = cleaned.orEmpty()
                        val matchedAt = chain.indexOfMatch(pin)
                        PinnedKeyCapture(
                            pin = text,
                            matched = matchedAt >= 0,
                            matchedAt = chainPosition(chain, matchedAt),
                        )
                    }
                }
            },
            presentedPin = presentedPin(presented),
        )
    }

    private fun List<X509Certificate>.indexOfMatch(pin: CertificatePinner.Pin): Int =
        indexOfFirst { runCatching { pin.matchesCertificate(it) }.getOrDefault(false) }

    /** SPKI pin of the leaf the server actually presented — needs no pinner, offered for copy. */
    private fun presentedPin(chain: List<X509Certificate>): String? =
        chain.firstOrNull()?.let { runCatching { CertificatePinner.pin(it) }.getOrNull() }

    /**
     * Where in [chain] the match sits. The last certificate is only a "root" when it is actually
     * self-signed — a server that stops at an intermediate still has a last element, and calling
     * that one the root would misreport which certificate the pin covers.
     */
    private fun chainPosition(chain: List<X509Certificate>, position: Int): String? = when {
        position < 0 -> null
        position == 0 -> "leaf"
        chain[position].isSelfSigned() -> "root"
        else -> "intermediate"
    }

    private fun X509Certificate.isSelfSigned(): Boolean =
        runCatching { subjectX500Principal == issuerX500Principal }.getOrDefault(false)

    /**
     * Rebuilds the certificate chain a pin check runs against, the way OkHttp's Android chain
     * cleaner does: `X509TrustManagerExtensions.checkServerTrusted` returns the verified chain
     * with the trust anchor appended.
     *
     * Null whenever that chain cannot be established — no platform trust manager, a trust manager
     * without the host-aware overload, or a chain the system store does not verify (a client with
     * its own trust anchors verifies chains this object cannot). Callers must read null as
     * "unknown", never as "did not match".
     */
    private object CleanedChain {

        private val extensions: X509TrustManagerExtensions? by lazy(LazyThreadSafetyMode.PUBLICATION) {
            runCatching {
                val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
                factory.init(null as KeyStore?)
                val trustManager = factory.trustManagers
                    ?.filterIsInstance<X509TrustManager>()
                    ?.firstOrNull()
                trustManager?.let { X509TrustManagerExtensions(it) }
            }.getOrNull()
        }

        fun of(presented: List<X509Certificate>, hostname: String): List<X509Certificate>? {
            if (presented.isEmpty()) return null
            val extensions = extensions ?: return null
            return runCatching {
                extensions.checkServerTrusted(presented.toTypedArray(), AUTH_TYPE, hostname)
            }.getOrNull()?.takeIf { it.isNotEmpty() }
        }

        /** The literal OkHttp's own `AndroidCertificateChainCleaner` passes for every chain. */
        private const val AUTH_TYPE = "RSA"
    }
}
