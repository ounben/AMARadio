package com.ounben.amaradio.tv

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TvQrCodeGeneratorTest {

    @Test
    fun `format bits match ISO 18004 ECC Level L reference values`() {
        // Known ISO/IEC 18004 Annex C format strings for ECC Level L (01) and masks 0..7
        val expected = intArrayOf(
            0x77C4, // L, mask 0
            0x72F3, // L, mask 1
            0x7DAA, // L, mask 2
            0x789D, // L, mask 3
            0x662F, // L, mask 4
            0x6318, // L, mask 5
            0x6C41, // L, mask 6
            0x6976  // L, mask 7
        )
        for (mask in 0..7) {
            assertEquals(expected[mask], TvQrCodeGenerator.computeFormatBits(mask), "Mismatch for mask $mask")
        }
    }

    @Test
    fun `version bits match ISO 18004 Annex D reference values`() {
        assertEquals(0x07C94, TvQrCodeGenerator.computeVersionBits(7))
        assertEquals(0x085BC, TvQrCodeGenerator.computeVersionBits(8))
        assertEquals(0x09A99, TvQrCodeGenerator.computeVersionBits(9))
        assertEquals(0x0A4D3, TvQrCodeGenerator.computeVersionBits(10))
    }

    @Test
    fun `reed solomon remainder matches ISO 18004 Version 1-M test vector`() {
        // Standard V1-M ("HELLO WORLD" in alphanumeric) data codewords (16 bytes) -> 10 EC bytes
        val data = intArrayOf(32, 91, 11, 120, 209, 114, 220, 77, 67, 64, 236, 17, 236, 17, 236, 17)
            .map { it.toByte() }
            .toByteArray()
        val expectedEcc = intArrayOf(196, 35, 39, 119, 235, 215, 231, 226, 93, 23)
            .map { it.toByte() }
            .toByteArray()

        val divisor = TvQrCodeGenerator.rsComputeDivisor(10)
        val actualEcc = TvQrCodeGenerator.rsComputeRemainder(data, divisor)
        assertArrayEquals(expectedEcc, actualEcc)
    }

    @Test
    fun `encodes YouTube and MusicBrainz URLs with valid finder timing and dark modules`() {
        val urls = listOf(
            "https://www.youtube.com/results?search_query=Daft+Punk+-+Get+Lucky",
            "https://musicbrainz.org/search?query=Daft+Punk+-+Get+Lucky&type=recording",
            "https://www.discogs.com/search/?q=Kraftwerk+-+Autobahn&type=all",
            "https://bandcamp.com/search?q=" + "a".repeat(180) // triggers Version >= 7
        )

        for (url in urls) {
            val matrix = TvQrCodeGenerator.encode(url)
            assertNotNull(matrix, "Expected valid QR matrix for $url")
            val size = matrix!!.size
            assertTrue(size in 21..57 && (size - 17) % 4 == 0, "Unexpected QR size $size")

            // Top-left, top-right, bottom-left finder centers (3x3 dark core)
            for (dy in -1..1) {
                for (dx in -1..1) {
                    assertTrue(matrix.get(3 + dy, 3 + dx))
                    assertTrue(matrix.get(3 + dy, size - 4 + dx))
                    assertTrue(matrix.get(size - 4 + dy, 3 + dx))
                }
            }

            // Timing patterns (row 6 and col 6 between finders)
            for (i in 8 until size - 8) {
                assertEquals(i % 2 == 0, matrix.get(6, i), "Row timing mismatch at $i")
                assertEquals(i % 2 == 0, matrix.get(i, 6), "Col timing mismatch at $i")
            }

            // Fixed dark module at (size - 8, 8)
            assertTrue(matrix.get(size - 8, 8))

            // White separator around top-left finder
            for (i in 0..7) {
                assertFalse(matrix.get(7, i))
                assertFalse(matrix.get(i, 7))
            }
        }
    }

    @Test
    fun `empty input returns null and overly long input truncates safely`() {
        assertNull(TvQrCodeGenerator.encode(""))
        val hugeUrl = "https://musicbrainz.org/search?query=" + "ä".repeat(300)
        val matrix = TvQrCodeGenerator.encode(hugeUrl)
        assertNotNull(matrix)
        assertEquals(57, matrix!!.size) // Version 10 max
    }
}
