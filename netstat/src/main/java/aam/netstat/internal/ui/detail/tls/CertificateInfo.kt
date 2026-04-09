package aam.netstat.internal.ui.detail.tls

import aam.netstat.internal.NetstatDelegateImpl
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Types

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
)

private val certListAdapter by lazy {
    NetstatDelegateImpl.component.moshi().adapter<List<CertificateInfo>>(
        Types.newParameterizedType(List::class.java, CertificateInfo::class.java)
    )
}

internal fun parseCertificateChain(json: String?): List<CertificateInfo> {
    if (json.isNullOrBlank()) return emptyList()
    return try {
        certListAdapter.fromJson(json) ?: emptyList()
    } catch (_: Exception) { emptyList() }
}

internal fun serializeCertificateChain(certs: List<CertificateInfo>): String {
    return certListAdapter.toJson(certs)
}
