package aam.netstat.internal.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RedactorTest {

    private val redactor = Redactor(queryParams = setOf("access_token", "Key"), bodyFields = setOf("password", "card"))

    private fun json(text: String) = redactor.body(text.toByteArray(), "application/json")?.toString(Charsets.UTF_8)
    private fun form(text: String) =
        redactor.body(text.toByteArray(), "application/x-www-form-urlencoded; charset=utf-8")?.toString(Charsets.UTF_8)

    @Test
    fun urlParametersAreMaskedAndTheRestIsUntouched() {
        assertEquals("https://a.b/c?x=1&access_token=**&y=2", redactor.url("https://a.b/c?x=1&access_token=s3cret&y=2"))
        // Repeated, in another case, percent-encoded, and beside characters java.net.URI refuses.
        assertEquals("https://a.b/c?key=**&KEY=**", redactor.url("https://a.b/c?key=1&KEY=2"))
        assertEquals("https://a.b/{c}?access%5Ftoken=**&f=a|b", redactor.url("https://a.b/{c}?access%5Ftoken=s&f=a|b"))
        assertEquals("https://a.b/c?key=**#key=kept", redactor.url("https://a.b/c?key=1#key=kept"))
        for (same in listOf("https://a.b/c", "https://a.b/c?key", "https://a.b/c#?key=1", "https://a.b/c?monkey=1", "?")) {
            assertEquals(same, redactor.url(same))
        }
    }

    @Test
    fun jsonFieldsAreMaskedWhateverTheyHold() {
        assertEquals("""{"user":"a","password":"**"}""", json("""{"user":"a","password":"b"}"""))
        assertEquals("""{"password" : "**", "n":1}""", json("""{"password" : 12.5, "n":1}"""))
        assertEquals("""{"card":"**","n":1}""", json("""{"card":{"no":"4111","cvc":["}",1]},"n":1}"""))
        assertEquals("""[{"PassWord":"**"},{"password":"**"}]""", json("""[{"PassWord":null},{"password":true}]"""))
        assertEquals("""{"name":"é","password":"**"}""", json("""{"name":"é","password":"ü"}"""))
        assertEquals("""{"pass\u0077ord":"**"}""", json("""{"pass\u0077ord":"x"}"""))
    }

    @Test
    fun aFieldNameInsideAStringIsNotAField() {
        assertEquals(
            """{"note":"\"password\":1","password":"**"}""",
            json("""{"note":"\"password\":1","password":"x"}"""),
        )
        assertNull(json("""{"note":"password","list":["password"]}"""))
    }

    @Test
    fun aBodyCutInTheMiddleOfASecretStillLosesIt() {
        assertEquals("{\"a\":1,\"password\":\"**\"", json("{\"a\":1,\"password\":\"half a sec"))
        assertEquals("{\"card\":\"**\"", json("{\"card\":{\"no\":\"4111 11"))
        assertNull(json("{\"a\":1,\"passw"))
    }

    @Test
    fun aStrayQuoteOnOneLineDoesNotHideTheFieldsOfTheNext() {
        for (stray in listOf(": a \"comment", "data: 5\"", "data: \"", "\"\n:", "data: \"a\\")) {
            assertEquals("$stray\ndata: {\"password\":\"**\"}\n", json("$stray\ndata: {\"password\":\"x\"}\n"))
        }
    }

    @Test
    fun formsAreMaskedAndOtherBodiesLeftAlone() {
        assertEquals("user=a&password=**&x=1", form("user=a&password=b%26c&x=1"))
        assertNull(form("user=a"))
        assertNull(redactor.body("""{"password":"x"}""".toByteArray(), "application/octet-stream"))
        assertNull(Redactor(emptySet(), emptySet()).body("""{"password":"x"}""".toByteArray(), "application/json"))
    }

    @Test
    fun bytesThatAreNotUtf8SurviveAroundAMaskedField() {
        val before = byteArrayOf(0x22, 0xFF.toByte(), 0x22, 0x2C)
        val body = before + "\"password\":\"x\"".toByteArray()
        val expected = before + "\"password\":\"**\"".toByteArray()
        assertEquals(expected.toList(), redactor.body(body, "text/plain")?.toList())
    }
}
