package com.ounben.amaradio.metadata

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.util.Locale

internal class TrackMetadataNormalizerTest {

    @Test
    fun normalize_extractsRichTrackFromTextJsonAndPrefersPresentOverFutureAndTit1() {
        val sampleJson = """
            {
              "songInfo": {
                "show": {
                  "prg_id": "39",
                  "prg_title": "Electric Ladyland",
                  "speakers": "Cecile B",
                  "image400": "https://cloud.radiofreccia.it/radiofreccia/speakers/400x400/cecile-b-square-rtl-play-afo1j.jpg"
                },
                "present": {
                  "class": "Music",
                  "duration": "370071",
                  "mus_art_id": "278",
                  "mus_art_name": "Lenny Kravitz",
                  "musArtGroupIds": null,
                  "mus_sng_id": "4326",
                  "mus_sng_title": "Thinking of You",
                  "mus_sng_itunesalbumname": "5",
                  "mus_sng_itunescoverbig": "https://cloud.rtl.it/Song/600x600/lenny-kravitz-thinking-of-you-ujwvx.jpg",
                  "artistMedia": null
                },
                "future": {
                  "class": "Music",
                  "duration": "285008",
                  "mus_sng_id": "11871",
                  "mus_art_name": "Kings of Leon",
                  "mus_sng_title": "Beautiful War"
                }
              }
            }
        """.trimIndent()

        val bundle = RawMetadataBundle(
            id3Grouping = "LENNY KRAVITZ - THINKING OF YOU",
            id3TextPayloads = listOf(sampleJson)
        )

        val result = TrackMetadataNormalizer.normalize(bundle, stationName = "Radiofreccia")
        assertNotNull(result)
        assertEquals(MetadataSource.ID3_JSON, result!!.source)
        assertEquals("Lenny Kravitz", result.artist)
        assertEquals("Thinking of You", result.track)
        assertEquals("Lenny Kravitz - Thinking of You", result.title)
        assertEquals("5", result.album)
        assertEquals(
            "https://cloud.rtl.it/Song/600x600/lenny-kravitz-thinking-of-you-ujwvx.jpg",
            result.artworkUrl
        )

        val liveInfo = result.toStreamLiveInfo()
        assertEquals("Lenny Kravitz", liveInfo.artist)
        assertEquals("Thinking of You", liveInfo.track)
        assertEquals("Lenny Kravitz - Thinking of You", liveInfo.title)
        assertEquals("5", liveInfo.album)
        assertEquals(
            "https://cloud.rtl.it/Song/600x600/lenny-kravitz-thinking-of-you-ujwvx.jpg",
            liveInfo.streamArtUrl
        )
    }

    @Test
    fun normalize_fallsBackToTit1GroupingWhenNoJsonPresent() {
        val bundle = RawMetadataBundle(
            id3Grouping = "LENNY KRAVITZ - THINKING OF YOU"
        )

        val result = TrackMetadataNormalizer.normalize(bundle, stationName = "Radiofreccia")
        assertNotNull(result)
        assertEquals(MetadataSource.ID3_GROUPING, result!!.source)
        assertEquals("LENNY KRAVITZ", result.artist)
        assertEquals("THINKING OF YOU", result.track)
        assertEquals("LENNY KRAVITZ - THINKING OF YOU", result.title)
    }

    @Test
    fun normalize_handlesStandardId3WithoutCorruptingDelimitersInArtistOrTrack() {
        val bundle = RawMetadataBundle(
            id3Artist = "AC/DC",
            id3Title = "Back in Black: Live - Remastered",
            id3Album = "Back in Black"
        )

        val result = TrackMetadataNormalizer.normalize(bundle, stationName = "Rock FM")
        assertNotNull(result)
        assertEquals(MetadataSource.ID3_STANDARD, result!!.source)
        assertEquals("AC/DC", result.artist)
        assertEquals("Back in Black: Live - Remastered", result.track)
        assertEquals("AC/DC - Back in Black: Live - Remastered", result.title)
        assertEquals("Back in Black", result.album)

        val liveInfo = result.toStreamLiveInfo()
        assertEquals("AC/DC", liveInfo.artist)
        assertEquals("Back in Black: Live - Remastered", liveInfo.track)
    }

    @Test
    fun normalize_handlesTxxxJsonAndKeyValuePayloads() {
        val jsonBundle = RawMetadataBundle(
            id3CustomFields = listOf(
                "now_playing" to """{"current":{"artist":{"name":"Daft Punk"},"title":"Digital Love","album":"Discovery","coverUrl":"https://cdn.example.com/art/discovery.png"},"next":{"artist":"Other","title":"Wrong"}}"""
            )
        )

        val jsonResult = TrackMetadataNormalizer.normalize(jsonBundle, stationName = "Electro Radio")
        assertNotNull(jsonResult)
        assertEquals(MetadataSource.ID3_JSON, jsonResult!!.source)
        assertEquals("Daft Punk", jsonResult.artist)
        assertEquals("Digital Love", jsonResult.track)
        assertEquals("Discovery", jsonResult.album)
        assertEquals("https://cdn.example.com/art/discovery.png", jsonResult.artworkUrl)

        val kvBundle = RawMetadataBundle(
            id3CustomFields = listOf(
                "artist" to "Pink Floyd",
                "title" to "Time",
                "album" to "The Dark Side of the Moon"
            )
        )
        val kvResult = TrackMetadataNormalizer.normalize(kvBundle, stationName = "Classic Rock")
        assertNotNull(kvResult)
        assertEquals(MetadataSource.ID3_CUSTOM, kvResult!!.source)
        assertEquals("Pink Floyd", kvResult.artist)
        assertEquals("Time", kvResult.track)
        assertEquals("The Dark Side of the Moon", kvResult.album)
    }

    @Test
    fun normalize_doesNotLeakFutureTrackWhenPresentIsCommercialOrEmpty() {
        val commercialJson = """
            {
              "songInfo": {
                "show": { "prg_title": "Morning Show" },
                "present": {
                  "class": "Commercial",
                  "mus_art_name": "",
                  "mus_sng_title": "Ad Break 123"
                },
                "future": {
                  "class": "Music",
                  "mus_art_name": "Kings of Leon",
                  "mus_sng_title": "Beautiful War"
                }
              }
            }
        """.trimIndent()

        val result = TrackMetadataNormalizer.normalize(
            RawMetadataBundle(id3TextPayloads = listOf(commercialJson)),
            stationName = "Radiofreccia"
        )
        assertNull(result)
    }

    @Test
    fun normalize_gracefullyIgnoresEmptyMalformedOversizedAndStationEchoPayloads() {
        // Completely empty (metadata-less stream)
        assertNull(TrackMetadataNormalizer.normalize(RawMetadataBundle(), stationName = "BBC Radio 1"))

        // Malformed / truncated JSON
        assertNull(
            TrackMetadataNormalizer.normalize(
                RawMetadataBundle(id3TextPayloads = listOf("""{"songInfo":{"present":{"mus_art_name":"Broken""")),
                stationName = "Test FM"
            )
        )

        // Oversized JSON (> 64 KB)
        val hugePayload = """{"title":"${"a".repeat(70_000)}"}"""
        assertNull(
            TrackMetadataNormalizer.normalize(
                RawMetadataBundle(id3TextPayloads = listOf(hugePayload)),
                stationName = "Test FM"
            )
        )

        // Station name echo and placeholder values
        assertNull(
            TrackMetadataNormalizer.normalize(
                RawMetadataBundle(id3Grouping = "Radiofreccia"),
                stationName = "radiofreccia"
            )
        )
        assertNull(
            TrackMetadataNormalizer.normalize(
                RawMetadataBundle(id3Title = "null", id3Artist = "   "),
                stationName = "Radiofreccia"
            )
        )
    }

    @Test
    fun normalizeMediaMetadata_usesWriterJsonFallbackWhenTitleAbsent() {
        val writerJson = """{"songInfo":{"present":{"mus_art_name":"Queen","mus_sng_title":"Under Pressure"}}}"""
        val result = TrackMetadataNormalizer.normalizeMediaMetadata(
            title = null,
            artist = null,
            album = null,
            artworkUri = null,
            writer = writerJson,
            stationName = "Classic Hits"
        )
        assertNotNull(result)
        assertEquals("Queen", result!!.artist)
        assertEquals("Under Pressure", result.track)
        assertEquals("Queen - Under Pressure", result.title)
    }

    @Test
    fun normalize_usesLocaleRootSafelyUnderTurkishLocale() {
        val originalLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"))
            val bundle = RawMetadataBundle(
                id3CustomFields = listOf(
                    "TITLE" to "Istanbul",
                    "ARTIST" to "They Might Be Giants"
                ),
                id3TextPayloads = listOf(
                    """{"songInfo":{"present":{"mus_art_name":"Ida","mus_sng_title":"Iris","mus_sng_itunescoverbig":"HTTPS://example.com/cover.jpg"}}}"""
                )
            )
            val result = TrackMetadataNormalizer.normalize(bundle, stationName = "INDIE FM")
            assertNotNull(result)
            assertEquals("Ida", result!!.artist)
            assertEquals("Iris", result.track)
            assertEquals("HTTPS://example.com/cover.jpg", result.artworkUrl)
        } finally {
            Locale.setDefault(originalLocale)
        }
    }

    @Test
    fun normalize_reportsDiagnosticsForMalformedOversizedAndNonTrackPayloads() {
        val diagnostics = mutableListOf<String>()

        assertNull(
            TrackMetadataNormalizer.normalize(
                RawMetadataBundle(id3TextPayloads = listOf("""{"songInfo":{"present":{"mus_art_name":"Broken""")),
                stationName = "Test FM",
                onDiagnostic = { diagnostics.add(it) }
            )
        )
        assertNull(
            TrackMetadataNormalizer.normalize(
                RawMetadataBundle(id3TextPayloads = listOf("""{"title":"${"x".repeat(70_000)}"}""")),
                stationName = "Test FM",
                onDiagnostic = { diagnostics.add(it) }
            )
        )
        assertNull(
            TrackMetadataNormalizer.normalize(
                RawMetadataBundle(
                    id3TextPayloads = listOf(
                        """{"songInfo":{"present":{"class":"Commercial","mus_sng_title":"Spot"}}}"""
                    )
                ),
                stationName = "Test FM",
                onDiagnostic = { diagnostics.add(it) }
            )
        )

        assertEquals(true, diagnostics.any { it.contains("Malformed JSON", ignoreCase = true) })
        assertEquals(true, diagnostics.any { it.contains("oversized JSON", ignoreCase = true) })
        assertEquals(true, diagnostics.any { it.contains("non-track", ignoreCase = true) })
    }
}
