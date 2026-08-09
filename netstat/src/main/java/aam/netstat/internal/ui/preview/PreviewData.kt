package aam.netstat.internal.ui.preview

import aam.netstat.internal.data.db.EntryEntity
import aam.netstat.internal.data.db.EntryType
import aam.netstat.internal.data.db.FeedRow
import aam.netstat.internal.data.db.HttpRequestEntity
import aam.netstat.internal.data.db.HttpResponseEntity
import aam.netstat.internal.data.db.TransactionDetail
import aam.netstat.internal.data.db.WebSocketFrameRecord
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types

internal object PreviewData {

    private val headersAdapter = Moshi.Builder().build().adapter<Map<String, List<String>>>(
        Types.newParameterizedType(
            Map::class.java,
            String::class.java,
            Types.newParameterizedType(
                List::class.java,
                String::class.java
            ),
        )
    )

    private fun headersJson(vararg pairs: Pair<String, String>): String {
        val map = pairs.associate { (k, v) -> k to listOf(v) }
        return headersAdapter.toJson(map)
    }

    val requestHeaders = headersJson(
        "Content-Type" to "application/json",
        "Authorization" to "Bearer tok_***",
        "Accept" to "application/json",
    )

    val responseHeaders = headersJson(
        "Content-Type" to "application/json; charset=utf-8",
        "Cache-Control" to "no-cache",
        "X-Request-Id" to "abc-123-def",
        "Content-Length" to "1234",
    )

    val transaction = EntryEntity(
        id = 1L,
        type = EntryType.HTTP,
        timestamp = 1712400000000L,
        status = "success",
        errorType = null,
        errorMessage = null,
    )

    val failedTransaction = EntryEntity(
        id = 2L,
        type = EntryType.HTTP,
        timestamp = 1712400000000L,
        status = "failed",
        errorType = "SocketTimeoutException",
        errorMessage = "Connection timed out after 30000ms",
    )

    val request = HttpRequestEntity(
        transactionId = 1L,
        method = "GET",
        url = "https://api.example.com/v1/users?page=2&limit=20",
        host = "api.example.com",
        path = "/v1/users",
        scheme = "https",
        headers = requestHeaders,
        bodyRef = null,
        bodyPreview = null,
        contentType = null,
        size = 0L,
    )

    val postRequest = HttpRequestEntity(
        transactionId = 1L,
        method = "POST",
        url = "https://api.example.com/v1/users",
        host = "api.example.com",
        path = "/v1/users",
        scheme = "https",
        headers = requestHeaders,
        bodyRef = "body_ref_123",
        bodyPreview = """{"name":"John"}""",
        contentType = "application/json",
        size = 102L,
    )

    val response = HttpResponseEntity(
        transactionId = 1L,
        statusCode = 200,
        headers = responseHeaders,
        bodyRef = "body_ref_456",
        bodyPreview = """{"id":1,"name":"John"}""",
        contentType = "application/json",
        size = 1234L,
        durationMs = 142L,
        tlsVersion = "TLS 1.3",
        cipherSuite = "TLS_AES_128_GCM_SHA256",
        certificateChain = null,
    )

    val detail = TransactionDetail(
        transaction = transaction,
        request = request,
        response = response,
        tags = listOf("api-v1", "users"),
    )

    val postDetail = TransactionDetail(
        transaction = transaction,
        request = postRequest,
        response = response,
        tags = listOf("api-v1", "write"),
    )

    val failedDetail = TransactionDetail(
        transaction = failedTransaction,
        request = request,
        response = null,
        tags = emptyList(),
    )

    val notFoundDetail = TransactionDetail(
        transaction = transaction.copy(id = 6L, status = "error"),
        request = request,
        response = response.copy(statusCode = 404, bodyPreview = """{"error":"not_found"}""", size = 34L),
        tags = listOf("api-v1"),
    )

    val summary200 = FeedRow(
        id = 1L,
        type = EntryType.HTTP,
        timestamp = 1712400000000L,
        status = "success",
        method = "GET",
        url = "https://api.example.com/v1/users?page=2",
        host = "api.example.com",
        path = "/v1/users",
        statusCode = 200,
        requestSize = 102L,
        responseSize = 1234L,
        durationMs = 142L,
        contentType = "application/json",
        tags = "api-v1,users",
        errorType = null,
        errorMessage = null,
    )

    val summary404 = FeedRow(
        id = 2L,
        type = EntryType.HTTP,
        timestamp = 1712400000000L,
        status = "success",
        method = "GET",
        url = "https://api.example.com/v1/nonexistent",
        host = "api.example.com",
        path = "/v1/nonexistent",
        statusCode = 404,
        requestSize = 0L,
        responseSize = 256L,
        durationMs = 89L,
        contentType = "application/json",
        tags = null,
        errorType = null,
        errorMessage = null,
    )

    val summaryPost = FeedRow(
        id = 3L,
        type = EntryType.HTTP,
        timestamp = 1712400000000L,
        status = "success",
        method = "POST",
        url = "https://api.example.com/v1/users",
        host = "api.example.com",
        path = "/v1/users",
        statusCode = 201,
        requestSize = 102L,
        responseSize = 512L,
        durationMs = 234L,
        contentType = "application/json",
        tags = "write",
        errorType = null,
        errorMessage = null,
    )

    val summaryInProgress = FeedRow(
        id = 5L,
        type = EntryType.HTTP,
        timestamp = System.currentTimeMillis(),
        status = "in_progress",
        method = "POST",
        url = "https://api.example.com/v1/upload",
        host = "api.example.com",
        path = "/v1/upload",
        statusCode = null,
        requestSize = 4096L,
        responseSize = null,
        durationMs = null,
        contentType = null,
        tags = null,
        errorType = null,
        errorMessage = null,
    )

    val summaryFailed = FeedRow(
        id = 4L,
        type = EntryType.HTTP,
        timestamp = 1712400000000L,
        status = "failed",
        method = "GET",
        url = "https://api.example.com/v1/timeout",
        host = "api.example.com",
        path = "/v1/timeout",
        statusCode = null,
        requestSize = 0L,
        responseSize = null,
        durationMs = 30000L,
        contentType = null,
        tags = "error-test",
        errorType = "SocketTimeoutException",
        errorMessage = "Connection timed out",
    )

    val wsFrame = WebSocketFrameRecord(
        id = 10L,
        transactionId = 5L,
        timestamp = 1712400001000L,
        direction = "sent",
        opcode = "text",
        payloadRef = "payload_ref_789",
        payloadPreview = """{"type":"test","data":"hello"}""",
        payloadSize = 38L,
        closeCode = null,
        closeReason = null,
    )

    val wsCloseFrame = WebSocketFrameRecord(
        id = 11L,
        transactionId = 5L,
        timestamp = 1712400003000L,
        direction = "sent",
        opcode = "close",
        payloadRef = null,
        payloadPreview = null,
        payloadSize = 0L,
        closeCode = 1000,
        closeReason = "Done",
    )
}
