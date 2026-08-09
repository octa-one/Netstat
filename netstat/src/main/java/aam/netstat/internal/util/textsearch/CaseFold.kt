package aam.netstat.internal.util.textsearch

/**
 * Length-preserving, byte-level case folding for [FileTextSearcher].
 *
 * Folds only two alphabets, both of which keep their UTF-8 byte length when cased, so byte
 * offsets stay valid after folding:
 *  - ASCII `A`–`Z` (single byte).
 *  - Cyrillic `А`–`Я` / `Ё` (two bytes each): `D0 90`–`D0 AF`, plus `Ё` = `D0 81`.
 *
 * Cyrillic folding is not a per-byte function — `Р`–`Я` (`D0 A0`–`D0 AF`) fold to `р`–`я`
 * (`D1 80`–`D1 8F`), which flips the *lead* byte `D0`→`D1`. So folding a single byte needs its
 * pair partner: for a lead byte we look one byte forward, for a trailing byte one byte back.
 * The mapping is written out explicitly per the spec — no arithmetic guessing across the whole
 * codepage.
 *
 * Deliberately NOT handled (would change byte length and break the offset space):
 *  - General Unicode folding such as `ß`→`ss` or `İ`→`i̇`.
 *  - Any normalization (NFC/NFD) or locale-sensitive casing (Turkish dotless `ı` is out of scope).
 */
internal object CaseFold {

    /**
     * Folds the byte at [i] of [bytes] to its lowercase-canonical form, returned as an
     * unsigned int in `0..255`. [from] and [endExclusive] bound the window in which the
     * pair-partner lookup is allowed (a lead byte reads `i+1`, a trailing byte reads `i-1`);
     * a missing partner leaves the byte unchanged.
     */
    fun foldByteAt(bytes: ByteArray, i: Int, from: Int, endExclusive: Int): Int {
        val b = bytes[i].toInt() and 0xFF
        return when {
            // ASCII A-Z -> a-z
            b in 0x41..0x5A -> b or 0x20
            // Cyrillic lead byte: canonical lead depends on the trailing byte.
            b == 0xD0 || b == 0xD1 -> {
                val trail = if (i + 1 < endExclusive) bytes[i + 1].toInt() and 0xFF else -1
                foldLead(b, trail)
            }
            // UTF-8 continuation (trailing) byte: transform depends on the lead byte.
            b in 0x80..0xBF -> {
                val lead = if (i > from) bytes[i - 1].toInt() and 0xFF else -1
                foldTrail(lead, b)
            }
            else -> b
        }
    }

    /** Canonical lead byte for a 2-byte Cyrillic char given its (lead, trail). */
    private fun foldLead(lead: Int, trail: Int): Int {
        if (lead == 0xD0) {
            // Р–Я (D0 A0–D0 AF) -> р–я (D1 80–D1 8F): lead flips to D1.
            if (trail in 0xA0..0xAF) return 0xD1
            // Ё (D0 81) -> ё (D1 91): lead flips to D1.
            if (trail == 0x81) return 0xD1
            // А–П (D0 90–D0 9F) -> а–п (D0 B0–D0 BF): lead stays D0.
        }
        // Already-lowercase (D0 B0.., D1 80.., D1 91) and any D1 lead: unchanged.
        return lead
    }

    /** Canonical trailing byte for a 2-byte Cyrillic char given its (lead, trail). */
    private fun foldTrail(lead: Int, trail: Int): Int {
        if (lead == 0xD0) {
            if (trail in 0x90..0x9F) return trail + 0x20   // А–П -> а–п
            if (trail in 0xA0..0xAF) return trail - 0x20   // Р–Я -> р–я
            if (trail == 0x81) return 0x91                       // Ё  -> ё
        }
        return trail
    }
}
