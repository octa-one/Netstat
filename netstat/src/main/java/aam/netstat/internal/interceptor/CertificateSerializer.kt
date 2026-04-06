package aam.netstat.internal.interceptor

import aam.netstat.internal.ui.detail.tls.CertificateInfo
import aam.netstat.internal.ui.detail.tls.serializeCertificateChain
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
        val certs = certificates.filterIsInstance<X509Certificate>().map { toInfo(it) }
        return serializeCertificateChain(certs)
    }

    private fun toInfo(cert: X509Certificate): CertificateInfo {
        val sans = try {
            cert.subjectAlternativeNames?.mapNotNull { entry ->
                val type = entry[0] as? Int
                val value = entry[1] as? String
                if (type == 2 || type == 7) value else null
            } ?: emptyList()
        } catch (_: Exception) { emptyList() }

        return CertificateInfo(
            subject = cert.subjectDN.name,
            issuer = cert.issuerDN.name,
            validFrom = isoFormat.format(cert.notBefore),
            validTo = isoFormat.format(cert.notAfter),
            serialNumber = cert.serialNumber.toString(16).uppercase(),
            signatureAlgorithm = cert.sigAlgName,
            sha256Fingerprint = fingerprint(cert, "SHA-256"),
            sha1Fingerprint = fingerprint(cert, "SHA-1"),
            subjectAltNames = sans,
            isExpired = cert.notAfter.time < System.currentTimeMillis(),
            version = cert.version,
        )
    }

    private fun fingerprint(cert: X509Certificate, algorithm: String): String {
        val digest = MessageDigest.getInstance(algorithm)
        val bytes = digest.digest(cert.encoded)
        return bytes.joinToString(":") { "%02X".format(it) }
    }
}
