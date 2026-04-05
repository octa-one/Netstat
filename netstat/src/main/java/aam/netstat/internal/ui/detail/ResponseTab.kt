package aam.netstat.internal.ui.detail

import aam.netstat.internal.data.db.TransactionDetail
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import java.io.File

@Composable
internal fun ResponseTab(
    detail: TransactionDetail,
    getBodyFile: (String) -> File?,
    getBodyBytes: (String) -> ByteArray?,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        HeadersSection(
            title = "Response Headers",
            headersJson = detail.response?.headers,
        )
        BodySection(
            bodyRef = detail.response?.bodyRef,
            contentType = detail.response?.contentType,
            bodySize = detail.response?.size ?: 0L,
            getBodyFile = getBodyFile,
            getBodyBytes = getBodyBytes,
        )
    }
}
