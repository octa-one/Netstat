package aam.netstat.internal.export

import aam.netstat.internal.data.db.ConnectionProtocol
import aam.netstat.internal.data.db.EntryEntity
import aam.netstat.internal.data.db.EntryType
import aam.netstat.internal.data.db.HttpRequestEntity
import aam.netstat.internal.data.db.HttpResponseEntity
import aam.netstat.internal.data.db.TransactionDetail
import aam.netstat.internal.util.NetstatJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/** What the exports say about a connection's messages. */
@Suppress("UNCHECKED_CAST")
class ExportMessagesTest {

    private fun parse(json: String): Any? = NetstatJson.moshi.adapter(Any::class.java).fromJson(json)
    private fun Any?.obj(key: String) = (this as Map<String, Any?>)[key]
    private fun Any?.at(i: Int) = (this as List<Any?>)[i]
    private fun Any?.size() = (this as List<Any?>).size
    private fun Any?.has(key: String) = (this as Map<String, Any?>).containsKey(key)

    private val opened = 1_700_000_000_000L
    private val bigText = "x".repeat(5000)
    private val bigBinary = ByteArray(5000) { it.toByte() }
    private val files = mapOf("text-file" to bigText.toByteArray(), "bin-file" to bigBinary)
    private val resolve: (String) -> ByteArray? = { files[it] }

    private fun message(at: Long, status: String, subtype: String, block: EntryEntity.() -> EntryEntity = { this }) =
        EntryEntity(parentId = 1, type = EntryType.MESSAGE, timestamp = opened + at, status = status, subtype = subtype).block()

    private val socket = TransactionDetail(
        transaction = EntryEntity(
            id = 1, type = EntryType.CONNECTION, protocol = ConnectionProtocol.WEBSOCKET,
            timestamp = opened, status = "closed", closedAt = opened + 2_500,
        ),
        request = HttpRequestEntity(
            transactionId = 1, method = "GET", url = "wss://echo.example.com/ws", host = "echo.example.com",
            path = "/ws", scheme = "wss", headers = "{}", bodyRef = null, bodyPreview = null, contentType = null, size = 0,
        ),
        response = HttpResponseEntity(
            transactionId = 1, statusCode = 101, headers = "{}", bodyRef = null, bodyPreview = null,
            contentType = null, size = 0, durationMs = 80, tlsVersion = null, cipherSuite = null,
        ),
        tags = emptyList(),
        messages = listOf(
            message(100, "sent", "text") { copy(preview = """{"type":"subscribe"}""", isText = true, previewComplete = true, label = "subscribe", name = "OrderUpdates", size = 20) },
            message(200, "received", "text") { copy(preview = bigText.take(100), bodyRef = "text-file", isText = true, size = 5000) },
            message(300, "received", "binary") { copy(preview = "[binary, 12 B]", size = 12) },
            message(400, "received", "binary") { copy(preview = "[binary, 4.9 KB]", bodyRef = "bin-file", size = 5000) },
            message(500, "received", "close") { copy(closeCode = 1000, closeReason = "bye") },
        ),
    )

    /** One whose oversized message lost its file: only its preview is left. */
    private val withoutFile = TransactionDetail(
        transaction = EntryEntity(id = 2, type = EntryType.CONNECTION, protocol = "mqtt", timestamp = opened, status = "closed"),
        request = null,
        response = null,
        tags = emptyList(),
        messages = listOf(
            message(30, "received", "text") { copy(parentId = 2, preview = "start", bodyRef = "gone", isText = true) },
        ),
    )

    private val plain = TransactionDetail(
        transaction = EntryEntity(id = 3, type = EntryType.HTTP, timestamp = opened, status = "complete"),
        request = null, response = null, tags = emptyList(),
    )

    @Test
    fun jsonCarriesEveryMessageWithWhatWasKept() {
        val rows = parse(JsonExporter.export(listOf(socket, withoutFile, plain), resolve))
        val messages = rows.at(0).obj("messages")
        assertEquals("websocket", rows.at(0).obj("type"))
        assertEquals(5, messages.size())
        messages.at(0).let {
            assertEquals("sent", it.obj("direction"))
            assertEquals("subscribe", it.obj("label"))
            assertEquals("OrderUpdates", it.obj("name"))
            assertFalse(it.has("truncated"))
        }
        // A text frame that outgrew the preview is exported whole, from its file.
        assertEquals(bigText, messages.at(1).obj("text"))
        // A small binary frame kept no bytes: neither the placeholder nor invented data.
        messages.at(2).let { assertFalse(it.has("text")); assertFalse(it.has("base64")) }
        assertEquals(Base64.getEncoder().encodeToString(bigBinary), messages.at(3).obj("base64"))
        assertEquals(1000.0, messages.at(4).obj("closeCode"))

        assertEquals(true, rows.at(1).obj("messages").at(0).obj("truncated"))
        // A plain request has no messages key at all.
        assertFalse(rows.at(2).has("messages"))
    }

    @Test
    fun harWritesSocketsTheWayChromeReadsThem() {
        val entries = parse(HarExporter.export(listOf(socket), resolve)).obj("log").obj("entries")
        assertEquals(1, entries.size())
        val entry = entries.at(0)
        assertEquals("websocket", entry.obj("_resourceType"))
        assertEquals(2_500.0, entry.obj("time"))
        assertEquals(101.0, entry.obj("response").obj("status"))
        val frames = entry.obj("_webSocketMessages")
        // Data frames only, and only those whose payload exists: the small binary and the close go.
        assertEquals(3, frames.size())
        frames.at(0).let {
            assertEquals("send", it.obj("type"))
            assertEquals(1.0, it.obj("opcode"))
            assertEquals((opened + 100) / 1000.0, it.obj("time") as Double, 0.0001)
        }
        assertEquals(bigText, frames.at(1).obj("data"))
        assertEquals(2.0, frames.at(2).obj("opcode"))
    }

    @Test
    fun harLeavesPlainRequestsWithoutSocketFields() {
        val asRequest = socket.copy(transaction = socket.transaction.copy(type = EntryType.HTTP, protocol = null), messages = emptyList())
        val entry = parse(HarExporter.export(listOf(asRequest), resolve)).obj("log").obj("entries").at(0)
        assertFalse(entry.has("_resourceType"))
        assertFalse(entry.has("_webSocketMessages"))
    }

    @Test
    fun plainTextListsEveryMessageAndSaysWhatWasNotKept() {
        val text = PlainTextExporter.export(listOf(socket), resolve)
        assertTrue(text, text.contains("--- Messages (5) ---"))
        assertTrue(text, text.contains("-> text subscribe  {\"type\":\"subscribe\"}"))
        assertTrue(text, text.contains("<- close  1000 bye"))
        assertTrue(text, text.contains("<- binary  [binary, 12 bytes, not kept]"))
        val cut = PlainTextExporter.export(listOf(withoutFile), resolve)
        assertTrue(cut, cut.contains("<- text  start […]"))
    }

    @Test
    fun aSmallBinaryKeepsItsBytesInTheRowAndACappedFileIsCut() {
        val small = message(0, "received", "binary") {
            copy(preview = "[binary, 3 B]", payload = byteArrayOf(1, 2, 3), size = 3)
        }
        assertEquals(Base64.getEncoder().encodeToString(byteArrayOf(1, 2, 3)), small.payload(resolve).base64)
        assertFalse(small.payload(resolve).truncated)

        // The file holds 5000 bytes of a 9000-byte frame: it was cut at maxBodySize.
        val capped = message(0, "received", "text") {
            copy(preview = bigText.take(100), bodyRef = "text-file", isText = true, size = 9000)
        }
        assertTrue(capped.payload(resolve).truncated)
        assertEquals(bigText, capped.payload(resolve).text)
    }
}
