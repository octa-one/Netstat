package aam.netstat.internal.ui.detail.tls

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** Distinguished-name helpers + certificate date parsing for the TLS screen. */

internal fun extractCN(dn: String): String =
    dnComponent(dn, "CN") ?: dn

internal fun extractOrg(dn: String): String? = dnComponent(dn, "O")

/** A compact issuer label, e.g. "R3 · Let's Encrypt". */
internal fun issuerLabel(dn: String): String {
    val cn = dnComponent(dn, "CN")
    val org = dnComponent(dn, "O")
    return when {
        cn != null && org != null && cn != org -> "$cn · $org"
        cn != null -> cn
        org != null -> org
        else -> dn
    }
}

private fun dnComponent(dn: String, key: String): String? =
    dn.split(",").map { it.trim() }.firstOrNull { it.startsWith("$key=") }?.removePrefix("$key=")

/** Shorten a cipher suite for a compact cell, e.g. TLS_AES_128_GCM_SHA256 -> AES_128_GCM. */
internal fun shortenCipher(cipher: String): String =
    cipher.removePrefix("TLS_").removePrefix("SSL_").substringBefore("_SHA")

/** Compact signature-algorithm label, e.g. "SHA256withRSA" -> "SHA256/RSA". */
internal fun shortenSignature(algorithm: String?): String {
    if (algorithm.isNullOrBlank()) return "—"
    val idx = algorithm.indexOf("with", ignoreCase = true)
    return if (idx > 0) algorithm.substring(0, idx) + "/" + algorithm.substring(idx + 4) else algorithm
}

private val CERT_DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d").withZone(ZoneId.systemDefault())

internal fun parseCertInstant(value: String): Instant? =
    runCatching { Instant.parse(value) }.getOrNull()

/** "May 16" (falls back to the raw string if unparseable). */
internal fun formatCertShort(value: String): String =
    parseCertInstant(value)?.let { CERT_DATE_FORMAT.format(it) } ?: value

/**
 * Validity progress [0f,1f] and days remaining, or null if dates can't be parsed.
 */
internal data class Validity(val progress: Float, val daysRemaining: Long, val expired: Boolean)

internal fun computeValidity(validFrom: String, validTo: String): Validity? {
    val from = parseCertInstant(validFrom) ?: return null
    val to = parseCertInstant(validTo) ?: return null
    val now = Instant.now()
    val total = (to.toEpochMilli() - from.toEpochMilli()).coerceAtLeast(1)
    val elapsed = (now.toEpochMilli() - from.toEpochMilli()).coerceIn(0, total)
    val days = ChronoUnit.DAYS.between(now, to)
    return Validity(
        progress = elapsed.toFloat() / total.toFloat(),
        daysRemaining = days,
        expired = now.isAfter(to),
    )
}
