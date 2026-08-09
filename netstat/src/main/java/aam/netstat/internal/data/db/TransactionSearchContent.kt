package aam.netstat.internal.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/**
 * The part of a transaction's searchable text that lives nowhere else: its bodies.
 *
 * URL, method and headers are already columns of `http_requests` / `http_responses`, so search
 * reads them from there — copying them here as well was two sources for one fact, free to drift.
 * Bodies are the exception: they are files, and a scan cannot open a file per row.
 *
 * There used to be an FTS4 index beside this, written on every capture and read by nothing. Reading
 * it would have been the other way to settle that, but FTS matches whole tokens and their prefixes,
 * and an inspector is searched for fragments — an id inside a JSON value, part of a header. The
 * scan keeps that meaning; the index only saved time the debounce saves anyway, and it cost a write
 * on the capture path, which for a library inside someone else's app is the wrong place to spend.
 */
@Entity(
    tableName = "transaction_search_content",
    foreignKeys = [ForeignKey(
        entity = EntryEntity::class,
        parentColumns = ["id"],
        childColumns = ["transactionId"],
        onDelete = ForeignKey.CASCADE,
    )],
)
internal data class TransactionSearchContent(
    @PrimaryKey val transactionId: Long,
    /**
     * The request body in full — or empty, when it was over `NetstatConfig.maxSearchableBodySize`.
     *
     * Whole or nothing, never a prefix. Indexing the first 8 KB of a 10 MB body was the worst of
     * both: a value at byte 40 000 reported "not found", while the truncated head still contributed
     * the low-value matches a large body always has.
     */
    val requestBody: String,
    val responseBody: String,
    /**
     * How many of the two bodies were too large to index (0–2). Recorded rather than derived from
     * the stored sizes, because the limit is configuration and can change after a capture — this
     * says what was actually done, which is what the search screen reports.
     */
    val omittedBodies: Int = 0,
)

