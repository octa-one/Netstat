package aam.netstat.okhttp

import aam.netstat.api.Netstat
import aam.netstat.api.TagRule
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Cache
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.Buffer
import okio.BufferedSink
import okio.ByteString
import okio.GzipSink
import okio.buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * What the OkHttp adapter writes, checked against what actually went over a real connection.
 *
 * Each test talks to a local server through a client wired by [NetstatOkHttp.configure], then reads
 * the database and body files directly — the same rows the UI renders — so a capture that only
 * looks right in memory does not pass.
 */
@RunWith(AndroidJUnit4::class)
class CaptureAccuracyTest {

    private lateinit var server: MockWebServer
    private lateinit var client: OkHttpClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = NetstatOkHttp.configure(OkHttpClient.Builder()).build()
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun callerTagsSurviveOnASuccessfulResponse() {
        server.enqueue(MockResponse.Builder().body("ok").build())
        Netstat.withTags("checkout", "v2") {
            client.newCall(Request.Builder().url(server.url("/tags")).build()).execute()
                .use { it.body.string() }
        }
        val row = awaitRow("/tags")
        assertEquals(setOf("checkout", "v2"), tagsOf(row.id))
    }

    @Test
    fun aMockedAnswerIsRecordedAndNeverReachesTheServer() {
        client.newCall(Request.Builder().url(server.url("/mock/answer")).build()).execute().use {
            assertEquals(503, it.code)
            assertEquals("Service Unavailable", it.message)
            assertEquals(listOf("1", "2"), it.headers("X-Many"))
            assertEquals("""{"why":"mock"}""", it.body.string())
        }
        assertEquals(0, server.requestCount)
        val row = awaitRow("/mock/answer")
        assertEquals(503, row.statusCode)
        assertEquals("""{"why":"mock"}""", bodyFile(row).readText())
        assertTrue(isMocked(row.id))
    }

    @Test
    fun aMockedFailureIsThrownAndRecorded() {
        try {
            client.newCall(Request.Builder().url(server.url("/mock/offline")).build()).execute().close()
            fail("the call went through")
        } catch (_: java.net.UnknownHostException) {
        }
        assertEquals(0, server.requestCount)
        val row = awaitRow("/mock/offline")
        assertEquals("failed", row.status)
        assertEquals("UnknownHostException", errorTypeOf(row.id))
        assertTrue(isMocked(row.id))
    }

    @Test
    fun aDelayedCallStillGetsTheServersAnswer() {
        server.enqueue(MockResponse.Builder().body("real").build())
        val started = System.nanoTime()
        client.newCall(Request.Builder().url(server.url("/mock/slow")).build()).execute().use {
            assertEquals("real", it.body.string())
        }
        assertTrue((System.nanoTime() - started) / 1_000_000 >= 300)
        assertTrue(isMocked(awaitRow("/mock/slow").id))
    }

    @Test
    fun cancellingEndsAMocksDelay() {
        val ended = CountDownLatch(1)
        val call = client.newCall(Request.Builder().url(server.url("/mock/hang")).build())
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = ended.countDown()
            override fun onResponse(call: Call, response: Response) = response.close()
        })
        Thread.sleep(200)
        call.cancel()
        assertTrue("still held", ended.await(3, TimeUnit.SECONDS))
    }

    @Test
    fun aMockForOneOperationLeavesTheOthersAlone() {
        server.enqueue(MockResponse.Builder().body("real").build())
        fun send(operation: String): String {
            val body = """{"operationName":"$operation","query":"query $operation { a }"}"""
                .toRequestBody("application/json".toMediaType())
            return client.newCall(Request.Builder().url(server.url("/mock/graphql")).post(body).build()).execute()
                .use { it.body.string() }
        }
        assertEquals("""{"data":null}""", send("SignIn"))
        assertEquals("real", send("Feed"))
        // What the server got is whole: looking for the operation did not use the body up.
        assertTrue(server.takeRequest().body!!.utf8().contains("Feed"))
    }

    @Test
    fun requestHeadersAreTheOnesSentOnTheWire() {
        server.enqueue(MockResponse.Builder().body("{}").build())
        val body = """{"a":1}""".toRequestBody("application/json".toMediaType())
        client.newCall(Request.Builder().url(server.url("/headers")).post(body).build()).execute()
            .use { it.body.string() }
        val row = awaitRow("/headers")
        // Added by OkHttp below the application layer; the app's request never had them.
        for (name in listOf("Host", "Content-Type", "Content-Length", "User-Agent")) {
            assertTrue("missing $name in ${row.requestHeaders}", row.requestHeaders.contains("\"$name\""))
        }
    }

    @Test
    fun responseBodyIsCappedOnDiskButReachesTheAppWhole() {
        val payload = "x".repeat(200 * 1024)
        server.enqueue(MockResponse.Builder().body(payload).build())
        val received = client.newCall(Request.Builder().url(server.url("/large")).build()).execute()
            .use { it.body.string() }
        assertEquals(payload.length, received.length)

        val row = awaitRow("/large")
        val seen = "status=${row.status} code=${row.statusCode} ref=${row.bodyRef} size=${row.size}"
        assertEquals(seen, MAX_BODY, row.size)
        assertEquals(seen, MAX_BODY, bodyFile(row).length())
    }

    @Test
    fun gzipBodyReachesTheAppIntactAndIsStoredInflated() {
        val payload = """{"message":"${"hello ".repeat(500)}"}"""
        val gzipped = Buffer().also { buffer ->
            GzipSink(buffer).buffer().use { it.writeUtf8(payload) }
        }
        server.enqueue(
            MockResponse.Builder()
                .addHeader("Content-Encoding", "gzip")
                .addHeader("Content-Type", "application/json")
                .body(gzipped)
                .build(),
        )
        val received = client.newCall(Request.Builder().url(server.url("/gzip")).build()).execute()
            .use { it.body.string() }
        assertEquals(payload, received)

        val row = awaitRow("/gzip")
        assertEquals(payload, bodyFile(row).readText())
        assertEquals(payload.length.toLong(), row.size)
    }

    @Test
    fun durationCoversTheBodyNotJustTheHeaders() {
        // 8 KB at 1 KB per 100 ms: about 0.8 s of transfer after the headers.
        server.enqueue(
            MockResponse.Builder()
                .body("y".repeat(8 * 1024))
                .throttleBody(1024, 100, TimeUnit.MILLISECONDS)
                .build(),
        )
        client.newCall(Request.Builder().url(server.url("/slow")).build()).execute()
            .use { it.body.string() }
        val row = awaitRow("/slow")
        assertTrue("duration ${row.durationMs} ms", row.durationMs >= 600)
    }

    @Test
    fun aRedirectedBodyClosedEarlyIsTimedToItsOwnHop() {
        server.enqueue(
            MockResponse.Builder().code(302).addHeader("Location", "/slow-target").body("moved").build(),
        )
        server.enqueue(
            MockResponse.Builder()
                .body("y".repeat(8 * 1024))
                .throttleBody(1024, 100, TimeUnit.MILLISECONDS)
                .build(),
        )
        client.newCall(Request.Builder().url(server.url("/slow-redirect")).build()).execute().use {
            it.body.source().readByteArray(5 * 1024)
        }
        val row = awaitRow("/slow-redirect", settle = true)
        // The call's event listener spans both hops and last saw a body end at the 302. Ending
        // there would time this at a few milliseconds; 5 KB at 1 KB per 100 ms takes 400.
        assertTrue("duration ${row.durationMs} ms", row.durationMs >= 350)
        assertNotNull(row.bodyClosedAt)
    }

    @Test
    fun aBodyClosedUnreadStillCompletesTheRow() {
        server.enqueue(MockResponse.Builder().body("never read").build())
        client.newCall(Request.Builder().url(server.url("/unread")).build()).execute().close()
        val row = awaitRow("/unread")
        assertEquals("complete", row.status)
        assertEquals(200, row.statusCode)
        // Recorded as unread, so the screen does not pass it off as an empty 200.
        assertEquals(0L, row.bodyClosedAt)
    }

    @Test
    fun aBodyAbandonedHalfwayRecordsWhereTheAppStopped() {
        server.enqueue(MockResponse.Builder().body("y".repeat(10_000)).build())
        client.newCall(Request.Builder().url(server.url("/partial")).build()).execute().use {
            it.body.source().readByteArray(4_000)
        }
        val row = awaitRow("/partial")
        val read = row.bodyClosedAt
        assertNotNull(read)
        // Okio reads ahead in segments, so the app can have pulled a little more than it asked for.
        assertTrue("closed at $read", read!! in 4_000L until 10_000L)
        assertEquals(read, row.size)
    }

    @Test
    fun readingExactlyContentLengthCountsAsTheWholeBody() {
        val payload = "z".repeat(3_000)
        server.enqueue(MockResponse.Builder().body(payload).build())
        client.newCall(Request.Builder().url(server.url("/exact")).build()).execute().use {
            // Never asks past the last byte, so the stream never reports its end.
            it.body.source().readByteArray(it.body.contentLength())
        }
        val row = awaitRow("/exact")
        assertEquals(null, row.bodyClosedAt)
        assertEquals(payload.length.toLong(), row.size)
    }

    @Test
    fun aHeadResponseCompletesWithoutTheAppTouchingIt() {
        server.enqueue(MockResponse.Builder().addHeader("Content-Length", "10").build())
        // Not closed: a HEAD has no body for the app to close, and the row must not wait for one.
        val response: Response = client.newCall(
            Request.Builder().url(server.url("/head")).head().build(),
        ).execute()
        val row = awaitRow("/head")
        assertEquals("complete", row.status)
        response.close()
    }

    @Test
    fun aRedirectIsRecordedAsTheResponseItLedTo() {
        server.enqueue(
            MockResponse.Builder().code(302).addHeader("Location", "/redirect-target").body("moved").build(),
        )
        server.enqueue(MockResponse.Builder().body("arrived").build())
        val received = client.newCall(Request.Builder().url(server.url("/redirect")).build()).execute()
            .use { it.body.string() }
        assertEquals("arrived", received)
        val row = awaitRow("/redirect", settle = true)
        // The whole row describes the final hop, not a mix with the 302 that led there.
        assertEquals(200, row.statusCode)
        assertEquals("complete", row.status)
        assertEquals("arrived".length.toLong(), row.size)
        assertEquals(null, row.bodyClosedAt)
        assertEquals("arrived", bodyFile(row).readText())
    }

    @Test
    fun aResponseServedFromTheCacheIsRecordedWithItsBody() {
        val dir = File(context.cacheDir, "capture-test-cache").apply { deleteRecursively() }
        val cache = Cache(dir, 1024L * 1024)
        val cachingClient = client.newBuilder().cache(cache).build()
        try {
            server.enqueue(
                MockResponse.Builder().addHeader("Cache-Control", "max-age=60").body("fresh copy").build(),
            )
            repeat(2) {
                cachingClient.newCall(Request.Builder().url(server.url("/cached")).build()).execute()
                    .use { assertEquals("fresh copy", it.body.string()) }
            }
            assertEquals("the second call never reached the server", 1, server.requestCount)

            // Never reaches the network layer, so the application layer records it.
            val row = awaitRow("/cached")
            assertEquals("complete", row.status)
            assertEquals(200, row.statusCode)
            assertEquals("fresh copy".length.toLong(), row.size)
            assertEquals("fresh copy", bodyFile(row).readText())
            assertEquals("cached rows", 2, rowsAt("/cached"))
        } finally {
            cache.delete()
        }
    }

    @Test
    fun aWebSocketIsOneRowWithRedactedHandshakeAndSentFrames() {
        server.enqueue(
            MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) {
                    webSocket.send(text)
                }

                // Answer the client's close, or neither side finishes closing and the server
                // cannot shut down.
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(code, null)
                }
            }).build(),
        )
        val echoed = CountDownLatch(1)
        val closed = CountDownLatch(1)
        val wsUrl = server.url("/socket").toString().replaceFirst("http", "ws")
        val socket = NetstatOkHttp.newWebSocket(
            client,
            Request.Builder().url(wsUrl).header("Authorization", "Bearer secret").build(),
            object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) {
                    echoed.countDown()
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    closed.countDown()
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                }
            },
        )
        socket.send("ping")
        assertTrue(echoed.await(5, TimeUnit.SECONDS))
        socket.close(1000, "bye")
        assertTrue("socket closed", closed.await(5, TimeUnit.SECONDS))

        val row = awaitRow("/socket", settle = true)
        assertTrue(row.url, row.url.startsWith("ws://"))
        assertTrue(row.requestHeaders, row.requestHeaders.contains("\"Authorization\":[\"**\"]"))
        assertFalse(row.requestHeaders, row.requestHeaders.contains("secret"))
        assertTrue(row.requestHeaders, row.requestHeaders.contains("Sec-WebSocket-Key"))
        assertEquals("only the connection row", 1, rowsAt("/socket"))
        assertTrue("sent frames", sentFrames(row.id) >= 1)
    }


    @Test
    fun aSocketThatDiesRightAfterTheHandshakeEndsFailed() {
        server.enqueue(
            MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    webSocket.cancel()
                }
            }).build(),
        )
        val failed = CountDownLatch(1)
        NetstatOkHttp.newWebSocket(client, wsRequest("/ws-dies"), object : WebSocketListener() {
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                failed.countDown()
            }
        })
        assertTrue("socket failed", failed.await(5, TimeUnit.SECONDS))

        val row = awaitRow("/ws-dies", settle = true)
        // The open write and the failure race on a multi-threaded scope; open must not win.
        assertEquals("failed", row.status)
        assertEquals(101, row.statusCode)
        assertNotNull(errorTypeOf(row.id))
    }

    @Test
    fun aRefusedHandshakeKeepsItsResponseAndFails() {
        server.enqueue(
            MockResponse.Builder().code(401).addHeader("WWW-Authenticate", "Bearer").body("no").build(),
        )
        val failed = CountDownLatch(1)
        NetstatOkHttp.newWebSocket(client, wsRequest("/ws-refused"), object : WebSocketListener() {
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                failed.countDown()
            }
        })
        assertTrue("socket failed", failed.await(5, TimeUnit.SECONDS))

        val row = awaitRow("/ws-refused", settle = true)
        assertEquals("failed", row.status)
        assertEquals(401, row.statusCode)
        assertTrue(responseHeadersOf(row.id), responseHeadersOf(row.id).contains("WWW-Authenticate"))
    }

    @Test
    fun closeFramesAreRecordedInBothDirections() {
        server.enqueue(
            MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, "ok")
                }
            }).build(),
        )
        val opened = CountDownLatch(1)
        val closed = CountDownLatch(1)
        val socket = NetstatOkHttp.newWebSocket(client, wsRequest("/ws-close"), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                opened.countDown()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                closed.countDown()
            }
        })
        assertTrue(opened.await(5, TimeUnit.SECONDS))
        socket.close(1000, "bye")
        assertTrue("socket closed", closed.await(5, TimeUnit.SECONDS))

        val row = awaitRow("/ws-close", settle = true)
        assertEquals("closed", row.status)
        val closes = framesOf(row.id).filter { it.subtype == "close" }
            .map { "${it.direction} ${it.closeCode} ${it.closeReason}" }
        assertEquals(listOf("sent 1000 bye", "received 1000 ok"), closes)
    }

    @Test
    fun framesSentBeforeTheHandshakeAreKeptInOrder() {
        server.enqueue(MockResponse.Builder().webSocketUpgrade(echoServer()).build())
        val echoed = CountDownLatch(3)
        val closed = CountDownLatch(1)
        val socket = NetstatOkHttp.newWebSocket(client, wsRequest("/ws-early"), object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                echoed.countDown()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                closed.countDown()
            }
        })
        // Queued by OkHttp before the 101 arrives; the row may not even exist yet.
        socket.send("a")
        socket.send("b")
        socket.send("c")
        assertTrue(echoed.await(5, TimeUnit.SECONDS))
        socket.close(1000, null)
        assertTrue("socket closed", closed.await(5, TimeUnit.SECONDS))

        val row = awaitRow("/ws-early", settle = true)
        val frames = framesOf(row.id).filter { it.subtype == "text" }
        assertEquals(listOf("a", "b", "c"), frames.filter { it.direction == "sent" }.map { it.preview })
        assertEquals(listOf("a", "b", "c"), frames.filter { it.direction == "received" }.map { it.preview })
    }

    @Test
    fun everyFrameBeforeTheCloseIsStoredInOrder() {
        val count = 200
        server.enqueue(
            MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    repeat(count) { webSocket.send("m$it") }
                    webSocket.close(1000, "done")
                }
            }).build(),
        )
        val closed = CountDownLatch(1)
        NetstatOkHttp.newWebSocket(client, wsRequest("/ws-burst"), object : WebSocketListener() {
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                closed.countDown()
            }
        })
        assertTrue("socket closed", closed.await(5, TimeUnit.SECONDS))

        val row = awaitRow("/ws-burst", settle = true)
        val received = framesOf(row.id).filter { it.direction == "received" && it.subtype == "text" }
        assertEquals((0 until count).map { "m$it" }, received.map { it.preview })
    }

    @Test
    fun graphQlWsFramesCarryTheirOperationName() {
        server.enqueue(
            MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (text.contains("\"subscribe\"")) {
                        webSocket.send("""{"id":"1","type":"next","payload":{"data":{"price":42}}}""")
                    }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(code, null)
                }
            }).build(),
        )
        val got = CountDownLatch(1)
        val closed = CountDownLatch(1)
        val socket = NetstatOkHttp.newWebSocket(client, wsRequest("/ws-graphql"), object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                got.countDown()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                closed.countDown()
            }
        })
        socket.send(
            """{"id":"1","type":"subscribe","payload":{"query":"subscription OnPrice { price }"}}""",
        )
        assertTrue(got.await(5, TimeUnit.SECONDS))
        socket.close(1000, null)
        assertTrue("socket closed", closed.await(5, TimeUnit.SECONDS))

        val row = awaitRow("/ws-graphql", settle = true)
        assertEquals("graphql-ws", kindOf(row.id))
        val labelled = framesOf(row.id).filter { it.subtype == "text" }
            .map { "${it.direction} ${it.label} ${it.name}" }
        assertEquals(listOf("sent subscribe OnPrice", "received next OnPrice"), labelled)
    }

    @Test
    fun aSmallBinaryFrameKeepsItsBytes() {
        val bytes = byteArrayOf(0, 1, 2, -1, 127)
        server.enqueue(
            MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    webSocket.send(ByteString.of(*bytes))
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(code, null)
                }
            }).build(),
        )
        val got = CountDownLatch(1)
        val closed = CountDownLatch(1)
        val socket = NetstatOkHttp.newWebSocket(client, wsRequest("/ws-binary"), object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                got.countDown()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                closed.countDown()
            }
        })
        assertTrue(got.await(5, TimeUnit.SECONDS))
        socket.close(1000, null)
        assertTrue("socket closed", closed.await(5, TimeUnit.SECONDS))

        val row = awaitRow("/ws-binary", settle = true)
        val frame = framesOf(row.id).single { it.subtype == "binary" }
        assertEquals(bytes.toList(), frame.payload?.toList())
        assertEquals(5L, frame.size)
        assertEquals(null, frame.bodyRef)
    }

    // --- reading back what was stored ---

    private class Row(
        val id: Long,
        val status: String,
        val statusCode: Int,
        val size: Long,
        val durationMs: Long,
        val bodyRef: String?,
        val requestHeaders: String,
        val url: String,
        val bodyClosedAt: Long?,
    )

    /**
     * The finished row for [path]. Capture completes asynchronously, so this polls. [settle] waits a
     * little longer once it is finished, for rows a second write can still change (a redirect's
     * final hop, a socket's close).
     */
    @Test
    fun aFactorySocketIsRecordedWithWhatItSendsFromInsideItsCallbacks() {
        server.enqueue(MockResponse.Builder().webSocketUpgrade(echoServer()).build())
        val firstEcho = CountDownLatch(1)
        val secondEcho = CountDownLatch(2)
        val closed = CountDownLatch(1)
        var callbackSocket: WebSocket? = null
        // What a STOMP or socket.io client does: it is handed a factory and never sees Netstat.
        val factory: WebSocket.Factory = NetstatOkHttp.webSocketFactory(client)
        val socket = factory.newWebSocket(wsRequest("/ws-factory"), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                callbackSocket = webSocket
                webSocket.send("from onOpen")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                firstEcho.countDown()
                secondEcho.countDown()
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                closed.countDown()
            }
        })
        assertTrue("first echo", firstEcho.await(5, TimeUnit.SECONDS))
        socket.send("from the app")
        assertTrue("second echo", secondEcho.await(5, TimeUnit.SECONDS))
        socket.close(1000, "bye")
        assertTrue("socket closed", closed.await(5, TimeUnit.SECONDS))

        // The app's callbacks get the socket the factory returned, not a second one.
        assertSame(socket, callbackSocket)
        val row = awaitRow("/ws-factory", settle = true)
        val text = framesOf(row.id).filter { it.subtype == "text" }
        assertEquals(listOf("from onOpen", "from the app"), text.filter { it.direction == "sent" }.map { it.preview })
        assertEquals(listOf("from onOpen", "from the app"), text.filter { it.direction == "received" }.map { it.preview })
    }

    @Test
    fun aOneShotUploadReachesTheServerAndIsSaidToBeMissing() {
        server.enqueue(MockResponse.Builder().body("ok").build())
        val source = Buffer().writeUtf8("only once")
        val body = object : RequestBody() {
            override fun contentType() = "text/plain".toMediaType()
            override fun contentLength() = 9L
            override fun isOneShot() = true
            override fun writeTo(sink: BufferedSink) { sink.writeAll(source) }
        }
        client.newCall(Request.Builder().url(server.url("/one-shot")).post(body).build()).execute().use { it.body.string() }
        assertEquals("only once", server.takeRequest().body?.utf8())
        val row = awaitRow("/one-shot")
        assertEquals("streaming", column(row.id, "SELECT bodyOmitted FROM http_requests WHERE transactionId = ?"))
    }

    @Test
    fun aStreamUploadOfUnknownLengthIsNotReadAhead() {
        server.enqueue(MockResponse.Builder().body("ok").build())
        // The usual wrapper around an InputStream: no length, and it forgets to say it is one-shot.
        val source = Buffer().writeUtf8("from a stream")
        val body = object : RequestBody() {
            override fun contentType() = "text/plain".toMediaType()
            override fun writeTo(sink: BufferedSink) { sink.writeAll(source) }
        }
        client.newCall(Request.Builder().url(server.url("/stream-upload")).post(body).build()).execute().use { it.body.string() }
        assertEquals("from a stream", server.takeRequest().body?.utf8())
        awaitRow("/stream-upload")
    }

    @Test
    fun aBodyThatFailsWhileCapturedDoesNotFailTheCall() {
        server.enqueue(MockResponse.Builder().body("ok").build())
        var writes = 0
        val body = object : RequestBody() {
            override fun contentType() = "text/plain".toMediaType()
            override fun contentLength() = 2L
            override fun writeTo(sink: BufferedSink) {
                if (writes++ == 0) throw IOException("not now")
                sink.writeUtf8("hi")
            }
        }
        client.newCall(Request.Builder().url(server.url("/flaky")).post(body).build()).execute().use { assertEquals("ok", it.body.string()) }
        val row = awaitRow("/flaky")
        assertEquals("failed", column(row.id, "SELECT bodyOmitted FROM http_requests WHERE transactionId = ?"))
    }

    @Test
    fun aUrlWithRawPunctuationIsRecordedAndCompletes() {
        server.enqueue(MockResponse.Builder().body("ok").build())
        val url = server.url("/find").toString() + "?q=a|b&f={x}"
        client.newCall(Request.Builder().url(url).build()).execute().use { it.body.string() }
        assertEquals("complete", awaitRow("/find").status)
    }

    @Test
    fun callerTagsReachAnEnqueuedCall() {
        server.enqueue(MockResponse.Builder().body("ok").build())
        val done = CountDownLatch(1)
        Netstat.withTags("async") {
            client.newCall(Request.Builder().url(server.url("/enqueued")).build()).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = done.countDown()
                override fun onResponse(call: Call, response: Response) {
                    response.use { it.body.string() }
                    done.countDown()
                }
            })
        }
        assertTrue(done.await(10, TimeUnit.SECONDS))
        assertEquals(setOf("async"), tagsOf(awaitRow("/enqueued").id))
    }

    @Test
    fun aRetryByAnInterceptorAboveKeepsTheTagsAndItsOwnTimings() {
        server.enqueue(MockResponse.Builder().code(401).body("expired").build())
        server.enqueue(MockResponse.Builder().body("ok").build())
        // Before configure(), where the docs send one that refreshes a token.
        val refreshing = OkHttpClient.Builder().addInterceptor { chain ->
            val first = chain.proceed(chain.request())
            if (first.code != 401) return@addInterceptor first
            first.use { it.body.string() }
            chain.proceed(chain.request().newBuilder().header("Authorization", "fresh").build())
        }
        val done = CountDownLatch(1)
        Netstat.withTags("async") {
            NetstatOkHttp.configure(refreshing).build()
                .newCall(Request.Builder().url(server.url("/refresh")).build()).enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) = done.countDown()
                    override fun onResponse(call: Call, response: Response) {
                        response.use { it.body.string() }
                        done.countDown()
                    }
                })
        }
        assertTrue(done.await(10, TimeUnit.SECONDS))

        val retry = awaitRow("/refresh")
        val first = retry.id - 1
        assertEquals(2, rowsAt("/refresh"))
        assertEquals(200, retry.statusCode)
        assertEquals("401", column(first, "SELECT statusCode FROM http_responses WHERE transactionId = ?"))
        fun timing(id: Long, phase: String) =
            column(id, "SELECT $phase FROM transaction_timings WHERE transactionId = ?")
        for (id in listOf(first, retry.id)) {
            assertEquals(setOf("async"), tagsOf(id))
            assertNotNull("no timing for $id", timing(id, "ttfbMs"))
        }
        assertNotNull(timing(first, "tcpMs"))
        assertNull("the retry reused the connection", timing(retry.id, "tcpMs"))
    }

    @Test
    fun aCutBodyIsMarkedWithItsRealSize() {
        server.enqueue(MockResponse.Builder().body("x".repeat(200 * 1024)).build())
        client.newCall(Request.Builder().url(server.url("/cut")).build()).execute().use { it.body.string() }
        val id = awaitRow("/cut").id
        assertEquals("1", column(id, "SELECT truncated FROM http_responses WHERE transactionId = ?"))
        assertEquals("204800", column(id, "SELECT fullSize FROM http_responses WHERE transactionId = ?"))

        server.enqueue(MockResponse.Builder().body("whole").build())
        client.newCall(Request.Builder().url(server.url("/whole")).build()).execute().use { it.body.string() }
        assertEquals("0", column(awaitRow("/whole").id, "SELECT truncated FROM http_responses WHERE transactionId = ?"))
    }

    @Test
    fun aCutGzipBodyStillSaysHowLargeItWas() {
        // One is small on the wire and only its inflated form is cut; the other is over the cap as it
        // arrives, so the end of the gzip stream is never stored.
        val random = java.util.Random(1)
        val bodies = mapOf(
            "/gzip-small" to "x".repeat(300_001),
            "/gzip-large" to String(CharArray(700_001) { ' ' + random.nextInt(90) }),
        )
        for ((path, text) in bodies) {
            val gzipped = Buffer().also { buffer -> GzipSink(buffer).buffer().use { it.writeUtf8(text) } }
            assertEquals(path == "/gzip-large", gzipped.size > MAX_BODY)
            server.enqueue(MockResponse.Builder().addHeader("Content-Encoding", "gzip").body(gzipped).build())
            val received = client.newCall(Request.Builder().url(server.url(path)).build()).execute().use { it.body.string() }
            assertEquals(text, received)
            val id = awaitRow(path).id
            assertEquals(path, "1", column(id, "SELECT truncated FROM http_responses WHERE transactionId = ?"))
            assertEquals(path, "${text.length}", column(id, "SELECT fullSize FROM http_responses WHERE transactionId = ?"))
        }
    }

    @Test
    fun aCallPausedHalfwayStillCompletes() {
        server.enqueue(MockResponse.Builder().body("ok").build())
        // Runs between the two layers: the row is open and the network layer has not seen the call.
        val pausing = client.newBuilder()
            .addInterceptor { chain -> setPaused(true); chain.proceed(chain.request()) }
            .build()
        try {
            pausing.newCall(Request.Builder().url(server.url("/paused")).build()).execute().use { it.body.string() }
            assertEquals("complete", awaitRow("/paused").status)
        } finally {
            setPaused(false)
        }
    }

    @Test
    fun anAppInterceptorThatThrowsEndsTheRow() {
        val throwing = client.newBuilder().addInterceptor { error("app bug") }.build()
        val thrown = runCatching {
            throwing.newCall(Request.Builder().url(server.url("/app-bug")).build()).execute()
        }.exceptionOrNull()
        assertEquals("app bug", thrown?.message)
        assertEquals("failed", awaitRow("/app-bug").status)
    }

    @Test
    fun anEventStreamIsAnOrdinaryBody() {
        val events = "event: tick\ndata: a\n\n: comment\n\ndata: b\n\n"
        server.enqueue(MockResponse.Builder().addHeader("Content-Type", "text/event-stream").body(events).build())
        client.newCall(Request.Builder().url(server.url("/events")).build()).execute().use { it.body.string() }
        val row = awaitRow("/events")
        assertEquals("complete", row.status)
        assertEquals(events, bodyFile(row).readText())
        assertNull(kindOf(row.id))
        assertEquals("0", column(row.id, "SELECT COUNT(*) FROM entries WHERE parentId = ?"))
    }

    @Test
    fun secretsAreHiddenInTheCaptureAndNotFromEitherSide() {
        val answer = """{"password":"from-server","ok":true}"""
        server.enqueue(MockResponse.Builder().addHeader("Content-Type", "application/json").body(answer).build())
        val body = """{"password":"from-app"}""".toRequestBody("application/json".toMediaType())
        val url = server.url("/login").toString() + "?access_token=in-url&x=1"
        client.newCall(Request.Builder().url(url).post(body).build()).execute().use { assertEquals(answer, it.body.string()) }
        val sent = server.takeRequest()
        assertEquals("""{"password":"from-app"}""", sent.body?.utf8())
        assertEquals("in-url", sent.url.queryParameter("access_token"))

        val row = awaitRow("/login")
        assertTrue(row.url, row.url.endsWith("?access_token=**&x=1"))
        assertEquals("""{"password":"**","ok":true}""", bodyFile(row).readText())
        val stored = listOf(
            "SELECT bodyPreview FROM http_requests WHERE transactionId = ?",
            "SELECT bodyPreview FROM http_responses WHERE transactionId = ?",
            "SELECT requestBody FROM transaction_search_content WHERE transactionId = ?",
            "SELECT responseBody FROM transaction_search_content WHERE transactionId = ?",
        ).map { column(row.id, it).orEmpty() }
        stored.forEach { assertTrue(it, "**" in it && "from-" !in it) }
    }

    /** The switch in the inspector's menu; internal to the core, which this module cannot see into. */
    private fun setPaused(value: Boolean) {
        Netstat::class.java.methods.first { it.name.startsWith("setPaused") }.invoke(Netstat, value)
    }

    private fun awaitRow(path: String, settle: Boolean = false): Row {
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            val row = readRow(path)
            if (row != null && row.status !in LIVE) {
                if (!settle) return row
                Thread.sleep(500)
                return readRow(path)!!
            }
            Thread.sleep(50)
        }
        fail("no finished row for $path: ${readRow(path)?.status}")
        error("unreachable")
    }

    private fun readRow(path: String): Row? = db { db ->
        db.rawQuery(
            """
            SELECT e.id, e.status, s.statusCode, s.size, s.durationMs, s.bodyRef, r.headers, r.url,
                s.bodyClosedAt
            FROM entries e
            JOIN http_requests r ON r.transactionId = e.id
            LEFT JOIN http_responses s ON s.transactionId = e.id
            WHERE e.parentId IS NULL AND r.path = ?
            ORDER BY e.id DESC LIMIT 1
            """.trimIndent(),
            arrayOf(path),
        ).use { c ->
            if (!c.moveToFirst()) return@use null
            Row(
                id = c.getLong(0),
                status = c.getString(1),
                statusCode = if (c.isNull(2)) 0 else c.getInt(2),
                size = if (c.isNull(3)) 0 else c.getLong(3),
                durationMs = if (c.isNull(4)) 0 else c.getLong(4),
                bodyRef = c.getString(5),
                requestHeaders = c.getString(6),
                url = c.getString(7),
                bodyClosedAt = if (c.isNull(8)) null else c.getLong(8),
            )
        }
    }

    private fun tagsOf(id: Long): Set<String> = db { db ->
        db.rawQuery("SELECT tag FROM transaction_tags WHERE transactionId = ?", arrayOf(id.toString()))
            .use { c -> buildSet { while (c.moveToNext()) add(c.getString(0)) } }
    }

    private fun rowsAt(path: String): Int = db { db ->
        db.rawQuery(
            "SELECT COUNT(*) FROM entries e JOIN http_requests r ON r.transactionId = e.id " +
                "WHERE e.parentId IS NULL AND r.path = ?",
            arrayOf(path),
        ).use { c -> c.moveToFirst(); c.getInt(0) }
    }

    private fun sentFrames(id: Long): Int = db { db ->
        db.rawQuery(
            "SELECT COUNT(*) FROM entries WHERE parentId = ? AND type = 'message' AND status = 'sent'",
            arrayOf(id.toString()),
        ).use { c -> c.moveToFirst(); c.getInt(0) }
    }

    private fun wsRequest(path: String): Request =
        Request.Builder().url(server.url(path).toString().replaceFirst("http", "ws")).build()

    /** Sends every text message back, and answers a close so both sides finish closing. */
    private fun echoServer() = object : WebSocketListener() {
        override fun onMessage(webSocket: WebSocket, text: String) {
            webSocket.send(text)
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(code, null)
        }
    }

    private class Frame(
        val direction: String,
        val subtype: String?,
        val preview: String?,
        val size: Long,
        val closeCode: Int?,
        val closeReason: String?,
        val label: String?,
        val name: String?,
        val bodyRef: String?,
        val payload: ByteArray?,
    )

    /** One connection's messages in the order the screens list them. */
    private fun framesOf(id: Long): List<Frame> = db { db ->
        db.rawQuery(
            "SELECT status, subtype, preview, size, closeCode, closeReason, label, name, bodyRef, payload " +
                "FROM entries WHERE parentId = ? AND type = 'message' ORDER BY timestamp, id",
            arrayOf(id.toString()),
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        Frame(
                            direction = c.getString(0),
                            subtype = c.getString(1),
                            preview = c.getString(2),
                            size = if (c.isNull(3)) 0 else c.getLong(3),
                            closeCode = if (c.isNull(4)) null else c.getInt(4),
                            closeReason = c.getString(5),
                            label = c.getString(6),
                            name = c.getString(7),
                            bodyRef = c.getString(8),
                            payload = if (c.isNull(9)) null else c.getBlob(9),
                        ),
                    )
                }
            }
        }
    }

    private fun column(id: Long, sql: String): String? = db { db ->
        db.rawQuery(sql, arrayOf(id.toString())).use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }

    private fun errorTypeOf(id: Long): String? = column(id, "SELECT errorType FROM entries WHERE id = ?")

    private fun isMocked(id: Long): Boolean = column(id, "SELECT mocked FROM entries WHERE id = ?") == "1"

    private fun kindOf(id: Long): String? = column(id, "SELECT kind FROM entries WHERE id = ?")

    private fun responseHeadersOf(id: Long): String =
        column(id, "SELECT headers FROM http_responses WHERE transactionId = ?").orEmpty()

    private fun bodyFile(row: Row): File {
        assertNotNull("no body stored", row.bodyRef)
        return File(File(context.filesDir, "netstat_bodies"), row.bodyRef!!)
    }

    private fun <T> db(block: (SQLiteDatabase) -> T): T {
        val path = context.getDatabasePath("netstat-db").path
        return SQLiteDatabase.openDatabase(path, null, SQLiteDatabase.OPEN_READONLY).use(block)
    }

    companion object {
        private const val MAX_BODY = 64L * 1024
        private const val MOCKS = """{"active":true,"rules":[
            {"id":"1","host":"*","path":"/mock/answer","code":503,"body":"{\"why\":\"mock\"}",
             "headers":{"Content-Type":["application/json"],"X-Many":["1","2"]}},
            {"id":"2","host":"*","path":"/mock/offline","failure":"no_network"},
            {"id":"3","host":"*","path":"/mock/slow","delayMs":300},
            {"id":"4","host":"*","path":"/mock/hang","delayMs":60000,"code":200},
            {"id":"5","host":"*","path":"/mock/graphql","operation":"SignIn","code":200,"body":"{\"data\":null}"}
        ]}"""
        private val LIVE = setOf("in_progress", "connecting", "open", "closing")
        private val context: Context get() = ApplicationProvider.getApplicationContext()

        @JvmStatic
        @BeforeClass
        fun initNetstat() {
            // As the inspector would have left them: the rules are read when Netstat starts.
            File(context.filesDir, "netstat_mocks.json").writeText(MOCKS)
            Netstat.init(context) {
                mockingEnabled = true
                maxBodySize = MAX_BODY
                redactHeaders = setOf("Authorization")
                showNotification = false
                redactQueryParams = setOf("access_token")
                redactBodyFields = setOf("password")
                // Host code inside the app's call: it must neither reach the app nor match.
                tagRules = listOf(TagRule("broken", predicate = { _, _ -> error("rule bug") }))
            }
        }
    }
}
