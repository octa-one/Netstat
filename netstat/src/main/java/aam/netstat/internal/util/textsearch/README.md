# FileTextSearcher — incremental text search over local body files

Search-as-you-type over a single local UTF-8 file, from a few KB up to ~50 MB. Powers the search
in `VirtualizedBodyViewer` (large / raw response bodies persisted by `BodyStorage`). Coroutines +
`Flow`, no third-party search libraries.

## Offset space

There is exactly **one** offset space: **byte offsets into the UTF-8 file**. Never UTF-16 string
indices. `search()` emits byte offsets, `lineNumberAt(offset)` consumes them, and the line index is
built in the same space. UTF-8 is self-synchronizing, so a byte-level match is always
codepoint-aligned — we never decode the haystack to match, only the small windows `lineText()`
needs for display. No second offset space is introduced anywhere.

## One algorithm, every size — the fork is confined to buffer provisioning

The match semantics are identical regardless of file size: one naive first-byte-skip scan over a
plain `ByteArray`, same case folding, same overlap handling. There is deliberately **no**
`String.contains` / `indexOf` fast path for small files — a size fork in the matching code would
produce different results above and below the threshold once case folding is involved.

The only size fork lives in `ChunkSource`, which just decides where the bytes come from:

| File size            | Provider            | How bytes reach the scanner                         |
|----------------------|---------------------|-----------------------------------------------------|
| `< 8 MB`             | `HeapChunkSource`   | whole file in one `ByteArray`; chunks are zero-copy views |
| `>= 8 MB` (`MMAP_THRESHOLD`) | `MappedChunkSource` | `FileChannel.map(READ_ONLY)` once, bulk-copied per chunk into a reusable scratch array |

The mapping is held for the searcher's lifetime (unmapping is non-deterministic on the JVM, so we
never churn it per query). The scan loop only ever sees a `ByteArray` — never a `ByteBuffer`, and
never a per-byte `ByteBuffer.get(i)` — so the hot path stays monomorphic on ART.

Chunks step by ~1 MB of *owned* bytes and load an extra `needle.size - 1` trailing bytes, so a match
straddling a boundary is fully present in exactly one chunk. A match is emitted only if it *starts*
in the chunk's owned region, which keeps offsets duplicate-free across the seam. The small-file case
is a single chunk with no seams. `close()` drops references and clears the line-index cache.

A parameterized test (`FileTextSearcherTest`) runs both providers over the same content and asserts
identical offset lists — the regression guard for the fork.

## Matching

Naive scan with a first-byte skip: find the next occurrence of `needle[0]`, then verify the rest.
No KMP. Boyer–Moore–Horspool is the sanctioned upgrade **iff** a benchmark on a real device shows
long needles are a hot path — none exists yet, so it isn't implemented. Overlapping matches are all
reported (`"aa"` in `"aaa"` → offsets 0 and 1).

Not implemented (explicitly out of scope, design left open to them): prefix refinement / candidate
reuse across queries, trigram index, any persisted index.

## Case folding — the documented limits

`ignoreCase` folds **ASCII and Cyrillic only**, on the fly, never as a folded shadow copy:

- ASCII `A`–`Z` → `| 0x20`.
- Cyrillic (2-byte, non-uniform): `А`–`П` (`D0 90`–`D0 9F`) → `а`–`п` (`D0 B0`–`D0 BF`, lead stays
  `D0`); `Р`–`Я` (`D0 A0`–`D0 AF`) → `р`–`я` (`D1 80`–`D1 8F`, **lead flips `D0`→`D1`**); `Ё`
  (`D0 81`) → `ё` (`D1 91`). Because the fold can flip the lead byte, it is not a per-byte function —
  `CaseFold.foldByteAt` looks at the pair partner (forward for a lead byte, back for a trailing
  byte). Written as an explicit table, not arithmetic guessing.

Both ranges are **length-preserving** under folding, so byte offsets stay valid. General Unicode
folding (`ß`→`ss`, `İ`), NFC/NFD normalization, and locale-sensitive casing (Turkish dotless `ı`) are
**out of scope** — they change byte length and would break the offset space.

## Query lifecycle

- Debounce ~120 ms and cancel the in-flight scan on the next keystroke (`VirtualizedBodyViewer` does
  this with a leading `delay` inside a `produceState` re-keyed on the query — equivalent to
  `flatMapLatest`).
- `ensureActive()` once per chunk (not per byte); `emit` is itself a cancellation point, so a
  cancelled collector stops promptly even mid-chunk.
- Single-threaded scan on `Dispatchers.Default`. Not parallelized — no device benchmark yet shows a
  scan exceeding ~150 ms. Offsets are emitted incrementally, never collected before emitting.
- A needle that encodes to zero bytes yields an empty flow.

## Line index

`LongArray` of line-start byte offsets, built lazily in one pass off the main thread on first use.
`lineNumberAt` is a binary search (1-based). `lineText` decodes only that line, stripping a trailing
`\n` or `\r\n`. Callers cap per-row length for display (`VirtualizedBodyViewer` truncates to 5 000
chars) so a single multi-megabyte line can't blow up a `Text` node.

## Deviations from the brief

- **min SDK is 28 here, not 24.** No behavioural change; `FileChannel.map` and everything used is
  available on 24+ regardless.
- `lineNumberAt` / `lineText` take **1-based** line numbers (line 1 = first line), matching how the
  viewer's gutter renders them. The offset space they consume is unchanged (byte offsets).
