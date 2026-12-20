package aam.netstat.internal.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectionAddressTest {

    private fun parts(url: String) = ConnectionAddress.parse(url).let { listOf(it.scheme, it.host, it.path) }

    @Test
    fun aUrlWithSchemeAndHostSplits() {
        assertEquals(listOf("wss", "echo.example.com", "/socket"), parts("wss://echo.example.com/socket?x=1"))
        assertEquals(listOf("mqtt", "broker.example.com", ""), parts("mqtt://broker.example.com:1883"))
    }

    @Test
    fun anythingElseIsKeptWholeAsTheHostAndNeverThrows() {
        // URI reads this as the scheme "broker" with no host; an empty host would merge every such
        // connection under one mute key.
        assertEquals(listOf("", "broker:1883", ""), parts("broker:1883"))
        assertEquals(listOf("", "not a url", ""), parts("not a url"))
        assertEquals(listOf("", "", ""), parts(""))
    }

    @Test
    fun urlsJavaRefusesStillSplit() {
        assertEquals(listOf("wss", "my_host", "/a"), parts("wss://my_host/a"))
        assertEquals(listOf("https", "a.b", "/c|d/{id}"), parts("https://user@a.b:8443/c|d/{id}?q=a|b"))
    }

    @Test
    fun aRequestUrlWithoutAHostIsItsPathNotItsHost() {
        fun request(url: String) = ConnectionAddress.ofRequest(url).let { listOf(it.scheme, it.host, it.path) }
        assertEquals(listOf("https", "a.b", "/c"), request("https://a.b/c?x={y}"))
        assertEquals("", request("not a url")[1])
    }
}
