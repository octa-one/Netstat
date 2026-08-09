package aam.netstat.internal.ui.detail.tls

import aam.netstat.internal.util.NetstatJson
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Types
import java.security.PublicKey
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPublicKey

@JsonClass(generateAdapter = true)
internal data class CertificateInfo(
    val subject: String = "",
    val issuer: String = "",
    val validFrom: String = "",
    val validTo: String = "",
    val serialNumber: String = "",
    val signatureAlgorithm: String = "",
    val sha256Fingerprint: String = "",
    val sha1Fingerprint: String = "",
    val subjectAltNames: List<String> = emptyList(),
    val isExpired: Boolean = false,
    val version: Int = 3,
    /** Public-key algorithm with its strength, e.g. "ECDSA P-256" / "RSA 2048" (design 1v). */
    val publicKeyAlgorithm: String = "",
)

/**
 * Label for a certificate's public key: algorithm plus curve / modulus size, the
 * "Public key" value of the certificate-detail screen. Lives here so the capture-side
 * serializer only has to hand over the key.
 */
internal fun publicKeyLabel(key: PublicKey): String = when (key) {
    is ECPublicKey -> key.params?.order?.bitLength()?.let { "ECDSA P-$it" } ?: "ECDSA"
    is RSAPublicKey -> "RSA ${key.modulus.bitLength()}"
    else -> key.algorithm.orEmpty()
}

private val certListAdapter by lazy(LazyThreadSafetyMode.PUBLICATION) {
    NetstatJson.moshi.adapter<List<CertificateInfo>>(
        Types.newParameterizedType(List::class.java, CertificateInfo::class.java)
    )
}

internal fun parseCertificateChain(json: String?): List<CertificateInfo> {
    if (json.isNullOrBlank()) return emptyList()
    return runCatching { certListAdapter.fromJson(json) }.getOrNull().orEmpty()
}

internal fun serializeCertificateChain(certs: List<CertificateInfo>): String {
    return certListAdapter.toJson(certs)
}
