package aam.netstat.internal.data.db

import aam.netstat.internal.util.NetstatJson
import androidx.annotation.RestrictTo
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.JsonClass

/**
 * One pin the client had configured for the captured host, and whether the chain the connection
 * was verified against satisfied it.
 *
 * [pin] is an SPKI pin — base64 of SHA-256 over the certificate's SubjectPublicKeyInfo, in
 * OkHttp's `sha256/AAAA…=` form. It is deliberately NOT the `sha256Fingerprint` of
 * `CertificateInfo`, which hashes the whole encoded certificate and would never compare equal.
 *
 * @param matched true when this pin was found in the verified chain, false when the verified
 *   chain was known and did not contain it, and null when the capture could not reconstruct that
 *   chain. Null is not "did not match": a pin on a root or on a CA the server does not transmit
 *   is absent from the wire chain and may still be the pin that secured the connection, so it
 *   must never be reported as an unused backup pin.
 * @param matchedAt chain position that matched, e.g. "leaf" / "intermediate" — only set when
 *   [matched] is true.
 */
@JsonClass(generateAdapter = true)
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
public data class PinnedKeyCapture(
    val pin: String = "",
    val matched: Boolean? = null,
    val matchedAt: String? = null,
)

/**
 * Certificate-pinning state of one captured connection: the payload of
 * [HttpResponseEntity.pinning].
 *
 * The column being null means the capture path never inspected a pinner. That is a different
 * thing from a captured connection with no pins for the host ([pins] empty), and only the latter
 * may be shown as design 3a's "NOT CONFIGURED" — claiming a host is unpinned when we simply never
 * looked would be a false security statement.
 *
 * @param enforced the client had at least one pin matching this host, so a mismatch would have
 *   aborted the connection.
 * @param pinnerConfigured the client had a `CertificatePinner` at all, even one with no pattern
 *   covering this host. False + a non-null column means "captured, definitely nothing pinned".
 * @param presentedPin SPKI pin of the leaf certificate the server actually presented, offered for
 *   copy on the unpinned card so a pin can be adopted.
 * @param pinSetExpiry human-readable expiry of the pin set, when the client's pinner carries one
 *   (OkHttp's `CertificatePinner` does not; kept for pinners that do).
 */
@JsonClass(generateAdapter = true)
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
public data class PinningCapture(
    val enforced: Boolean = false,
    val pinnerConfigured: Boolean = false,
    val pins: List<PinnedKeyCapture> = emptyList(),
    val presentedPin: String? = null,
    val pinSetExpiry: String? = null,
)

/**
 * JSON codec for the `http_responses.pinning` column, mirroring how `CertificateSerializer` /
 * `serializeCertificateChain` handle the certificate-chain column.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
internal object PinningSerializer {

    private val adapter: JsonAdapter<PinningCapture> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        NetstatJson.moshi.adapter(PinningCapture::class.java)
    }

    fun serialize(capture: PinningCapture): String = adapter.toJson(capture)

    /** Null for a never-captured column or for unreadable JSON — never a fabricated state. */
    fun parse(json: String?): PinningCapture? {
        if (json.isNullOrBlank()) return null
        return runCatching { adapter.fromJson(json) }.getOrNull()
    }
}
