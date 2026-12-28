package aam.netstat

import aam.netstat.api.ConnectionLabeler
import aam.netstat.api.LabeledConnection
import aam.netstat.api.MessageLabel
import aam.netstat.api.MessageLabeler
import aam.netstat.api.Netstat
import aam.netstat.internal.NetstatDelegateImpl
import aam.netstat.internal.data.TransactionRepository
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.fail
import java.util.concurrent.CopyOnWriteArrayList

/**
 * The one [Netstat.init] of the instrumentation process. Every test class that goes through the
 * public API shares it: each init builds a new component — a second Room instance on the same file,
 * a second IO scope, the startup repair run again — and the first one keeps running.
 */
internal object TestNetstat {
    const val LABELLED_PROTOCOL = "demo-labelled"

    /** (protocol, Client-Id) of every connection the labeler was offered. */
    val seenConnections = CopyOnWriteArrayList<Pair<String, String?>>()

    /** A host labeler for [LABELLED_PROTOCOL] only: "VERB subject …" → label VERB, name subject. */
    private val verbLabeler = object : MessageLabeler {
        override fun forConnection(connection: LabeledConnection): ConnectionLabeler? {
            seenConnections += connection.protocol to connection.header("client-id")
            if (connection.protocol != LABELLED_PROTOCOL) return null
            return ConnectionLabeler { message ->
                val words = message.text?.split(' ').orEmpty()
                if (words.size < 2) null else MessageLabel(words[0], words[1])
            }
        }
    }

    val repo: TransactionRepository get() = NetstatDelegateImpl.component.repository()

    @Synchronized
    fun ensureInitialized() {
        if (Netstat.isInitialized) return
        Netstat.init(ApplicationProvider.getApplicationContext()) {
            redactHeaders = setOf("Authorization")
            showNotification = false
            mockingEnabled = true
            messageLabelers = listOf(verbLabeler)
        }
    }

    /**
     * Empties the capture and waits until it stays empty. Not [Netstat.clearAll]: that launches the
     * wipe on the IO dispatcher, unordered against the next capture, so a row seeded straight after
     * could land first and be wiped. Twice empty, a beat apart, because a connection another test
     * left writing can still land a row after the first wipe.
     */
    fun clear() = runBlocking {
        val deadline = System.currentTimeMillis() + 10_000
        var emptyInARow = 0
        while (emptyInARow < 2) {
            if (System.currentTimeMillis() > deadline) fail("the capture never stayed empty")
            repo.clearAll()
            delay(200)
            emptyInARow = if (repo.dao.getAllTransactionIds().isEmpty()) emptyInARow + 1 else 0
        }
    }
}
