package aam.netstat.internal.ui.detail.tls

import org.json.JSONArray
import org.json.JSONObject

internal data class CertificateInfo(
    val subject: String,
    val issuer: String,
    val validFrom: String,
    val validTo: String,
    val serialNumber: String,
    val signatureAlgorithm: String,
    val sha256Fingerprint: String,
    val sha1Fingerprint: String,
    val subjectAltNames: List<String>,
    val isExpired: Boolean,
    val version: Int,
)

internal fun parseCertificateChain(json: String?): List<CertificateInfo> {
    if (json.isNullOrBlank()) return emptyList()
    return try {
        val arr = JSONArray(json)
        (0 until arr.length()).map { i ->
            val obj = arr.getJSONObject(i)
            CertificateInfo(
                subject = obj.optString("subject", ""),
                issuer = obj.optString("issuer", ""),
                validFrom = obj.optString("validFrom", ""),
                validTo = obj.optString("validTo", ""),
                serialNumber = obj.optString("serialNumber", ""),
                signatureAlgorithm = obj.optString("signatureAlgorithm", ""),
                sha256Fingerprint = obj.optString("sha256Fingerprint", ""),
                sha1Fingerprint = obj.optString("sha1Fingerprint", ""),
                subjectAltNames = obj.optJSONArray("subjectAltNames")?.let { sans ->
                    (0 until sans.length()).map { sans.getString(it) }
                } ?: emptyList(),
                isExpired = obj.optBoolean("isExpired", false),
                version = obj.optInt("version", 3),
            )
        }
    } catch (_: Exception) { emptyList() }
}
