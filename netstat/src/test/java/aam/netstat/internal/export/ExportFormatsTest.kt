package aam.netstat.internal.export

import aam.netstat.internal.data.db.BodyOmitted
import aam.netstat.internal.data.db.EntryEntity
import aam.netstat.internal.data.db.EntryType
import aam.netstat.internal.data.db.HttpRequestEntity
import aam.netstat.internal.data.db.HttpResponseEntity
import aam.netstat.internal.data.db.TransactionDetail
import aam.netstat.internal.util.NetstatJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/** What each format says about a request: commands that run again, and bodies labelled as what they are. */
@Suppress("UNCHECKED_CAST")
class ExportFormatsTest {

    private val gzip = byteArrayOf(0x1F, 0x8B.toByte(), 0x08, 0x00, 0xFF.toByte())
    private val gzipBase64 = Base64.getEncoder().encodeToString(gzip)

    /** "abcé" without the second byte of its last character. */
    private val cut = "abcé".toByteArray().copyOf(4)
    private val files = mapOf("json" to """{"it's":"@me"}""".toByteArray(), "gzip" to gzip, "cut" to cut)
    private val resolve: (String) -> ByteArray? = { files[it] }

    private fun request(
        method: String = "GET",
        url: String = "https://api.example.com/items",
        headers: String = "{}",
        block: HttpRequestEntity.() -> HttpRequestEntity = { this },
    ) = HttpRequestEntity(
        transactionId = 1, method = method, url = url, host = "api.example.com", path = "/items", scheme = "https",
        headers = headers, bodyRef = null, bodyPreview = null, contentType = null, size = 0,
    ).block()

    private fun response(block: HttpResponseEntity.() -> HttpResponseEntity = { this }) = HttpResponseEntity(
        transactionId = 1, statusCode = 200, headers = "{}", bodyRef = null, bodyPreview = null,
        contentType = null, size = 0, durationMs = 5, tlsVersion = null, cipherSuite = null,
    ).block()

    private fun detail(request: HttpRequestEntity, response: HttpResponseEntity? = null) = TransactionDetail(
        transaction = EntryEntity(id = 1, type = EntryType.HTTP, timestamp = 1_700_000_000_000L, status = "complete"),
        request = request, response = response, tags = emptyList(),
    )

    private fun curl(request: HttpRequestEntity) = CurlExporter.exportSingle(detail(request), resolve)!!
    private fun parse(json: String): Any? = NetstatJson.moshi.adapter(Any::class.java).fromJson(json)
    private fun Any?.obj(key: String) = (this as Map<String, Any?>)[key]
    private fun Any?.at(i: Int) = (this as List<Any?>)[i]

    @Test
    fun curlLeavesOutWhatCurlWorksOutItself() {
        val command = curl(
            request(
                "POST",
                headers = """{"Host":["api.example.com"],"Content-Length":["15"],"Connection":["Keep-Alive"],""" +
                    """"Accept-Encoding":["gzip"],"Content-Type":["application/json"],"X-Empty":[""]}""",
            ) { copy(bodyRef = "json", contentType = "application/json", size = 15) },
        )
        assertEquals(
            listOf(
                "curl -X POST --compressed",
                "-H 'Content-Type: application/json'",
                "-H 'X-Empty;'",
                """--data-raw '{"it'\''s":"@me"}'""",
                "'https://api.example.com/items'",
            ).joinToString(" \\\n  "),
            command,
        )
    }

    @Test
    fun curlHandlesHeadGlobsQuotesAndAMissingContentType() {
        val head = curl(request("HEAD"))
        assertTrue(head, head.startsWith("curl --head") && "-X" !in head)
        val globs = curl(request(url = "https://a.b/{id}?x[]=it's"))
        assertTrue(globs, "--globoff" in globs && globs.endsWith("""'https://a.b/{id}?x[]=it'\''s'"""))
        val untyped = curl(request("PUT") { copy(bodyRef = "json", size = 15) })
        assertTrue(untyped, "-H 'Content-Type:'" in untyped)
    }

    @Test
    fun curlSaysWhatItCouldNotReproduce() {
        val binary = curl(request("POST") { copy(bodyRef = "gzip", contentType = "application/zip", size = 5) })
        assertTrue(binary, binary.startsWith("# The body is binary") && "--data" !in binary)
        val streamed = curl(request("POST") { copy(bodyOmitted = BodyOmitted.STREAMING) })
        assertTrue(streamed, streamed.startsWith("# The body was a stream"))
        val short = curl(request("POST") { copy(bodyRef = "cut", contentType = "text/plain", size = 4, truncated = true, fullSize = 5) })
        assertTrue(short, short.startsWith("# Only the first") && "'abc'" in short)
    }

    @Test
    fun textIsJudgedByItsBytes() {
        assertEquals("é", decodeText("é".toByteArray(), "application/graphql", truncated = false))
        assertEquals("é", decodeText(byteArrayOf(0xE9.toByte()), "text/plain; charset=\"ISO-8859-1\"", truncated = false))
        assertNull(decodeText(gzip, "text/plain", truncated = false))
        assertNull(decodeText(byteArrayOf(65, 0, 66), null, truncated = false))
        // Half a character is binary, unless the body is known to have been cut there.
        assertNull(decodeText(cut, null, truncated = false))
        assertEquals("abc", decodeText(cut, null, truncated = true))
    }

    @Test
    fun harMarksBase64AndCutBodies() {
        val har = parse(
            HarExporter.export(
                listOf(
                    detail(request(), response { copy(bodyRef = "gzip", contentType = "text/plain", size = 5) }),
                    detail(request(), response { copy(bodyRef = "cut", contentType = "text/plain", size = 4, truncated = true, fullSize = 5) }),
                ),
                resolve,
            ),
        )
        val entries = har.obj("log").obj("entries")
        entries.at(0).obj("response").obj("content").let {
            assertEquals("base64", it.obj("encoding"))
            assertEquals(gzipBase64, it.obj("text"))
        }
        entries.at(1).obj("response").obj("content").let {
            assertNull(it.obj("encoding"))
            assertEquals("abc", it.obj("text"))
            assertEquals(5.0, it.obj("size"))
            assertTrue(it.obj("comment").toString().startsWith("Only the first"))
        }
    }

    @Test
    fun aMockedCallSaysSo() {
        val real = detail(request(), response())
        val mocked = real.copy(transaction = real.transaction.copy(mocked = true))
        val json = parse(JsonExporter.export(listOf(mocked, real), resolve))
        assertEquals(true, json.at(0).obj("mocked"))
        assertNull(json.at(1).obj("mocked"))
        val har = parse(HarExporter.export(listOf(mocked, real), resolve)).obj("log").obj("entries")
        assertEquals(MOCKED_NOTE, har.at(0).obj("comment"))
        assertNull(har.at(1).obj("comment"))
        assertTrue(MOCKED_NOTE in PlainTextExporter.export(listOf(mocked), resolve))
        assertFalse(MOCKED_NOTE in PlainTextExporter.export(listOf(real), resolve))
    }

    @Test
    fun jsonAndPostmanSayWhatIsMissing() {
        val omitted = detail(
            request("POST", headers = """{"Content-Length":["900"]}""") { copy(bodyOmitted = BodyOmitted.TOO_LARGE, fullSize = 900) },
            response { copy(bodyRef = "gzip", size = 5) },
        )
        val row = parse(JsonExporter.export(listOf(omitted), resolve)).at(0)
        assertEquals("too_large", row.obj("request").obj("bodyOmitted"))
        assertEquals(900.0, row.obj("request").obj("size"))
        assertFalse((row.obj("response") as Map<String, Any?>).containsKey("body"))
        assertEquals(gzipBase64, row.obj("response").obj("bodyBase64"))

        val item = parse(PostmanExporter.export(listOf(omitted), resolve)).obj("item").at(0).obj("request")
        assertEquals(emptyList<Any>(), item.obj("header"))
        assertTrue("too large" in item.obj("description").toString())
    }
}
