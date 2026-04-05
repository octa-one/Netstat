package aam.netstat.internal.ui.detail

import aam.netstat.internal.data.db.TransactionDetail
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import java.io.File

@Composable
internal fun RequestTab(
    detail: TransactionDetail,
    getBodyFile: (String) -> File?,
    getBodyBytes: (String) -> ByteArray?,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        HeadersSection(
            title = "Request Headers",
            headersJson = detail.request?.headers,
        )
        BodySection(
            bodyRef = detail.request?.bodyRef,
            contentType = detail.request?.contentType,
            bodySize = detail.request?.size ?: 0L,
            getBodyFile = getBodyFile,
            getBodyBytes = getBodyBytes,
        )
    }
}
