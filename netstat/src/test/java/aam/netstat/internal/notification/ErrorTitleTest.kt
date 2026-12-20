package aam.netstat.internal.notification

import org.junit.Assert.assertEquals
import org.junit.Test

/** The error-only notification's title line, design 2o: status, method, path. */
class ErrorTitleTest {
    @Test
    fun statusMethodAndPath() {
        assertEquals("500 · POST /api/v2/checkout", errorTitle("POST", "https://api.example.com/api/v2/checkout", 500, failed = false))
    }

    @Test
    fun hostAndQueryAreDropped() {
        // The query is where tokens and ids live; header redaction does not reach it.
        assertEquals("404 · GET /items", errorTitle("GET", "http://10.0.2.2:8080/items?token=s3cr3t#top", 404, failed = false))
    }

    @Test
    fun noStatusReadsFailed() {
        assertEquals("Failed · GET /", errorTitle("GET", "https://nowhere.invalid", 0, failed = true))
    }

    @Test
    fun aFailedReadAfterHeadersKeepsItsStatus() {
        // The body read broke after a status arrived: keep it, but don't let a 200 read as a success.
        assertEquals("200 failed · GET /feed", errorTitle("GET", "https://example.com/feed", 200, failed = true))
        assertEquals("503 · GET /feed", errorTitle("GET", "https://example.com/feed", 503, failed = true))
    }
}
