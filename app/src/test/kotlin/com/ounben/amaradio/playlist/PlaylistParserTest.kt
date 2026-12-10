package com.ounben.amaradio.playlist

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class PlaylistParserTest {

    @Test
    fun isHlsContent_detectsHlsMediaPlaylistServedUnderPlsUrl() {
        val srP2Body = """
            #EXTM3U
            #EXT-X-INDEPENDENT-SEGMENTS
            #EXT-X-VERSION:3
            #EXT-X-TARGETDURATION:6
            #EXT-X-MEDIA-SEQUENCE:280768633
            #EXTINF:6.4,
            280768/p2_128-280768633@300.ts
        """.trimIndent()

        assertTrue(PlaylistParser.isHlsContent("application/vnd.apple.mpegurl", srP2Body))
        assertTrue(PlaylistParser.isHlsContent(null, srP2Body))
        assertNull(PlaylistParser.parse("https://ljud1-cdn.sr.se/lc/p2/p2_128.pls", srP2Body))
    }

    @Test
    fun isHlsContent_detectsHlsPlaylistServedUnderM3uUrlWithoutExtractingSingleSegment() {
        val hlsInM3u = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-TARGETDURATION:8
            #EXTINF:7.04,
            https://cdn.example.com/live/seg001.ts
        """.trimIndent()

        assertTrue(PlaylistParser.isHlsContent("application/vnd.apple.mpegurl", hlsInM3u))
        assertNull(PlaylistParser.parse("https://cdn.example.com/live/stream.m3u", hlsInM3u))
    }

    @Test
    fun classicM3uWithAudioXMpegurl_isNotMisclassifiedAsHls() {
        val classicM3u = """
            #EXTM3U
            #EXTINF:-1,Classic Icecast Radio
            https://stream.example.com/live.mp3
        """.trimIndent()

        assertFalse(PlaylistParser.isHlsContent("audio/x-mpegurl", classicM3u))
        assertEquals(
            "https://stream.example.com/live.mp3",
            PlaylistParser.parse("https://stream.example.com/listen.m3u", classicM3u)
        )
    }

    @Test
    fun classicPls_isNotMisclassifiedAsHlsAndExtractsFile1() {
        val classicPls = """
            [playlist]
            NumberOfEntries=1
            File1=https://stream.example.com/radio.aac
            Title1=Example Radio
            Length1=-1
            Version=2
        """.trimIndent()

        assertFalse(PlaylistParser.isHlsContent("audio/x-scpls", classicPls))
        assertEquals(
            "https://stream.example.com/radio.aac",
            PlaylistParser.parse("https://stream.example.com/listen.pls", classicPls)
        )
    }
}
