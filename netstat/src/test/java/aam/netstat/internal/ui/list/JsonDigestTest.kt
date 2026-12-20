package aam.netstat.internal.ui.list

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What a list row says of a JSON payload, whole or cut. */
class JsonDigestTest {

    /** The no-break space between a name and its value reads as a plain one here. */
    private fun digest(json: String?) = jsonDigest(json, 400)?.text?.replace('\u00A0', ' ')

    private fun names(json: String) =
        jsonDigest(json, 400)?.let { said -> said.names.map { said.text.substring(it) } }

    @Test
    fun namesAreToldFromValues() {
        assertEquals(listOf("id", "type"), names("""{"id":7,"type":"id"}"""))
        assertEquals(listOf("2 items", "id"), names("""[{"id":1},{"id":2}]"""))
        assertEquals(listOf("code"), names("""{"error":{"code":7}}"""))
        // Cut inside a name, the name ends where the text does.
        assertEquals(listOf(0..0, 5..6), jsonDigest("""{"a":1,"long":2}""", 7)?.names)
    }

    @Test
    fun wrappersAreOpenedAndNumbersKeepTheirDigits() {
        assertEquals("bid 0.8430  ask 1e3", digest("""{"data": {"price": {"bid": 0.8430, "ask": 1e3}}}"""))
    }

    @Test
    fun plainValuesComeFirstAndSchemaKeysAreLeftOut() {
        assertEquals(
            "id 7  type edit  bot false  by null  meta {…}  tags 2 items",
            digest("""{"${'$'}schema":"/x/1.0.0","meta":{"uri":"u","n":1},"id":7,"tags":["a","b"],"type":"edit","bot":false,"by":null}"""),
        )
        assertEquals("\$ref a", digest("""{"${'$'}ref":"a"}"""))
    }

    @Test
    fun arraysSayTheirSizeAndTheirFirstItem() {
        assertEquals("2 items id 1", digest("""[{"id":1},{"id":2}]"""))
        assertEquals("1, 2, 3", digest("[1,2,3]"))
        assertEquals("errors 1 item", digest("""{"errors":[{"message":"no"}]}"""))
    }

    @Test
    fun aCutPayloadSaysWhatWasReadAndCountsNothing() {
        assertEquals("id 7  items […]", digest("""{"id":7,"items":[1,2,"th"""))
        assertEquals("bid 1", digest("""{"data":{"price":{"bid":1,"as"""))
        // 12 may have been 12345.
        assertEquals("id 7", digest("""{"id":7,"n":12"""))
        assertEquals("id 7", digest("""{"id":7,"name":"Ad"""))
    }

    @Test
    fun textIsOneLineAndBounded() {
        assertEquals("a x y  b \"\"", digest("{\"a\":\" x\\n  y \",\"b\":\"\"}"))
        assertEquals(10, jsonDigest("""{"a":"${"x".repeat(100)}"}""", 10)?.text?.length)
    }

    @Test
    fun textThatOnlyStartsLikeJsonIsNotSummedUp() {
        listOf("[12:00] server up", "[1] retrying", "[12:00] said \"hi", """{"a":1}{"b":2}""", "{\"a\":1}\n{\"b\":2}")
            .forEach { assertNull(it, digest(it)) }
    }

    @Test
    fun aLargePayloadIsReadOnlyAtItsStart() {
        val items = (1..500).joinToString(",") { """{"n":$it}""" }
        assertEquals("id 7  items […]", digest("""{"id":7,"items":[$items],"late":1}"""))
    }

    @Test
    fun anErrorKeepsItsName() {
        assertEquals("error  message no  code 7", digest("""{"error":{"code":7,"message":"no"}}"""))
    }

    @Test
    fun whatTellsRowsApartComesFirstAndIdsAndLinksLast() {
        assertEquals(
            "title Living people  type edit  ns 14  id 3577187251  url https://a.b/c",
            digest("""{"id":3577187251,"type":"edit","ns":14,"title":"Living people","url":"https://a.b/c"}"""),
        )
        assertEquals("on 2026-12-23  at 9  key 0b0e7c1a-53b2-4c3f-9d0e-1c2b3a4d5e6f",
            digest("""{"key":"0b0e7c1a-53b2-4c3f-9d0e-1c2b3a4d5e6f","on":"2026-12-23","at":9}"""))
    }

    @Test
    fun anErrorBodySaysWhyInItsOwnWords() {
        assertEquals("No such user", jsonErrorMessage("""{"code":7,"message":"No such user"}"""))
        assertEquals("Expired", jsonErrorMessage("""{"error":"invalid_grant","error_description":"Expired"}"""))
        assertEquals("invalid_grant", jsonErrorMessage("""{"error":"invalid_grant"}"""))
        assertEquals("Too long", jsonErrorMessage("""{"status":"error","errors":[{"field":"name","message":"Too long"}]}"""))
        assertEquals("Too long", jsonErrorMessage("""{"errors":["Too long"]}"""))
        listOf("{}", """{"code":7}""", "<html>", null).forEach { assertNull(it, jsonErrorMessage(it)) }
    }

    @Test
    fun whatIsNotAnObjectOrArrayIsLeftToTheCaller() {
        listOf(null, "", "hello", "12", "\"text\"", "{}", "[]", "{not json}", "[binary, 12 B]", "[[1,2],[3,4]]").forEach { assertNull(it, digest(it)) }
        assertNull(digest("[".repeat(5_000)))
    }
}
