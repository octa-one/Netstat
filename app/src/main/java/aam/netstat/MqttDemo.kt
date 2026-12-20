package aam.netstat

import aam.netstat.api.Netstat
import android.app.Service
import android.content.Intent
import android.os.IBinder
import kotlin.concurrent.thread

/**
 * A simulated MQTT session, reported through [Netstat.openConnection]: what an adapter for a
 * client Netstat has no interceptor for would do. Nothing goes over the network. Control packets
 * are small binary messages labelled with their packet type, and every PUBLISH is named by its
 * topic, so the inspector can mute one topic with "Hide “prices/eur”".
 *
 * [source] goes into the payloads so the two entry points can be told apart in the inspector.
 */
internal fun simulateMqttSession(source: String, publishes: Int = 20, intervalMs: Long = 500) {
    val connection = Netstat.openConnection(
        url = "mqtt://broker.example.com:1883/",
        protocol = "MQTT",
        requestHeaders = mapOf("Authorization" to listOf("Bearer demo-token")),
    )
    // CONNECT / CONNACK: fixed headers of real MQTT 3.1.1 packets, trimmed.
    connection.sent(byteArrayOf(0x10, 0x0C, 0x00, 0x04, 0x4D, 0x51, 0x54, 0x54, 0x04, 0x02, 0x00, 0x3C), label = "CONNECT")
    Thread.sleep(120)
    connection.received(byteArrayOf(0x20, 0x02, 0x00, 0x00), label = "CONNACK")
    connection.opened()

    val topics = listOf("prices/eur", "prices/usd", "alerts")
    topics.forEachIndexed { i, topic ->
        connection.sent(byteArrayOf(0x82.toByte(), 0x05, 0x00, (i + 1).toByte(), 0x00), label = "SUBSCRIBE", name = topic)
        connection.received(byteArrayOf(0x90.toByte(), 0x03, 0x00, (i + 1).toByte(), 0x00), label = "SUBACK", name = topic)
    }

    repeat(publishes) { n ->
        Thread.sleep(intervalMs)
        val topic = if (n % 7 == 6) "alerts" else topics[n % 2]
        val body = if (topic == "alerts") {
            """{"level":"warn","message":"Spread widened","seq":$n,"from":"$source"}"""
        } else {
            """{"pair":"${topic.substringAfter('/').uppercase()}/GBP","bid":${0.84 + n / 1000.0},"seq":$n,"from":"$source"}"""
        }
        connection.received(body, label = "PUBLISH", name = topic)
        if (n % 5 == 4) connection.sent(byteArrayOf(0xC0.toByte(), 0x00), label = "PINGREQ")
    }

    connection.sent(byteArrayOf(0xE0.toByte(), 0x00), label = "DISCONNECT")
    connection.closed(reason = "Client disconnected")
}

/**
 * Runs [simulateMqttSession] in the `:svc` process (see the manifest), to show that a connection
 * recorded by another process of the app appears in the inspector live: each process has its own
 * Netstat, writing to the one database, and the list refreshes across processes.
 */
class MqttDemoService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        thread(name = "mqtt-demo") {
            runCatching { simulateMqttSession(source = "svc process", publishes = 30, intervalMs = 700) }
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }
}
