package aam.netstat.internal.ui.common

import aam.netstat.internal.data.db.HttpRequestEntity
import aam.netstat.internal.data.db.HttpResponseEntity

/**
 * How large the body was, not how much of it was kept: "4.1 MB" for one cut at the cap, "500 KB+"
 * when only the kept part is known. Null when there was none.
 */
internal fun HttpRequestEntity.bodySizeLabel(): String? = bodySizeLabel(size, truncated, fullSize)

internal fun HttpResponseEntity.bodySizeLabel(): String? = bodySizeLabel(size, truncated, fullSize)

internal fun bodySizeLabel(kept: Long, truncated: Boolean, fullSize: Long?): String? {
    val size = fullSize ?: kept
    if (size <= 0) return null
    return if (truncated && fullSize == null) "${formatSize(size)}+" else formatSize(size)
}
