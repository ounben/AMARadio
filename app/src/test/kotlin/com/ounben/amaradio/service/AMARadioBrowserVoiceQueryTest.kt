package com.ounben.amaradio.service

import org.junit.jupiter.api.Assertions.assertEquals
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
    fun `trailing app name clause is removed as fallback`() {
        assertEquals(
            listOf("BBC 3 mit Test", "BBC 3"),
            AMARadioBrowser.voiceQueryCandidates("BBC 3 mit Test")
        )
        assertEquals(
            listOf("BBC 3 mit AMA Radio", "BBC 3"),
            AMARadioBrowser.voiceQueryCandidates("BBC 3 mit AMA Radio")
        )
        assertEquals(
            listOf("WCRB on AMA Radio", "WCRB"),
            AMARadioBrowser.voiceQueryCandidates("WCRB on AMA Radio")
        )
    }

    @Test
    fun `letters and digits are separated as fallback`() {
        assertEquals(listOf("bbc3", "bbc 3"), AMARadioBrowser.voiceQueryCandidates("bbc3"))
        assertEquals(
            listOf("bbc3 mit Test", "bbc 3 mit Test", "bbc3", "bbc 3"),
            AMARadioBrowser.voiceQueryCandidates("bbc3 mit Test")
        )
        assertEquals(listOf("99.5 WCRB"), AMARadioBrowser.voiceQueryCandidates("99.5 WCRB"))
    }

    @Test
    fun `spelled out letters are joined and tried first`() {
        assertEquals(listOf("WCRB", "W C R B"), AMARadioBrowser.voiceQueryCandidates("W C R B"))
        assertEquals(listOf("WC RB"), AMARadioBrowser.voiceQueryCandidates("WC RB"))
        assertEquals(
            listOf("WCRB mit Test", "W C R B mit Test", "WCRB", "W C R B"),
            AMARadioBrowser.voiceQueryCandidates("W C R B mit Test")
        )
    }

    @Test
    fun `query consisting only of a clause is kept`() {
        assertEquals(listOf("mit Test"), AMARadioBrowser.voiceQueryCandidates("mit Test"))
    }

    @Test
    fun `trailing app name clauses in additional languages are removed as fallback`() {
        assertEquals(
            listOf("France Inter sur AMA Radio", "France Inter"),
            AMARadioBrowser.voiceQueryCandidates("France Inter sur AMA Radio")
        )
        assertEquals(
            listOf("Radio Nacional con AMA Radio", "Radio Nacional"),
            AMARadioBrowser.voiceQueryCandidates("Radio Nacional con AMA Radio")
        )
        assertEquals(
            listOf("RAI Radio 1 su AMA Radio", "RAI Radio 1"),
            AMARadioBrowser.voiceQueryCandidates("RAI Radio 1 su AMA Radio")
        )
        assertEquals(
            listOf("NPO Radio 1 met AMA Radio", "NPO Radio 1"),
            AMARadioBrowser.voiceQueryCandidates("NPO Radio 1 met AMA Radio")
        )
        assertEquals(
            listOf("Antena 1 com AMA Radio", "Antena 1"),
            AMARadioBrowser.voiceQueryCandidates("Antena 1 com AMA Radio")
        )
        assertEquals(
            listOf("SR P3 med AMA Radio", "SR P 3 med AMA Radio", "SR P3", "SR P 3"),
            AMARadioBrowser.voiceQueryCandidates("SR P3 med AMA Radio")
        )
        assertEquals(
            listOf("RMF FM przez AMA Radio", "RMF FM"),
            AMARadioBrowser.voiceQueryCandidates("RMF FM przez AMA Radio")
        )
    }

    @Test
    fun `station name containing preposition is always tried unmodified first`() {
        assertEquals(
            listOf("Rock in Rio", "Rock"),
            AMARadioBrowser.voiceQueryCandidates("Rock in Rio")
        )
    }
}
