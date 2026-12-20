package aam.netstat.internal.util

import aam.netstat.internal.ui.detail.tls.CertificateInfo
import aam.netstat.internal.ui.detail.tls.publicKeyLabel
import aam.netstat.internal.ui.detail.tls.serializeCertificateChain
import androidx.annotation.RestrictTo
import java.security.MessageDigest
import java.security.cert.Certificate
import java.security.cert.X509Certificate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
public object CertificateSerializer {

    private val isoFormat: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'").withZone(ZoneOffset.UTC)

    public fun serialize(certificates: List<Certificate>): String {
        val certs = certificates.filterIsInstance<X509Certificate>().map { toInfo(it) }
        return serializeCertificateChain(certs)
    }

    private fun toInfo(cert: X509Certificate): CertificateInfo {
        val sans = runCatching {
            cert.subjectAlternativeNames?.mapNotNull { entry ->
                val type = entry[0] as? Int
                val value = entry[1] as? String
                if (type == 2 || type == 7) value else null
            }
        }
            .getOrNull()
            .orEmpty()

        return CertificateInfo(
            subject = cert.subjectDN.name,
            issuer = cert.issuerDN.name,
            validFrom = isoFormat.format(cert.notBefore.toInstant()),
            validTo = isoFormat.format(cert.notAfter.toInstant()),
            serialNumber = cert.serialNumber.toString(16).uppercase(),
            signatureAlgorithm = cert.sigAlgName,
            sha256Fingerprint = fingerprint(cert, "SHA-256"),
            sha1Fingerprint = fingerprint(cert, "SHA-1"),
            subjectAltNames = sans,
            isExpired = cert.notAfter.time < System.currentTimeMillis(),
            version = cert.version,
            publicKeyAlgorithm = runCatching { publicKeyLabel(cert.publicKey) }.getOrDefault(""),
        )
    }

    private fun fingerprint(cert: X509Certificate, algorithm: String): String {
        val digest = MessageDigest.getInstance(algorithm)
        val bytes = digest.digest(cert.encoded)
        return bytes.joinToString(":") { "%02X".format(it) }
    }
}
