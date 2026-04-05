package aam.netstat.api

data class NetstatResponse(
    val code: Int,
    val headers: Map<String, List<String>>,
    val body: ByteArray? = null,
    val contentType: String? = null,
    val durationMs: Long,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is NetstatResponse) return false
        return code == other.code &&
            headers == other.headers &&
            body.contentEquals(other.body) &&
            contentType == other.contentType &&
            durationMs == other.durationMs
    }

    override fun hashCode(): Int {
        var result = code.hashCode()
        result = 31 * result + headers.hashCode()
        result = 31 * result + (body?.contentHashCode() ?: 0)
        result = 31 * result + (contentType?.hashCode() ?: 0)
        result = 31 * result + durationMs.hashCode()
        return result
    }
}
