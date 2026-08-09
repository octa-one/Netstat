package aam.netstat.internal.util.textsearch

import aam.netstat.internal.util.textsearch.ChunkSource.Companion.STEP
import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

/**
 * A window of the file handed to the scan loop. The loop only ever touches [data] (a plain
 * `ByteArray`) — never a `ByteBuffer` — so the hot path stays monomorphic on ART.
 *
 * Local index `j` in `0 until validLen` maps to:
 *  - data byte at `data[from + j]`
 *  - absolute file byte offset `base + j`
 * A match starting at `j` is *owned* by this chunk (and emitted) only when `j < ownedLen`;
 * matches starting in the trailing `overlap` region are owned by the next chunk, which prevents
 * duplicate emission across the seam.
 */
internal class Chunk(
    val data: ByteArray,
    val from: Int,
    val validLen: Int,
    val ownedLen: Int,
    val base: Long,
)

/** One-shot forward cursor over a file's chunks for a single search (holds per-search scratch). */
internal interface ChunkReader {
    /** Next chunk, or `null` at end of file. */
    fun next(): Chunk?
}

/**
 * Provides file bytes to the scanner at the chunk level. This is the ONLY place the file-size
 * fork lives: below the threshold the whole file is a heap `ByteArray`; at or above it the file is
 * memory-mapped and each chunk is bulk-copied into a reusable scratch array. The scan loop and the
 * match semantics above are identical for both.
 *
 * Chunks step by [STEP] owned bytes and load an extra `overlap = needle.size - 1` trailing bytes so
 * a match straddling a boundary is fully present in exactly one chunk.
 */
internal interface ChunkSource : Closeable {
    val size: Long
    fun reader(overlap: Int): ChunkReader

    companion object {
        /** Owned bytes per chunk (~1 MB). */
        const val STEP: Int = 1 shl 20

        /** At or above this size the file is memory-mapped instead of read into the heap (~8 MB). */
        const val MMAP_THRESHOLD: Long = 8L shl 20

        fun open(file: File, mode: SourceMode): ChunkSource {
            val size = file.length()
            return when (mode) {
                SourceMode.HEAP -> HeapChunkSource(file, size)
                SourceMode.MMAP -> MappedChunkSource(file, size)
            }
        }

        fun defaultMode(size: Long): SourceMode =
            if (size >= MMAP_THRESHOLD) SourceMode.MMAP else SourceMode.HEAP
    }
}

/** Which buffer provider backs a searcher. Exposed so tests can force either over the same file. */
internal enum class SourceMode { HEAP, MMAP }

/** Bounds shared by both providers: owned/valid lengths for the chunk starting at [base]. */
private inline fun <T> withChunkBounds(
    size: Long,
    index: Int,
    overlap: Int,
    block: (base: Long, ownedLen: Int, validLen: Int) -> T,
): T? {
    val base = index.toLong() * ChunkSource.STEP
    if (base >= size) return null
    val remaining = size - base
    val ownedLen = minOf(ChunkSource.STEP.toLong(), remaining).toInt()
    val validLen = minOf(ChunkSource.STEP.toLong() + overlap, remaining).toInt()
    return block(base, ownedLen, validLen)
}

/** Below the threshold: the whole file lives in one heap array; chunks are zero-copy views of it. */
private class HeapChunkSource(file: File, override val size: Long) : ChunkSource {
    private var bytes: ByteArray? = if (size == 0L) ByteArray(0) else file.readBytes()

    override fun reader(overlap: Int): ChunkReader {
        val data = bytes ?: ByteArray(0)
        return object : ChunkReader {
            private var index = 0
            override fun next(): Chunk? = withChunkBounds(size, index, overlap) { base, ownedLen, validLen ->
                index++
                Chunk(data = data, from = base.toInt(), validLen = validLen, ownedLen = ownedLen, base = base)
            }
        }
    }

    override fun close() {
        bytes = null
    }
}

/**
 * At or above the threshold: map the file once and hold the mapping for the searcher's lifetime
 * (unmapping is non-deterministic on the JVM, so we never churn it). Each reader duplicates the
 * buffer for an independent position and bulk-copies each chunk into its own scratch array —
 * concurrent searches never share mutable state.
 */
private class MappedChunkSource(file: File, override val size: Long) : ChunkSource {
    private val raf: RandomAccessFile? = if (size == 0L) null else RandomAccessFile(file, "r")
    private val channel: FileChannel? = raf?.channel
    private val mapped: MappedByteBuffer? = channel?.map(FileChannel.MapMode.READ_ONLY, 0, size)

    override fun reader(overlap: Int): ChunkReader {
        val base = mapped ?: return EmptyReader
        val view = base.duplicate()
        val scratch = ByteArray(minOf(ChunkSource.STEP.toLong() + overlap, size).toInt())
        return object : ChunkReader {
            private var index = 0
            override fun next(): Chunk? = withChunkBounds(size, index, overlap) { chunkBase, ownedLen, validLen ->
                view.position(chunkBase.toInt())
                view.get(scratch, 0, validLen)
                index++
                Chunk(data = scratch, from = 0, validLen = validLen, ownedLen = ownedLen, base = chunkBase)
            }
        }
    }

    override fun close() {
        // Drop references and close the channel; the OS reclaims the mapping when the buffer is GC'd.
        channel?.close()
        raf?.close()
    }
}

private object EmptyReader : ChunkReader {
    override fun next(): Chunk? = null
}
