package aam.netstat.internal.mock

import aam.netstat.api.NetstatConfig
import aam.netstat.internal.mock.MockForm.Field
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Which rule a call gets, what a typed form turns into, and what survives a restart. */
class MocksTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val file by lazy { File(folder.root, "mocks.json") }

    private fun controller(enabled: Boolean = true) = MocksController(
        MockStore(file),
        NetstatConfig().apply { mockingEnabled = enabled },
        CoroutineScope(Dispatchers.Unconfined),
    )

    private fun MocksController.idFor(method: String, url: String, body: String? = null): String? =
        find(method, url, "application/json") { body?.toByteArray() }?.id

    @Test
    fun `every condition has to fit`() {
        val mocks = controller()
        mocks.save(MockRule("a", "api.example.com", method = "GET", path = "/v1/users", code = 500))

        assertEquals("a", mocks.idFor("get", "https://API.example.com:8443/v1/users?page=2"))
        assertNull(mocks.idFor("POST", "https://api.example.com/v1/users"))
        assertNull(mocks.idFor("GET", "https://api.example.com/v1/users/7"))
        assertNull(mocks.idFor("GET", "https://example.com/v1/users"))
    }

    @Test
    fun `a star stands for any run of characters, none included`() {
        val mocks = controller()
        mocks.save(MockRule("a", "*.example.com", path = "/v*/users/*/posts*", code = 500))

        assertEquals("a", mocks.idFor("GET", "https://api.example.com/v2/users/7/posts"))
        assertEquals("a", mocks.idFor("GET", "https://api.example.com/v2/users/7/a/posts/9"))
        assertNull(mocks.idFor("GET", "https://example.com/v2/users/7/posts"))
        assertNull(mocks.idFor("GET", "https://api.example.com/v2/users/posts"))

        // The two ends may not share characters.
        mocks.save(MockRule("a", "*", path = "/aba*aba", code = 500))
        assertNull(mocks.idFor("GET", "https://h/aba"))
        assertEquals("a", mocks.idFor("GET", "https://h/abaaba"))
    }

    @Test
    fun `an operation is told by the body, which is read only when a rule needs it`() {
        val mocks = controller()
        val signIn = """{"operationName":"SignIn","query":"mutation SignIn { a }"}"""
        mocks.save(MockRule("plain", "a.com", code = 500))
        mocks.find("POST", "https://b.com/graphql", "application/json") { fail("read for nothing"); null }

        mocks.save(MockRule("op", "b.com", operation = "SignIn", code = 500))
        assertEquals("op", mocks.idFor("POST", "https://b.com/graphql", signIn))
        assertNull(mocks.idFor("POST", "https://b.com/graphql", signIn.replace("SignIn", "Feed")))
        assertNull(mocks.idFor("POST", "https://b.com/graphql", null))
    }

    @Test
    fun `the newest rule wins, and an edited one keeps its place`() {
        val mocks = controller()
        mocks.save(MockRule("old", "*", code = 500))
        mocks.save(MockRule("new", "*", code = 404))
        assertEquals("new", mocks.idFor("GET", "https://h/"))

        mocks.save(MockRule("old", "*", code = 501))
        assertEquals("new", mocks.idFor("GET", "https://h/"))
        mocks.setEnabled("new", false)
        assertEquals("old", mocks.idFor("GET", "https://h/"))
        mocks.setActive(false)
        assertNull(mocks.idFor("GET", "https://h/"))
    }

    @Test
    fun `rules survive a restart, and are not applied where mocking is off`() {
        val rule = MockRule(
            "a", "h", method = "GET", path = "/x", operation = "Op", delayMs = 5, code = 418,
            headers = mapOf("Set-Cookie" to listOf("a=1", "b=2")), body = "тело",
        )
        controller().save(rule)

        assertEquals(listOf(rule), controller().state.value.rules)
        assertTrue(controller(enabled = false).state.value.rules.isEmpty())
    }

    @Test
    fun `an unreadable file is no rules, not a crash`() {
        file.writeText("{\"rules\":[{")
        assertEquals(MockState(), controller().state.value)
    }

    @Test
    fun `a form reads back as it was typed`() {
        val form = MockForm(
            method = "POST", host = "h.com", path = "/a*", operation = "Op", code = "503",
            headers = "Set-Cookie: a=1\nSet-Cookie: b=2", body = "{}", delay = "250",
        )
        assertTrue(form.errors().isEmpty())
        val rule = form.toRule("id", enabled = true)
        assertEquals(mapOf("Set-Cookie" to listOf("a=1", "b=2")), rule.headers)
        assertEquals(form, formOf(rule))
        assertEquals("/a", form.copy(path = "a").toRule("id", true).path)
        assertNull(form.copy(path = " ").toRule("id", true).path)
    }

    @Test
    fun `only the chosen action reaches the rule`() {
        val form = MockForm(host = "h", body = "{}", delay = "10")
        val failing = form.copy(action = MockAction.Fail, failure = MockFailure.Timeout).toRule("id", true)
        assertNull(failing.code)
        assertEquals("", failing.body)
        assertTrue(failing.exception("h") is java.net.SocketTimeoutException)

        val delaying = form.copy(action = MockAction.Delay).toRule("id", true)
        assertNull(delaying.code)
        assertNull(delaying.exception("h"))
        assertEquals(10L, delaying.delayMs)
    }

    @Test
    fun `only a failure a mock can repeat is taken for one`() {
        assertEquals(MockFailure.NoNetwork, MockFailure.like("UnknownHostException"))
        assertEquals(MockFailure.Timeout, MockFailure.like("SocketTimeoutException"))
        assertEquals(MockFailure.Dropped, MockFailure.like("SocketException"))
        assertNull(MockFailure.like("SSLHandshakeException"))
        assertNull(MockFailure.like("ConnectException"))
        assertNull(MockFailure.like(null))
    }

    @Test
    fun `what OkHttp would refuse is refused in the form`() {
        fun blamed(form: MockForm) = form.errors().keys
        assertEquals(setOf(Field.Host), blamed(MockForm()))
        assertEquals(setOf(Field.Host), blamed(MockForm(host = "https://h.com")))
        assertEquals(setOf(Field.Host), blamed(MockForm(host = "h.com:8080")))
        assertEquals(setOf(Field.Path), blamed(MockForm(host = "h", path = "/a?b=1")))
        assertEquals(setOf(Field.Code), blamed(MockForm(host = "h", code = "101")))
        assertEquals(setOf(Field.Headers), blamed(MockForm(host = "h", headers = "Bad Name: x")))
        assertEquals(setOf(Field.Delay), blamed(MockForm(host = "h", delay = "soon")))
        assertEquals(setOf(Field.Delay), blamed(MockForm(host = "h", action = MockAction.Delay)))
        // Fields of an action that is not chosen are not on screen to be corrected.
        assertTrue(blamed(MockForm(host = "h", action = MockAction.Fail, code = "x")).isEmpty())
    }

    @Test
    fun `headers about the transfer and hidden values are not repeated`() {
        val captured = listOf("Content-Encoding" to "gzip", "content-length" to "5", "ETag" to "x", "Set-Cookie" to "**")
        assertEquals(listOf("ETag" to "x"), repeatableHeaders(captured))
    }

    @Test
    fun `indenting changes nothing but white space`() {
        assertEquals(
            "{\n  \"a\": [\n    1.50,\n    {}\n  ],\n  \"b\": \"x\\\"{, :\"\n}",
            indentJson("""{"a":[1.50,{ }],"b":"x\"{, :"}"""),
        )
        // Cut off mid-way: still every character of it.
        assertEquals("""{"a":[1,"b""", indentJson("""{"a":[1,"b""").filterNot { it.isWhitespace() })
    }

    @Test
    fun `more than one JSON value is left as it came`() {
        // Between two values the line break is what separates them, so it is not free to change.
        for (body in listOf("{\"a\":1}\n{\"b\":2}\n", "[1]\n[2]", "{\"a\":1}\n7", "1\n2", "\"a\"\n\"b\"")) {
            assertEquals(body, indentJson(body))
        }
        assertEquals("space around a single one is not a second", "{\n  \"a\": 1\n}", indentJson("\n {\"a\":1} \n"))
    }

    @Test
    fun `a rule's card says the call as the list does, and what it gets`() {
        assertEquals(
            RuleLook("GET", "200", "5 B · after 1.5 s", "/feed", "h.com"),
            MockRule("1", "h.com", method = "GET", path = "/feed", code = 200, body = "12345", delayMs = 1500).look(),
        )
        assertEquals(
            RuleLook("GQL", "Timeout", "", "SignIn", "POST /graphql, any host"),
            MockRule("2", "*", method = "POST", path = "/graphql", operation = "SignIn", failure = "timeout").look(),
        )
        // The server answers: there is no answer to show, only the wait.
        assertEquals(RuleLook("ANY", null, "after 800 ms", "h.com", "any path"), MockRule("3", "h.com", delayMs = 800).look())
        assertEquals("Every call", MockRule("4", "*", code = 500).look().title)
    }
}
