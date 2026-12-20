package aam.netstat.internal.ui.list

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The preset string is the one part of the inspector that leaves the device and comes back — from
 * a chat message, a ticket, a hand edit — so both directions are pinned down here rather than left
 * to the sheet that renders them.
 */
class PresetStringTest {

    @Test
    fun `writes the design's example`() {
        val filter = FilterState(
            methods = setOf("POST"),
            statusBuckets = setOf("4xx", "5xx"),
            includeTags = setOf("checkout"),
            minDuration = 500,
            host = "api.example.com",
        )
        assertEquals(
            "netstat:1;name=Checkout+debugging;method=POST;status=4xx,5xx;host=api.example.com;" +
                "dur>500ms;tag=checkout",
            filter.toPresetString("Checkout debugging"),
        )
    }

    @Test
    fun `reads the design's example`() {
        val result = parsePresetString(
            "netstat:1;name=Checkout+debugging;method=POST;status=4xx,5xx;tag=checkout;" +
                "dur>500ms;host=api.example.com",
        )
        assertEquals("Checkout debugging", result.name)
        assertTrue(result.problems.isEmpty())
        assertTrue(result.isApplicable)
        assertEquals(
            FilterState(
                methods = setOf("POST"),
                statusBuckets = setOf("4xx", "5xx"),
                includeTags = setOf("checkout"),
                minDuration = 500,
                host = "api.example.com",
            ),
            result.filter,
        )
        assertEquals(
            listOf(
                "method: POST",
                "status: 4xx",
                "status: 5xx",
                "tag: checkout",
                "duration > 500 ms",
                "host: api.example.com",
            ),
            result.applied,
        )
    }

    @Test
    fun `round-trips every field a preset can hold`() {
        val filter = FilterState(
            methods = setOf("PATCH"),
            statusCodeRange = 404..404,
            minDuration = 250,
            maxDuration = 2_000,
            minSize = 1024,
            maxSize = 5 * 1024 * 1024,
            host = "api.example.com",
            pathContains = "/v2/checkout",
            includeTags = setOf("checkout", "write"),
            excludeTags = setOf("noisy"),
            contentTypes = setOf("application/json", "xml"),
            kinds = setOf("graphql", "mqtt"),
            operationNames = setOf("FeedItems", "a,b"),
        )
        val parsed = parsePresetString(filter.toPresetString("Everything"))
        assertEquals("Everything", parsed.name)
        assertTrue(parsed.problems.toString(), parsed.problems.isEmpty())
        assertEquals(filter, parsed.filter)
    }

    /**
     * Tags enumerate in one clause, the way statuses do — one convention for every multi-value key.
     * The repeated form older strings carry still reads, and a tag holding a comma is not a
     * separator.
     */
    @Test
    fun `tags are written as one comma-separated clause`() {
        val filter = FilterState(includeTags = setOf("write", "checkout"), excludeTags = setOf("noisy", "flaky"))
        assertEquals("netstat:1;tag=checkout,write;-tag=flaky,noisy", filter.toPresetString())

        assertEquals(
            filter.includeTags,
            parsePresetString("netstat:1;tag=checkout;tag=write").filter.includeTags,
        )

        val comma = FilterState(includeTags = setOf("a,b"))
        assertEquals("netstat:1;tag=a%2Cb", comma.toPresetString())
        assertEquals(comma.includeTags, parsePresetString(comma.toPresetString()).filter.includeTags)
    }

    @Test
    fun `values keep their delimiters through encoding`() {
        val filter = FilterState(pathContains = "a;b=c+d%e", includeTags = setOf("two words"))
        val text = filter.toPresetString("Semi;colon = plus+")
        val parsed = parsePresetString(text)
        assertEquals("Semi;colon = plus+", parsed.name)
        assertEquals(filter, parsed.filter)
    }

    @Test
    fun `non-ascii survives`() {
        val filter = FilterState(pathContains = "/поиск")
        assertEquals(filter, parsePresetString(filter.toPresetString()).filter)
    }

    @Test
    fun `a bad value is an error and blocks the import`() {
        val result = parsePresetString("netstat:1;method=POST;status=2xxx;tag=checkout")
        assertEquals(listOf("method: POST", "tag: checkout"), result.applied)
        assertFalse(result.isApplicable)
        val error = result.errors.single()
        assertEquals("status: 2xxx", error.label)
        assertTrue(error.message.startsWith("status=2xxx is not a status class"))
    }

    @Test
    fun `the error span points at the value, not the clause`() {
        val text = "netstat:1;method=POST;status=2xxx;tag=checkout"
        val error = parsePresetString(text).errors.single()
        assertEquals("2xxx", text.substring(error.span.first, error.span.last + 1))
    }

    @Test
    fun `an unknown key only warns and is dropped`() {
        val result = parsePresetString("netstat:1;method=POST;frameType=binary;tag=checkout")
        assertEquals(listOf("method: POST", "tag: checkout"), result.applied)
        assertTrue(result.errors.isEmpty())
        assertTrue(result.isApplicable)
        val warning = result.warnings.single()
        assertEquals("frameType: binary", warning.label)
    }

    @Test
    fun `the design's broken string reports one of each`() {
        val result = parsePresetString(
            "netstat:1;name=Checkout+debugging;method=POST;status=2xxx;frameType=binary;tag=checkout",
        )
        assertEquals(listOf("method: POST", "tag: checkout"), result.applied)
        assertEquals(listOf("status: 2xxx"), result.errors.map { it.label })
        assertEquals(listOf("frameType: binary"), result.warnings.map { it.label })
        assertFalse(result.isApplicable)
    }

    @Test
    fun `a newer format version warns but still imports what it can`() {
        val result = parsePresetString("netstat:9;method=GET")
        assertEquals(listOf("method: GET"), result.applied)
        assertTrue(result.isApplicable)
        assertEquals(1, result.warnings.size)
    }

    @Test
    fun `text that is not a preset at all is rejected whole`() {
        listOf("", "hello", "method=POST", "https://example.com").forEach { text ->
            val result = parsePresetString(text)
            assertNull(text, result.name)
            assertTrue(text, result.applied.isEmpty())
            assertFalse(text, result.isApplicable)
            assertEquals(text, 1, result.errors.size)
        }
    }

    @Test
    fun `status can name an exact code or a range, but not both kinds`() {
        assertEquals(500..500, parsePresetString("netstat:1;status=500").filter.statusCodeRange)
        assertEquals(100..199, parsePresetString("netstat:1;status=1xx").filter.statusCodeRange)
        assertEquals(400..499, parsePresetString("netstat:1;status=400-499").filter.statusCodeRange)

        // 4xx AND exactly-500 matches nothing, so it is refused rather than imported empty.
        val mixed = parsePresetString("netstat:1;status=4xx,500")
        assertEquals(setOf("4xx"), mixed.filter.statusBuckets)
        assertNull(mixed.filter.statusCodeRange)
        assertEquals(listOf("status: 500"), mixed.errors.map { it.label })
    }

    /**
     * The same contradiction, split over two `status` clauses. Each one is innocent read on its
     * own, which is exactly why the check reads the filter being built rather than the clause.
     */
    @Test
    fun `status cannot mix a bucket and a range across two clauses`() {
        val bucketFirst = parsePresetString("netstat:1;status=4xx;status=200-204")
        assertEquals(setOf("4xx"), bucketFirst.filter.statusBuckets)
        assertNull(bucketFirst.filter.statusCodeRange)
        assertEquals(listOf("status: 200-204"), bucketFirst.errors.map { it.label })

        // Whichever came first is the one that survives.
        val rangeFirst = parsePresetString("netstat:1;status=200-204;status=4xx")
        assertEquals(200..204, rangeFirst.filter.statusCodeRange)
        assertTrue(rangeFirst.filter.statusBuckets.isEmpty())
        assertEquals(listOf("status: 4xx"), rangeFirst.errors.map { it.label })

        // Two ranges are the same problem: the second one is refused, not silently dropped.
        val twoRanges = parsePresetString("netstat:1;status=200-204;status=500")
        assertEquals(200..204, twoRanges.filter.statusCodeRange)
        assertEquals(listOf("status: 500"), twoRanges.errors.map { it.label })

        // Buckets remain OR-ed, in one clause or several — that pair is not a contradiction.
        val twoBuckets = parsePresetString("netstat:1;status=4xx;status=5xx")
        assertEquals(setOf("4xx", "5xx"), twoBuckets.filter.statusBuckets)
        assertTrue(twoBuckets.errors.isEmpty())
    }

    /**
     * A range that happens to line up with a bucket has to come back as a range. The two are
     * different filter fields, and the writer abbreviating one into the other would hand back a
     * preset that queries the same rows but is no longer equal to the one that was shared.
     */
    @Test
    fun `a range aligned with a bucket stays a range`() {
        val filter = FilterState(statusCodeRange = 200..299)
        assertEquals("netstat:1;status=200-299", filter.toPresetString())
        assertEquals(filter, parsePresetString(filter.toPresetString()).filter)

        val bucket = FilterState(statusBuckets = setOf("2xx"))
        assertEquals("netstat:1;status=2xx", bucket.toPresetString())
        assertEquals(bucket, parsePresetString(bucket.toPresetString()).filter)
    }

    @Test
    fun `durations and sizes accept the units a human would write`() {
        val f = parsePresetString("netstat:1;dur>1.5s;dur<2s;size>10kb;size<1mb").filter
        assertEquals(1500L, f.minDuration)
        assertEquals(2000L, f.maxDuration)
        assertEquals(10 * 1024L, f.minSize)
        assertEquals(1024 * 1024L, f.maxSize)
    }

    @Test
    fun `a bare number is milliseconds and bytes`() {
        val f = parsePresetString("netstat:1;dur>500;size>2048").filter
        assertEquals(500L, f.minDuration)
        assertEquals(2048L, f.minSize)
    }

    @Test
    fun `the wrong operator names the right one`() {
        assertEquals(
            "dur is a threshold — write dur>500ms or dur<500ms.",
            parsePresetString("netstat:1;dur=500ms").errors.single().message,
        )
        assertEquals(
            "method is not a threshold — write method=POST.",
            parsePresetString("netstat:1;method>POST").errors.single().message,
        )
    }

    @Test
    fun `whitespace and a trailing separator are tolerated`() {
        val result = parsePresetString(" netstat:1; method=POST ; tag=checkout; ")
        assertTrue(result.problems.toString(), result.problems.isEmpty())
        assertEquals(FilterState(methods = setOf("POST"), includeTags = setOf("checkout")), result.filter)
    }

    @Test
    fun `a clause without an operator is named in full`() {
        val result = parsePresetString("netstat:1;method=POST;nonsense")
        assertEquals(listOf("method: POST"), result.applied)
        assertEquals("nonsense", result.errors.single().label)
    }

    @Test
    fun `case is normalised where it does not matter`() {
        val f = parsePresetString("NETSTAT:1;METHOD=post;Status=4XX;PROTOCOL=GraphQL").filter
        assertEquals(setOf("POST"), f.methods)
        assertEquals(setOf("4xx"), f.statusBuckets)
        assertEquals(setOf("graphql"), f.kinds)
    }

    @Test
    fun `an empty value is an error rather than a silently empty filter`() {
        val result = parsePresetString("netstat:1;host=")
        assertTrue(result.applied.isEmpty())
        assertEquals("host has no value.", result.errors.single().message)
    }

    /**
     * A preset in `NetstatConfig` is written by the developer who also wrote the `init` block, so
     * the header that makes a shared string self-identifying is optional there.
     */
    @Test
    fun `a configured preset may omit the header`() {
        val bare = parseConfiguredPreset("method=POST;status=5xx;path=/checkout")
        assertTrue(bare.problems.toString(), bare.problems.isEmpty())
        assertEquals(
            FilterState(methods = setOf("POST"), statusBuckets = setOf("5xx"), pathContains = "/checkout"),
            bare.filter,
        )
        // A full string still reads the same, so a value pasted out of the Share sheet can be
        // dropped into the config unchanged.
        assertEquals(bare.filter, parseConfiguredPreset("netstat:1;method=POST;status=5xx;path=/checkout").filter)
    }

    @Test
    fun `a configured preset still reports its typos`() {
        val result = parseConfiguredPreset("method=POST;status=2xxx")
        assertEquals(listOf("method: POST"), result.applied)
        assertEquals(listOf("status: 2xxx"), result.errors.map { it.label })
        assertFalse(result.isApplicable)
    }

    @Test
    fun `an all-defaults filter writes just the header`() {
        assertEquals("netstat:1", FilterState().toPresetString())
        val parsed = parsePresetString("netstat:1")
        assertTrue(parsed.problems.isEmpty())
        // Nothing to apply — the sheet has no reason to offer an import.
        assertFalse(parsed.isApplicable)
    }

    @Test
    fun `a mute travels in the preset string and comes back the same`() {
        val filter = FilterState(
            methods = setOf("GET"),
            // A comma inside a path must stay one key, not split into two at the comma.
            mutedConnections = setOf("echo.websocket.org/", "api.example.com/ws/a,b"),
            mutedMessages = setOf("ka", "heartbeat"),
        )
        val string = filter.toPresetString()
        assertEquals(
            "netstat:1;method=GET;-conn=api.example.com/ws/a%2Cb,echo.websocket.org/;-msg=heartbeat,ka",
            string,
        )
        val parsed = parsePresetString(string)
        assertTrue(parsed.problems.toString(), parsed.problems.isEmpty())
        assertEquals(filter, parsed.filter)
    }

    @Test
    fun `a preset holding only mutes is still a preset`() {
        val parsed = parsePresetString("netstat:1;-msg=ka")
        assertTrue(parsed.isApplicable)
        assertEquals(listOf("-msg: ka"), parsed.applied)
    }

    @Test
    fun `a muted name travels in the preset string, topic characters included`() {
        // MQTT topics carry '/', wildcards and anything else a publisher chose, commas too.
        val filter = FilterState(mutedNames = setOf("OnPrice", "sensors/+/temp", "a,b#", "100% done"))
        val string = filter.toPresetString()
        assertTrue(string, string.contains(";-name="))
        val parsed = parsePresetString(string)
        assertTrue(parsed.problems.toString(), parsed.problems.isEmpty())
        assertEquals(filter, parsed.filter)
    }

    @Test
    fun `a connection protocol is a protocol filter, in any case`() {
        val result = parsePresetString("netstat:1;protocol=MQTT")
        assertTrue(result.errors.toString(), result.errors.isEmpty())
        assertEquals(setOf("mqtt"), result.filter.kinds)
        assertEquals("netstat:1;protocol=mqtt", result.filter.toPresetString())
        assertEquals(setOf("websocket"), parsePresetString("netstat:1;protocol=websocket").filter.kinds)
        assertEquals(setOf("socket.io"), parsePresetString("netstat:1;protocol=socket.io").filter.kinds)
        assertEquals(setOf("graphql"), parsePresetString("netstat:1;protocol=graphql").filter.kinds)
    }

    @Test
    fun `any protocol a connection can be stored under survives the round trip`() {
        for (protocol in listOf("grpc/stream", "mqtt 5", "socket.io", "a;b=c")) {
            val written = FilterState(kinds = setOf(protocol)).toPresetString()
            val read = parsePresetString(written)
            assertTrue("$written: ${read.errors}", read.errors.isEmpty())
            assertEquals(written, setOf(protocol), read.filter.kinds)
        }
        assertEquals(setOf("mqtt"), parsePresetString("netstat:1;protocol=+MQTT+").filter.kinds)
    }

    @Test
    fun `a protocol that names nothing is an error`() {
        val result = parsePresetString("netstat:1;protocol=+")
        assertFalse(result.isApplicable)
        assertTrue(result.errors.single().message.startsWith("protocol=+ names no protocol"))
    }

    @Test
    fun `every key of a set enumerates in one clause`() {
        val filter = FilterState(methods = setOf("POST", "GET"), kinds = setOf("mqtt", "graphql"))
        assertEquals("netstat:1;protocol=graphql,mqtt;method=GET,POST", filter.toPresetString())
        assertEquals(filter, parsePresetString(filter.toPresetString()).filter)

        val text = "netstat:1;method=GET,PO5T"
        val error = parsePresetString(text).errors.single()
        assertEquals("PO5T", text.substring(error.span.first, error.span.last + 1))
    }

    @Test
    fun `errors only reads as the status buckets, whatever the order`() {
        fun read(clauses: String) = parsePresetString("netstat:1;$clauses")
        assertEquals(setOf("4xx", "5xx", "failed"), read("error=true").filter.statusBuckets)
        assertEquals(listOf("errors only"), read("error=true").applied)
        assertEquals(setOf("2xx", "3xx"), read("error=false").filter.statusBuckets)
        assertEquals(setOf("5xx"), read("error=true;status=2xx,5xx").filter.statusBuckets)
        assertEquals(400..450, read("status=300-450;error=true").filter.statusCodeRange)
        assertFalse(read("status=2xx;error=true").isApplicable)
    }

    @Test
    fun `a preset saved when a filter held one value still loads`() {
        val old = """{"method":"POST","contentType":"json","hasError":true,"kind":"graphql","operationName":"Feed"}"""
        val filter = filterFromJson(old)
        assertEquals(
            FilterState(
                methods = setOf("POST"), contentTypes = setOf("json"), kinds = setOf("graphql"),
                operationNames = setOf("Feed"), statusBuckets = ERROR_BUCKETS,
            ),
            filter,
        )
        val several = filter.copy(methods = setOf("GET", "POST"))
        assertEquals(several, filterFromJson(several.toJson()))
    }

    @Test
    fun `another protocol drops the operation, which only GraphQL has`() {
        val filter = FilterState(kinds = setOf("graphql"), operationNames = setOf("Feed"))
        assertEquals(FilterState(kinds = setOf("graphql", "mqtt")), filter.withKindToggled("mqtt"))
        assertEquals(FilterState(), filter.withKindToggled("graphql"))
    }
}
