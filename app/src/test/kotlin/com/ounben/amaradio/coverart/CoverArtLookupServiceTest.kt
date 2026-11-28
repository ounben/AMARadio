package com.ounben.amaradio.coverart

import com.ounben.amaradio.station.live.StreamLiveInfo
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverArtLookupServiceTest {

    @Test
    fun streamLiveInfo_splitsUnicodeDashesLikeNrjModifierMinus() {
        val nrj = StreamLiveInfo(mapOf("StreamTitle" to "Rosa Linn \u02D7 SNAP"))
        assertTrue(nrj.hasArtistAndTrack())
        assertEquals("Rosa Linn", nrj.artist)
        assertEquals("SNAP", nrj.track)
        assertEquals("Rosa Linn - SNAP", nrj.title)

        val emDash = StreamLiveInfo(mapOf("StreamTitle" to "The Cure \u2014 Just Like Heaven"))
        assertTrue(emDash.hasArtistAndTrack())
        assertEquals("The Cure", emDash.artist)
        assertEquals("Just Like Heaven", emDash.track)
    }

    @Test
    fun placeholderAndInvalidMetadata_areSkipped() {
        assertTrue(CoverArtLookupService.isPlaceholderOrInvalid("Unknown", "Some Song"))
        assertTrue(CoverArtLookupService.isPlaceholderOrInvalid("Artist", "N/A"))
        assertTrue(CoverArtLookupService.isPlaceholderOrInvalid("---", "Track"))
        assertTrue(CoverArtLookupService.isPlaceholderOrInvalid("SomaFM", "https://somafm.com"))
        assertTrue(CoverArtLookupService.isPlaceholderOrInvalid("Indie Pop Rocks!", "Indie Pop Rocks!", "Indie Pop Rocks!"))
        assertTrue(CoverArtLookupService.isPlaceholderOrInvalid("A", "Song"))

        assertFalse(CoverArtLookupService.isPlaceholderOrInvalid("The Postal Service", "Such Great Heights", "Indie Pop Rocks!"))
    }

    @Test
    fun normalizeArtist_flipsTrailingArticlesAndStripsFeatures() {
        assertEquals("The Smiths", CoverArtLookupService.normalizeArtist("Smiths, The"))
        assertEquals("The Killers", CoverArtLookupService.normalizeArtist("Killers, The"))
        assertEquals("Daft Punk", CoverArtLookupService.normalizeArtist("Daft Punk feat. Pharrell Williams"))
        assertEquals("CHVRCHES", CoverArtLookupService.normalizeArtist("CHVRCHES ft. Robert Smith"))
        assertEquals("Phoenix", CoverArtLookupService.normalizeArtist("Phoenix (feat. Ezra Koenig)"))
    }

    @Test
    fun normalizeTitle_stripsRadioEditsCleanRemastersAndFeatures() {
        assertEquals("1901", CoverArtLookupService.normalizeTitle("1901 (Radio Edit)"))
        assertEquals("Mr. Brightside", CoverArtLookupService.normalizeTitle("Mr. Brightside (Clean)"))
        assertEquals("There Is a Light That Never Goes Out", CoverArtLookupService.normalizeTitle("There Is a Light That Never Goes Out - 2011 Remaster"))
        assertEquals("Get Lucky", CoverArtLookupService.normalizeTitle("Get Lucky (feat. Pharrell Williams) [Radio Edit]"))
        assertEquals("Bizarre Love Triangle", CoverArtLookupService.normalizeTitle("Bizarre Love Triangle - Single Version"))
    }

    @Test
    fun isGoodMatch_acceptsCloseMatchesAndRejectsWrongTracks() {
        // Exact & flipped article
        assertTrue(
            CoverArtLookupService.isGoodMatch(
                "Smiths, The", "There Is A Light That Never Goes Out (2011 Remaster)",
                "The Smiths", "There Is a Light That Never Goes Out"
            )
        )
        // Diacritics & ampersand
        assertTrue(
            CoverArtLookupService.isGoodMatch(
                "Sigur Ros", "Hoppipolla",
                "Sigur Rós", "Hoppípolla"
            )
        )
        // Leading "The" tolerance
        assertTrue(
            CoverArtLookupService.isGoodMatch(
                "Cure", "Just Like Heaven (Radio Edit)",
                "The Cure", "Just Like Heaven"
            )
        )

        // Punctuation/hyphen split tolerance ("N-Joi" vs "NJOI", "R.E.M." vs "REM")
        assertTrue(
            CoverArtLookupService.isGoodMatch(
                "N-Joi", "Anthem",
                "NJOI", "Anthem"
            )
        )
        assertTrue(
            CoverArtLookupService.isGoodMatch(
                "R.E.M.", "Losing My Religion",
                "REM", "Losing My Religion"
            )
        )

        // Wrong artist -> must reject!
        assertFalse(
            CoverArtLookupService.isGoodMatch(
                "The Smiths", "How Soon Is Now",
                "Love Spit Love", "How Soon Is Now"
            )
        )
        // Wrong track -> must reject!
        assertFalse(
            CoverArtLookupService.isGoodMatch(
                "The Smiths", "How Soon Is Now",
                "The Smiths", "This Charming Man"
            )
        )
    }

    @Test
    fun upgradeItunesArtworkUrl_rewrites100x100To600x600() {
        val raw = "https://is1-ssl.mzstatic.com/image/thumb/Music124/v4/aa/bb/cc/source/100x100bb.jpg"
        assertEquals(
            "https://is1-ssl.mzstatic.com/image/thumb/Music124/v4/aa/bb/cc/source/600x600bb.jpg",
            CoverArtLookupService.upgradeItunesArtworkUrl(raw)
        )
    }

    @Test
    fun providerFromPrefValue_defaultsToOff() {
        assertEquals(CoverArtProvider.OFF, CoverArtProvider.fromPrefValue(null))
        assertEquals(CoverArtProvider.OFF, CoverArtProvider.fromPrefValue("off"))
        assertEquals(CoverArtProvider.OFF, CoverArtProvider.fromPrefValue("unknown"))
        assertEquals(CoverArtProvider.MUSICBRAINZ, CoverArtProvider.fromPrefValue("musicbrainz"))
        assertEquals(CoverArtProvider.ITUNES, CoverArtProvider.fromPrefValue("itunes"))
        assertEquals(CoverArtProvider.AUTO, CoverArtProvider.fromPrefValue("auto"))
    }

    @Test
    fun itunesLookup_matchesNormalizedTrackAndCachesResult() = runBlocking {
        var callCount = 0
        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                callCount++
                val body = """
                    {
                      "resultCount": 2,
                      "results": [
                        {
                          "artistName": "Wrong Artist",
                          "trackName": "1901",
                          "artworkUrl100": "https://example.com/wrong/100x100bb.jpg"
                        },
                        {
                          "artistName": "Phoenix",
                          "trackName": "1901",
                          "artworkUrl100": "https://example.com/phoenix/100x100bb.jpg"
                        }
                      ]
                    }
                """.trimIndent()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val service = CoverArtLookupService(mockClient, "AMARadio/1.57 (test)")

        // First call queries iTunes, skips wrong artist, upgrades URL to 600x600bb
        val first = service.lookupCoverArtUrl(
            CoverArtProvider.ITUNES,
            "Phoenix",
            "1901 (Radio Edit)",
            "Indie Pop Rocks!"
        )
        assertEquals("https://example.com/phoenix/600x600bb.jpg", first)
        assertEquals(1, callCount)

        // Second call hits LRU cache -> zero extra HTTP requests
        val second = service.lookupCoverArtUrl(
            CoverArtProvider.ITUNES,
            "Phoenix",
            "1901",
            "Indie Pop Rocks!"
        )
        assertEquals("https://example.com/phoenix/600x600bb.jpg", second)
        assertEquals(1, callCount)

        // OFF provider never touches network
        val off = service.lookupCoverArtUrl(
            CoverArtProvider.OFF,
            "Daft Punk",
            "Around the World"
        )
        assertNull(off)
        assertEquals(1, callCount)
    }

    @Test
    fun musicBrainz503_retriesAndDoesNotFallbackToItunes() = runBlocking {
        var mbCalls = 0
        var itunesCalls = 0
        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val host = chain.request().url.host
                when (host) {
                    "musicbrainz.org" -> {
                        mbCalls++
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(503)
                            .message("Service Temporarily Unavailable")
                            .body("""{"error":"Your requests are exceeding the allowable rate limit."}""".toResponseBody("application/json".toMediaType()))
                            .build()
                    }
                    "itunes.apple.com" -> {
                        itunesCalls++
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body("""{"resultCount":0,"results":[]}""".toResponseBody("application/json".toMediaType()))
                            .build()
                    }
                    else -> error("Unexpected host: $host")
                }
            }
            .build()

        val service = CoverArtLookupService(mockClient, "AMARadio/1.57 ( https://github.com/ounben/AMARadio )")
        val result = service.lookupCoverArtUrl(CoverArtProvider.AUTO, "N-Joi", "Anthem")
        assertNull(result)
        assertEquals(2, mbCalls) // initial + 1 retry after 503 backoff
        assertEquals(0, itunesCalls) // must NOT fall back to iTunes on MusicBrainz 503
    }
}
