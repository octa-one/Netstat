package aam.netstat.internal.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * GraphQL is inferred from payloads, so the tests that matter most are the negative ones: an
 * ordinary JSON API must not be relabelled a GraphQL operation because one of its fields happens
 * to be called `query`.
 */
class GraphQlParserTest {

    private fun request(json: String) = GraphQlParser.parseRequest("application/json", json.toByteArray())

    @Test
    fun `reads the operation type and name off the document`() {
        val parsed = request("""{"query":"query FeedItems(${'$'}page: Int!) { feed(page: ${'$'}page) { id } }"}""")
        assertEquals("query", parsed?.operationType)
        assertEquals("FeedItems", parsed?.operationName)
    }

    @Test
    fun `operationName wins over the name in the document`() {
        val parsed = request("""{"operationName":"Chosen","query":"query Other { a }"}""")
        assertEquals("Chosen", parsed?.operationName)
    }

    @Test
    fun `the shorthand form is a query with no name`() {
        val parsed = request("""{"query":"{ user { id } }"}""")
        assertEquals("query", parsed?.operationType)
        assertNull(parsed?.operationName)
    }

    @Test
    fun `a document behind fragments still resolves`() {
        val parsed = request("""{"query":"fragment F on User { id }\nquery Me { me { ...F } } "}""")
        assertEquals("query", parsed?.operationType)
        assertEquals("Me", parsed?.operationName)
    }

    @Test
    fun `variables are listed with their values rendered on one line`() {
        val parsed = request("""{"query":"query Q { a }","variables":{"page":1,"tags":["a","b"],"draft":false}}""")
        assertEquals(
            listOf("page" to "1", "tags" to "[\"a\", \"b\"]", "draft" to "false"),
            parsed?.variables,
        )
    }

    @Test
    fun `a search endpoint taking a query string is not GraphQL`() {
        assertNull(request("""{"query":"pizza","page":1}"""))
    }

    @Test
    fun `a body with neither a document nor a persisted hash is not GraphQL`() {
        assertNull(request("""{"variables":{"a":1}}"""))
    }

    @Test
    fun `a persisted query is recognised even with no document`() {
        val parsed = request("""{"extensions":{"persistedQuery":{"version":1,"sha256Hash":"abc"}}}""")
        assertNotNull(parsed)
        assertTrue(parsed!!.persisted)
        assertNull(parsed.document)
    }

    @Test
    fun `a batched request is described by its first operation`() {
        val parsed = request("""[{"query":"query A { a }"},{"query":"query B { b }"}]""")
        assertEquals("A", parsed?.operationName)
    }

    @Test
    fun `application graphql sends the bare document`() {
        val parsed = GraphQlParser.parseRequest("application/graphql", "mutation SignIn { ok }".toByteArray())
        assertEquals("mutation", parsed?.operationType)
        assertEquals("SignIn", parsed?.operationName)
    }

    @Test
    fun `mayBeGraphQl keeps non-POST and oversized bodies off the parse path`() {
        assertTrue(GraphQlParser.mayBeGraphQl("POST", "application/json", 100))
        assertFalse(GraphQlParser.mayBeGraphQl("GET", "application/json", 100))
        assertFalse(GraphQlParser.mayBeGraphQl("POST", "application/json", 0))
        assertFalse(
            GraphQlParser.mayBeGraphQl("POST", "application/json", GraphQlParser.MAX_INSPECT_BYTES + 1)
        )
        assertTrue(GraphQlParser.mayBeGraphQl("GET", "application/graphql", 0))
    }

    // --- responses ---

    @Test
    fun `an errors array is flattened to code, path and location`() {
        val errors = GraphQlParser.parseErrors(
            """
            {"data":{"signIn":null},"errors":[
              {"message":"Session expired","path":["signIn"],
               "locations":[{"line":2,"column":3}],
               "extensions":{"code":"UNAUTHENTICATED"}}]}
            """.trimIndent().toByteArray()
        )
        assertEquals(1, errors?.size)
        assertEquals("Session expired", errors!![0].message)
        assertEquals("UNAUTHENTICATED", errors[0].code)
        assertEquals("signIn", errors[0].path)
        assertEquals("line 2 : col 3", errors[0].location)
    }

    @Test
    fun `a clean GraphQL response parses to an empty list, not to null`() {
        val errors = GraphQlParser.parseErrors("""{"data":{"feed":[]}}""".toByteArray())
        assertEquals(emptyList<GraphQlParser.Error>(), errors)
    }

    @Test
    fun `a body that is not a GraphQL envelope gives null, which is not the same as no errors`() {
        assertNull(GraphQlParser.parseErrors("""{"items":[]}""".toByteArray()))
        assertNull(GraphQlParser.parseErrors("not json".toByteArray()))
        assertNull(GraphQlParser.parseErrors(ByteArray(0)))
    }

    // --- graphql-ws frames ---

    @Test
    fun `a subscribe frame carries its operation name and shows the document`() {
        val message = GraphQlParser.parseWsMessage(
            """{"id":"1","type":"subscribe","payload":{"query":"subscription OrderUpdates { orderUpdates { id } }"}}"""
        )
        assertEquals("subscribe", message?.type)
        assertEquals("1", message?.id)
        assertEquals("OrderUpdates", message?.operationName)
        assertTrue(message!!.preview!!.startsWith("subscription OrderUpdates"))
    }

    @Test
    fun `a next frame shows the payload rather than the envelope`() {
        val message = GraphQlParser.parseWsMessage("""{"id":"1","type":"next","payload":{"data":{"a":1}}}""")
        assertEquals("next", message?.type)
        assertNull(message?.operationName)
        assertEquals("""{"data": {"a": 1}}""", message?.preview)
    }

    @Test
    fun `an error frame shows the first message`() {
        val message = GraphQlParser.parseWsMessage("""{"id":"1","type":"error","payload":[{"message":"timed out"}]}""")
        assertEquals("timed out", message?.preview)
    }

    @Test
    fun `an ordinary JSON frame is not a graphql-ws message`() {
        assertNull(GraphQlParser.parseWsMessage("""{"type":"chat.message","text":"hi"}"""))
        assertNull(GraphQlParser.parseWsMessage("""{"event":"order.update"}"""))
        assertNull(GraphQlParser.parseWsMessage("plain text"))
        assertNull(GraphQlParser.parseWsMessage(null))
    }

    @Test
    fun `a large frame keeps its envelope however big its payload`() {
        val data = "x".repeat(300_000)
        val message = GraphQlParser.parseWsEnvelope("""{"id":"7","type":"next","payload":{"data":{"blob":"$data"}}}""")
        assertEquals("next", message?.type)
        assertEquals("7", message?.id)
    }

    @Test
    fun `a frame cut short by the capture cap still has its envelope`() {
        val rows = (1..2_000).joinToString(",")
        val whole = """{"type":"next","id":"3","payload":{"data":{"rows":[$rows]}}}"""
        val cut = whole.substring(0, 4_000)
        assertNull(GraphQlParser.parseWsMessage(cut))
        val message = GraphQlParser.parseWsEnvelope(cut)
        assertEquals("next", message?.type)
        assertEquals("3", message?.id)
    }

    @Test
    fun `the envelope scan finds fields written after the payload`() {
        val payload = "y".repeat(100_000)
        val message = GraphQlParser.parseWsEnvelope("""{"payload":{"data":"$payload"},"id":"9","type":"next"}""")
        assertEquals("next", message?.type)
        assertEquals("9", message?.id)
    }

    @Test
    fun `a large frame of some other protocol is not taken for graphql-ws`() {
        val big = "z".repeat(100_000)
        assertNull(GraphQlParser.parseWsEnvelope("""{"type":"chat.message","id":"1","text":"$big"}"""))
        assertNull(GraphQlParser.parseWsEnvelope("""{"event":"tick","data":"$big"}"""))
        assertNull(GraphQlParser.parseWsEnvelope("[1,2,3]"))
    }

    @Test
    fun `a small frame is read whole, with its operation name`() {
        val message = GraphQlParser.parseWsEnvelope(
            """{"id":"1","type":"subscribe","payload":{"query":"subscription OnPrice { price }"}}""",
        )
        assertEquals("subscribe", message?.type)
        assertEquals("OnPrice", message?.operationName)
    }
}
