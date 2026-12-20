package aam.netstat

import aam.netstat.api.Netstat

/**
 * A simulated graphql-ws session (the `graphql-transport-ws` protocol), reported through
 * [Netstat.openConnection] as a `websocket` connection. Nothing goes over the network: no public
 * server speaks graphql-ws reliably enough for a demo.
 *
 * Every message is left unlabelled on purpose, so the built-in graphql-ws labeler names them: the
 * type (`subscribe`, `next`, `ping`) becomes the label, and a `next` gets its operation's name
 * from the `subscribe` with the same id. That is what the inspector's mutes work on: "Hide
 * “pong”" hides the heartbeats, "Hide operation “OnPriceUpdate”" one subscription.
 */
internal fun simulateGraphQlWsSession(results: Int = 24, intervalMs: Long = 400) {
    val connection = Netstat.openConnection(
        url = "wss://api.example.com/graphql",
        protocol = "websocket",
        requestHeaders = mapOf(
            "Sec-WebSocket-Protocol" to listOf("graphql-transport-ws"),
            "Authorization" to listOf("Bearer demo-token"),
        ),
    )
    connection.opened(101, mapOf("Sec-WebSocket-Protocol" to listOf("graphql-transport-ws")))
    connection.sent("""{"type":"connection_init","payload":{"client":"netstat-demo"}}""")
    Thread.sleep(80)
    connection.received("""{"type":"connection_ack"}""")

    connection.sent(
        """{"id":"1","type":"subscribe","payload":{"operationName":"OnPriceUpdate",""" +
            """"query":"subscription OnPriceUpdate(${'$'}pair: String!) { price(pair: ${'$'}pair) { bid ask } }",""" +
            """"variables":{"pair":"EUR/GBP"}}}""",
    )
    connection.sent(
        """{"id":"2","type":"subscribe","payload":{"operationName":"OnOrderStatus",""" +
            """"query":"subscription OnOrderStatus { order { id status } }"}}""",
    )

    val statuses = listOf("accepted", "filled", "settled")
    repeat(results) { n ->
        Thread.sleep(intervalMs)
        val bid = "%.4f".format(0.8412 + n / 10_000.0)
        connection.received("""{"id":"1","type":"next","payload":{"data":{"price":{"bid":$bid,"ask":${bid}9}}}}""")
        // The order subscription reports three times, then the server completes it.
        if (n % 6 == 5 && n / 6 < statuses.size) {
            connection.received("""{"id":"2","type":"next","payload":{"data":{"order":{"id":"A-1042","status":"${statuses[n / 6]}"}}}}""")
            if (n / 6 == statuses.lastIndex) connection.received("""{"id":"2","type":"complete"}""")
        }
        // Heartbeats: the chatter a QA mutes first.
        if (n % 4 == 3) {
            connection.sent("""{"type":"ping"}""")
            connection.received("""{"type":"pong"}""")
        }
    }

    connection.sent("""{"id":"1","type":"complete"}""")
    connection.closed(1000, "Normal Closure")
}
