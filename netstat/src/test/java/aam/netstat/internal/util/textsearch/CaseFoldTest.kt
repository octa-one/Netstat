package aam.netstat.internal.util.textsearch

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/** Verifies the explicit ASCII + Cyrillic folding table, including the D0/D1 lead-byte flip. */
class CaseFoldTest {

    private fun fold(bytes: ByteArray): ByteArray {
        val out = ByteArray(bytes.size)
        for (i in bytes.indices) out[i] = CaseFold.foldByteAt(bytes, i, 0, bytes.size).toByte()
        return out
    }

    private fun fold(s: String): ByteArray = fold(s.toByteArray(Charsets.UTF_8))

    @Test
    fun ascii_upper_folds_to_lower() {
        assertArrayEquals("abcz".toByteArray(), fold("ABCZ"))
    }

    @Test
    fun ascii_lower_and_digits_unchanged() {
        assertArrayEquals("abc123".toByteArray(), fold("abc123"))
    }

    @Test
    fun cyrillic_first_range_D0_stays_D0() {
        // А–П (D0 90–D0 9F) fold to а–п (D0 B0–D0 BF): lead byte stays D0.
        assertArrayEquals("а".toByteArray(), fold("А"))
        assertArrayEquals("п".toByteArray(), fold("П"))
    }

    @Test
    fun cyrillic_second_range_flips_D0_to_D1() {
        // Р–Я (D0 A0–D0 AF) fold to р–я (D1 80–D1 8F): lead byte flips to D1.
        assertArrayEquals("р".toByteArray(), fold("Р"))
        assertArrayEquals("я".toByteArray(), fold("Я"))
        assertArrayEquals(byteArrayOf(0xD1.toByte(), 0x80.toByte()), fold("Р"))
        assertArrayEquals(byteArrayOf(0xD1.toByte(), 0x8F.toByte()), fold("Я"))
    }

    @Test
    fun yo_folds_across_lead_bytes() {
        // Ё (D0 81) -> ё (D1 91).
        assertArrayEquals("ё".toByteArray(), fold("Ё"))
        assertArrayEquals(byteArrayOf(0xD1.toByte(), 0x91.toByte()), fold("Ё"))
    }

    @Test
    fun already_lowercase_cyrillic_unchanged() {
        for (s in listOf("а", "п", "р", "я", "ё", "привет")) {
            assertArrayEquals(s.toByteArray(), fold(s))
        }
    }

    @Test
    fun full_alphabet_roundtrip_upper_equals_lower() {
        val upper = "АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯ"
        val lower = "абвгдеёжзийклмнопрстуфхцчшщъыьэюя"
        assertArrayEquals(lower.toByteArray(), fold(upper))
    }

    @Test
    fun mixed_ascii_cyrillic_string() {
        assertEquals(
            String(fold("Abc-Привет-Ёж"), Charsets.UTF_8),
            "abc-привет-ёж",
        )
    }
}
