package com.ounben.amaradio.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class AMARadioBrowserVoiceQueryTest {

    @Test
    fun `plain query is returned unchanged`() {
        assertEquals(listOf("WCRB"), AMARadioBrowser.voiceQueryCandidates("WCRB"))
    }

    @Test
    fun `whitespace is normalised and empty query yields no candidates`() {
        assertEquals(listOf("WCRB"), AMARadioBrowser.voiceQueryCandidates("  WCRB "))
        assertEquals(emptyList<String>(), AMARadioBrowser.voiceQueryCandidates("   "))
    }

    @Test
    fun `app name and adjacent connector are removed in any language`() {
        // English & German
        assertTrue(AMARadioBrowser.voiceQueryCandidates("WCRB on AMA Radio").contains("WCRB"))
        assertTrue(AMARadioBrowser.voiceQueryCandidates("BBC 3 mit AMA Radio").contains("BBC 3"))
        assertEquals(listOf("BBC 3 AMARadio", "BBC 3"), AMARadioBrowser.voiceQueryCandidates("BBC 3 AMARadio"))

        // French, Spanish, Portuguese, Italian, Dutch, Polish
        assertTrue(AMARadioBrowser.voiceQueryCandidates("France Inter sur AMA Radio").contains("France Inter"))
        assertTrue(AMARadioBrowser.voiceQueryCandidates("Cadena SER en AMARadio").contains("Cadena SER"))
        assertTrue(AMARadioBrowser.voiceQueryCandidates("Antena 1 no AMARadio").contains("Antena 1"))
        assertTrue(AMARadioBrowser.voiceQueryCandidates("RAI Radio 1 su AMA Radio").contains("RAI Radio 1"))
        assertTrue(AMARadioBrowser.voiceQueryCandidates("NPO Radio 1 met AMA Radio").contains("NPO Radio 1"))
        assertTrue(AMARadioBrowser.voiceQueryCandidates("RMF FM przez AMARadio").contains("RMF FM"))

        // Russian, Arabic, Hindi, Turkish (postpositions & apostrophe suffixes)
        assertTrue(AMARadioBrowser.voiceQueryCandidates("Маяк в AMARadio").contains("Маяк"))
        assertTrue(AMARadioBrowser.voiceQueryCandidates("BBC 3 على AMARadio").contains("BBC 3"))
        assertTrue(AMARadioBrowser.voiceQueryCandidates("BBC 3 AMARadio ile").contains("BBC 3"))
        assertTrue(AMARadioBrowser.voiceQueryCandidates("AMARadio'da BBC 3").contains("BBC 3"))
        assertTrue(AMARadioBrowser.voiceQueryCandidates("AMARadio par BBC 3").contains("BBC 3"))
        assertTrue(AMARadioBrowser.voiceQueryCandidates("BBC 3 AMARadio par").contains("BBC 3"))

        // Japanese & Korean (leading app name, with and without space before particle)
        assertTrue(AMARadioBrowser.voiceQueryCandidates("AMARadioでBBC 3").contains("BBC 3"))
        assertTrue(AMARadioBrowser.voiceQueryCandidates("AMA Radio で BBC 3").contains("BBC 3"))
        assertTrue(AMARadioBrowser.voiceQueryCandidates("AMARadio에서 BBC 3").contains("BBC 3"))
        assertTrue(AMARadioBrowser.voiceQueryCandidates("AMARadio 에서 BBC 3").contains("BBC 3"))

        // Custom / debug app name passed dynamically
        assertTrue(AMARadioBrowser.voiceQueryCandidates("BBC 3 mit Testradio", "Testradio").contains("BBC 3"))
    }

    @Test
    fun `letters and digits are separated as fallback`() {
        assertEquals(listOf("bbc3", "bbc 3"), AMARadioBrowser.voiceQueryCandidates("bbc3"))
        assertTrue(AMARadioBrowser.voiceQueryCandidates("bbc3 on AMA Radio").containsAll(listOf("bbc3", "bbc 3")))
        assertEquals(listOf("99.5 WCRB"), AMARadioBrowser.voiceQueryCandidates("99.5 WCRB"))
    }

    @Test
    fun `spelled out letters are joined and tried first`() {
        assertEquals(listOf("WCRB", "W C R B"), AMARadioBrowser.voiceQueryCandidates("W C R B"))
        assertEquals(listOf("WC RB"), AMARadioBrowser.voiceQueryCandidates("WC RB"))
        val withApp = AMARadioBrowser.voiceQueryCandidates("W C R B on AMA Radio")
        assertEquals("WCRB on AMA Radio", withApp.first())
        assertTrue(withApp.contains("WCRB"))
    }

    @Test
    fun `trailing preposition clause fallback handles truncated or replaced app names`() {
        assertEquals(listOf("BBC 3 mit Test", "BBC 3"), AMARadioBrowser.voiceQueryCandidates("BBC 3 mit Test"))
        assertEquals(listOf("WCRB mit der App", "WCRB"), AMARadioBrowser.voiceQueryCandidates("WCRB mit der App"))
        assertEquals(listOf("Jazz on radio app", "Jazz"), AMARadioBrowser.voiceQueryCandidates("Jazz on radio app"))
        assertEquals(listOf("mit Test"), AMARadioBrowser.voiceQueryCandidates("mit Test"))
    }

    @Test
    fun `station names with prepositions or accented latin letters are tried unmodified first`() {
        assertEquals(listOf("Rock in Rio", "Rock"), AMARadioBrowser.voiceQueryCandidates("Rock in Rio"))
        assertEquals(listOf("Radio Münster"), AMARadioBrowser.voiceQueryCandidates("Radio Münster"))
        assertEquals(listOf("Café del Mar"), AMARadioBrowser.voiceQueryCandidates("Café del Mar"))
    }

    @Test
    fun `best match scoring resolves queries with foreign verbs or leftover words in any language`() {
        val stations = listOf(
            "BBC Radio 3",
            "Test FM",
            "WCRB Classical 99.5",
            "SWR3",
            "Радио Маяк",
            "Radio Eins"
        )

        // Arabic verb + preposition + app name
        val arabicTokens = AMARadioBrowser.extractBestMatchTokens("شغل BBC 3 على AMARadio")
        assertEquals("BBC Radio 3", AMARadioBrowser.selectBestMatchingStations(arabicTokens, stations) { it }.firstOrNull())

        // Japanese with attached particles and trailing verb (no spaces)
        val japaneseWcrb = AMARadioBrowser.extractBestMatchTokens("AMARadioでWCRBを再生")
        assertEquals("WCRB Classical 99.5", AMARadioBrowser.selectBestMatchingStations(japaneseWcrb, stations) { it }.firstOrNull())

        val japaneseBbc = AMARadioBrowser.extractBestMatchTokens("BBC 3 を再生")
        assertEquals("BBC Radio 3", AMARadioBrowser.selectBestMatchingStations(japaneseBbc, stations) { it }.firstOrNull())

        // Hindi verb
        val hindiTokens = AMARadioBrowser.extractBestMatchTokens("BBC 3 chalao")
        assertEquals("BBC Radio 3", AMARadioBrowser.selectBestMatchingStations(hindiTokens, stations) { it }.firstOrNull())

        // Turkish verb
        val turkishTokens = AMARadioBrowser.extractBestMatchTokens("WCRB çal")
        assertEquals("WCRB Classical 99.5", AMARadioBrowser.selectBestMatchingStations(turkishTokens, stations) { it }.firstOrNull())

        // Russian verb
        val russianTokens = AMARadioBrowser.extractBestMatchTokens("Маяк включи")
        assertEquals("Радио Маяк", AMARadioBrowser.selectBestMatchingStations(russianTokens, stations) { it }.firstOrNull())

        // German truncated debug app name ("BBC 3 mit Test" beats "Test FM" via 2 vs 1 token hits)
        val germanDebugTokens = AMARadioBrowser.extractBestMatchTokens("BBC 3 mit Test")
        assertEquals("BBC Radio 3", AMARadioBrowser.selectBestMatchingStations(germanDebugTokens, stations) { it }.firstOrNull())

        // German verb + letter-digit station name
        val germanVerbTokens = AMARadioBrowser.extractBestMatchTokens("Spiele SWR3")
        assertEquals("SWR3", AMARadioBrowser.selectBestMatchingStations(germanVerbTokens, stations) { it }.firstOrNull())
    }

    @Test
    fun `best match scoring rejects generic or unrelated queries to prevent false positives`() {
        val stations = listOf("Radio Eins", "Classic FM", "BBC Radio 3", "WCRB")

        val genericOnly = AMARadioBrowser.extractBestMatchTokens("Radio Xyzzy Nonexistent")
        assertEquals(emptyList<String>(), AMARadioBrowser.selectBestMatchingStations(genericOnly, stations) { it })

        val fmOnly = AMARadioBrowser.extractBestMatchTokens("FM Xyzzy Nonexistent")
        assertEquals(emptyList<String>(), AMARadioBrowser.selectBestMatchingStations(fmOnly, stations) { it })

        val unknown = AMARadioBrowser.extractBestMatchTokens("Xyzzy 99999 Nonexistent")
        assertEquals(emptyList<String>(), AMARadioBrowser.selectBestMatchingStations(unknown, stations) { it })
    }
}
