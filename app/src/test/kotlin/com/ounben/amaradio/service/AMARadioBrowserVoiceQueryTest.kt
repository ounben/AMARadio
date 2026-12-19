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
        assertEquals(listOf("bb3"), AMARadioBrowser.voiceQueryCandidates("  bb3 "))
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
    fun `query consisting only of a clause is kept`() {
        assertEquals(listOf("mit Test"), AMARadioBrowser.voiceQueryCandidates("mit Test"))
    }
}
