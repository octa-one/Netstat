package aam.netstat.internal.interceptor

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.cert.Certificate
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

internal object CertificateSerializer {

    private val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }

    fun serialize(certificates: List<Certificate>): String {
        val arr = JSONArray()
        for (cert in certificates) {
            if (cert is X509Certificate) {
                arr.put(serializeX509(cert))
            }
        }
        return arr.toString()
    }

    private fun serializeX509(cert: X509Certificate): JSONObject {
        val obj = JSONObject()
        obj.put("subject", cert.subjectDN.name)
        obj.put("issuer", cert.issuerDN.name)
        obj.put("validFrom", isoFormat.format(cert.notBefore))
        obj.put("validTo", isoFormat.format(cert.notAfter))
        obj.put("serialNumber", cert.serialNumber.toString(16).uppercase())
        obj.put("signatureAlgorithm", cert.sigAlgName)
        obj.put("sha256Fingerprint", fingerprint(cert, "SHA-256"))
        obj.put("sha1Fingerprint", fingerprint(cert, "SHA-1"))
        obj.put("version", cert.version)

        val sans = try {
            cert.subjectAlternativeNames?.mapNotNull { entry ->
                // Type 2 = DNS name, Type 7 = IP address
                val type = entry[0] as? Int
                val value = entry[1] as? String
                if (type == 2 || type == 7) value else null
            } ?: emptyList()
        } catch (_: Exception) { emptyList() }
        obj.put("subjectAltNames", JSONArray(sans))

        val now = System.currentTimeMillis()
        obj.put("isExpired", cert.notAfter.time < now)

        return obj
    }

    private fun fingerprint(cert: X509Certificate, algorithm: String): String {
        val digest = MessageDigest.getInstance(algorithm)
        val bytes = digest.digest(cert.encoded)
        return bytes.joinToString(":") { "%02X".format(it) }
    }
}
