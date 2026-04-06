package aam.netstat.internal.export

internal enum class ExportFormat(
    val displayName: String,
    val extension: String,
    val mimeType: String,
) {
    HAR("HAR", "har", "application/json"),
    CURL("cURL", "sh", "text/plain"),
    POSTMAN("Postman Collection", "json", "application/json"),
    PLAIN_TEXT("Plain Text", "txt", "text/plain"),
    JSON("JSON", "json", "application/json"),
}
