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
    fun autoMode_prefersItunesAndSkipsMusicBrainzOnHit() = runBlocking {
        var itunesCalls = 0
        var mbCalls = 0
        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                when (chain.request().url.host) {
                    "itunes.apple.com" -> {
                        itunesCalls++
                        val body = """
                            {
                              "resultCount": 1,
                              "results": [
                                {
                                  "artistName": "N-Joi",
                                  "trackName": "Anthem",
                                  "artworkUrl100": "https://example.com/njoi/100x100bb.jpg"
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
                    "musicbrainz.org" -> {
                        mbCalls++
                        error("MusicBrainz should not be called when iTunes matches")
                    }
                    else -> error("Unexpected host: ${chain.request().url.host}")
                }
            }
            .build()

        val service = CoverArtLookupService(mockClient, "AMARadio/1.61 (test)")
        val result = service.lookupCoverArtUrl(CoverArtProvider.AUTO, "N-Joi", "Anthem")
        assertEquals("https://example.com/njoi/600x600bb.jpg", result)
        assertEquals(1, itunesCalls)
        assertEquals(0, mbCalls)

        // Cached on second lookup
        val cached = service.lookupCoverArtUrl(CoverArtProvider.AUTO, "N-Joi", "Anthem")
        assertEquals("https://example.com/njoi/600x600bb.jpg", cached)
        assertEquals(1, itunesCalls)
        assertEquals(0, mbCalls)
    }

    @Test
    fun autoMode_itunesMiss_fallsBackToMusicBrainz() = runBlocking {
        var itunesCalls = 0
        var mbCalls = 0
        var caaCalls = 0
        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url
                when (url.host) {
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
                    "musicbrainz.org" -> {
                        mbCalls++
                        val body = """
                            {
                              "recordings": [
                                {
                                  "title": "Warning",
                                  "artist-credit": [{"name": "Wye Oak"}],
                                  "releases": [{"id": "rel-42", "status": "Official"}]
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
                    "coverartarchive.org" -> {
                        caaCalls++
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body("".toResponseBody("image/jpeg".toMediaType()))
                            .build()
                    }
                    else -> error("Unexpected host: ${url.host}")
                }
            }
            .build()

        val service = CoverArtLookupService(mockClient, "AMARadio/1.61 (test)")
        val result = service.lookupCoverArtUrl(CoverArtProvider.AUTO, "Wye Oak", "Warning")
        assertEquals("https://coverartarchive.org/release/rel-42/front-500", result)
        assertEquals(1, itunesCalls)
        assertEquals(1, mbCalls)
        assertEquals(1, caaCalls)
    }

    @Test
    fun autoMode_itunes503_fallsBackToMusicBrainzAndCachesHit() = runBlocking {
        var itunesCalls = 0
        var mbCalls = 0
        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                when (chain.request().url.host) {
                    "itunes.apple.com" -> {
                        itunesCalls++
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(503)
                            .message("Service Unavailable")
                            .body("".toResponseBody("text/plain".toMediaType()))
                            .build()
                    }
                    "musicbrainz.org" -> {
                        mbCalls++
                        val body = """
                            {
                              "recordings": [
                                {
                                  "title": "Mirror",
                                  "artist-credit": [{"name": "Glom"}],
                                  "releases": [{"id": "rel-77", "status": "Official"}]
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
                    "coverartarchive.org" -> {
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body("".toResponseBody("image/jpeg".toMediaType()))
                            .build()
                    }
                    else -> error("Unexpected host: ${chain.request().url.host}")
                }
            }
            .build()

        val service = CoverArtLookupService(mockClient, "AMARadio/1.61 (test)")
        val result = service.lookupCoverArtUrl(CoverArtProvider.AUTO, "Glom", "Mirror")
        assertEquals("https://coverartarchive.org/release/rel-77/front-500", result)
        assertEquals(1, itunesCalls)
        assertEquals(1, mbCalls)

        // Successful MusicBrainz fallback result is cached
        val cached = service.lookupCoverArtUrl(CoverArtProvider.AUTO, "Glom", "Mirror")
        assertEquals("https://coverartarchive.org/release/rel-77/front-500", cached)
        assertEquals(1, itunesCalls)
        assertEquals(1, mbCalls)
    }

    @Test
    fun autoMode_itunesNetworkErrorAndMusicBrainzMiss_doesNotCacheMiss() = runBlocking {
        var itunesCalls = 0
        var mbCalls = 0
        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                when (chain.request().url.host) {
                    "itunes.apple.com" -> {
                        itunesCalls++
                        throw java.io.IOException("Connection reset")
                    }
                    "musicbrainz.org" -> {
                        mbCalls++
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body("""{"recordings":[]}""".toResponseBody("application/json".toMediaType()))
                            .build()
                    }
                    else -> error("Unexpected host: ${chain.request().url.host}")
                }
            }
            .build()

        val service = CoverArtLookupService(mockClient, "AMARadio/1.61 (test)")
        val first = service.lookupCoverArtUrl(CoverArtProvider.AUTO, "Glom", "Mirror")
        assertNull(first)
        assertEquals(1, itunesCalls)
        assertEquals(1, mbCalls)

        // Not cached because iTunes failed transiently -> retries both on next lookup
        val second = service.lookupCoverArtUrl(CoverArtProvider.AUTO, "Glom", "Mirror")
        assertNull(second)
        assertEquals(2, itunesCalls)
        assertEquals(2, mbCalls)
    }

    @Test
    fun musicBrainz503_retriesOnceAndDoesNotCacheMiss() = runBlocking {
        var mbCalls = 0
        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                when (chain.request().url.host) {
                    "musicbrainz.org" -> {
                        mbCalls++
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(503)
                            .message("Service Temporarily Unavailable")
                            .body("""{"error":"rate limit"}""".toResponseBody("application/json".toMediaType()))
                            .build()
                    }
                    else -> error("Unexpected host: ${chain.request().url.host}")
                }
            }
            .build()

        val service = CoverArtLookupService(mockClient, "AMARadio/1.61 (test)")
        val first = service.lookupCoverArtUrl(CoverArtProvider.MUSICBRAINZ, "N-Joi", "Anthem")
        assertNull(first)
        assertEquals(2, mbCalls) // initial + 1 retry after 503 backoff

        val second = service.lookupCoverArtUrl(CoverArtProvider.MUSICBRAINZ, "N-Joi", "Anthem")
        assertNull(second)
        assertEquals(4, mbCalls) // not cached as permanent miss
    }

    @Test
    fun coverArtArchive503_doesNotCacheMiss() = runBlocking {
        var caaCalls = 0
        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                when (chain.request().url.host) {
                    "musicbrainz.org" -> {
                        val body = """
                            {
                              "recordings": [
                                {
                                  "title": "Mirror",
                                  "artist-credit": [{"name": "Glom"}],
                                  "releases": [{"id": "rel-999", "status": "Official"}]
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
                    "coverartarchive.org" -> {
                        caaCalls++
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(503)
                            .message("Service Unavailable")
                            .body("".toResponseBody("text/plain".toMediaType()))
                            .build()
                    }
                    else -> error("Unexpected host: ${chain.request().url.host}")
                }
            }
            .build()

        val service = CoverArtLookupService(mockClient, "AMARadio/1.61 (test)")
        assertNull(service.lookupCoverArtUrl(CoverArtProvider.MUSICBRAINZ, "Glom", "Mirror"))
        assertEquals(1, caaCalls)

        // Transient CAA 503 is not cached as permanent miss
        assertNull(service.lookupCoverArtUrl(CoverArtProvider.MUSICBRAINZ, "Glom", "Mirror"))
        assertEquals(2, caaCalls)
    }

    @Test
    fun streamLiveInfo_extractsDirectImageUrlAndAlbumAndIgnoresStationHomepage() {
        val withImageAndAlbum = StreamLiveInfo(
            mapOf(
                "StreamTitle" to "Daft Punk - Get Lucky",
                "StreamUrl" to "https://cdn.station.fm/covers/ram.jpg?w=500",
                "Album" to "Random Access Memories"
            )
        )
        assertEquals("https://cdn.station.fm/covers/ram.jpg?w=500", withImageAndAlbum.streamArtUrl)
        assertEquals("Random Access Memories", withImageAndAlbum.album)
        assertTrue(withImageAndAlbum.hasArtistAndAlbum())

        val withHomepageStreamUrl = StreamLiveInfo(
            mapOf(
                "StreamTitle" to "The Smiths - How Soon Is Now",
                "StreamUrl" to "https://somafm.com/indiepop/"
            )
        )
        assertEquals("", withHomepageStreamUrl.streamArtUrl)
        assertEquals("", withHomepageStreamUrl.album)
        assertFalse(withHomepageStreamUrl.hasArtistAndAlbum())

        val withEmbeddedAlbumTag = StreamLiveInfo(
            mapOf(
                "StreamTitle" to """artist="Phoenix" title="1901" album="Wolfgang Amadeus Phoenix"""",
                "StreamArt" to "https://is1-ssl.mzstatic.com/image/thumb/Music/source/600x600bb"
            )
        )
        assertEquals("Phoenix", withEmbeddedAlbumTag.artist)
        assertEquals("1901", withEmbeddedAlbumTag.track)
        assertEquals("Wolfgang Amadeus Phoenix", withEmbeddedAlbumTag.album)
        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/Music/source/600x600bb", withEmbeddedAlbumTag.streamArtUrl)
    }

    @Test
    fun musicBrainzLookup_prefersAlbumBeforeTrackAndSkipsRecordingQueryOnHit() = runBlocking {
        val requestedPaths = mutableListOf<String>()
        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url
                requestedPaths += "${url.host}${url.encodedPath}"
                when {
                    url.host == "musicbrainz.org" && url.encodedPath.contains("/release/") -> {
                        val body = """
                            {
                              "releases": [
                                {
                                  "id": "rel-1234",
                                  "title": "Random Access Memories",
                                  "artist-credit": [{"name": "Daft Punk"}]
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
                    url.host == "coverartarchive.org" && url.encodedPath == "/release/rel-1234/front-500" -> {
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body("".toResponseBody("image/jpeg".toMediaType()))
                            .build()
                    }
                    else -> error("Unexpected request: $url")
                }
            }
            .build()

        val service = CoverArtLookupService(mockClient, "AMARadio/1.57 (test)")
        val cover = service.lookupCoverArtUrl(
            provider = CoverArtProvider.MUSICBRAINZ,
            rawArtist = "Daft Punk",
            rawTitle = "Get Lucky",
            rawAlbum = "Random Access Memories"
        )

        assertEquals("https://coverartarchive.org/release/rel-1234/front-500", cover)
        assertEquals(
            listOf(
                "musicbrainz.org/ws/2/release/",
                "coverartarchive.org/release/rel-1234/front-500"
            ),
            requestedPaths
        )
    }

    @Test
    fun itunesLookup_triesAlbumFirstThenFallsBackToTrackOnMiss() = runBlocking {
        val entitiesQueried = mutableListOf<String>()
        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val entity = chain.request().url.queryParameter("entity") ?: ""
                entitiesQueried += entity
                val body = when (entity) {
                    "album" -> """{"resultCount": 0, "results": []}"""
                    "song" -> """
                        {
                          "resultCount": 1,
                          "results": [
                            {
                              "artistName": "Daft Punk",
                              "trackName": "Get Lucky",
                              "collectionName": "Random Access Memories",
                              "artworkUrl100": "https://example.com/ram/100x100bb.jpg"
                            }
                          ]
                        }
                    """.trimIndent()
                    else -> error("Unexpected entity: $entity")
                }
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
        val cover = service.lookupCoverArtUrl(
            provider = CoverArtProvider.ITUNES,
            rawArtist = "Daft Punk",
            rawTitle = "Get Lucky",
            rawAlbum = "Some Obscure Compilation"
        )

        assertEquals("https://example.com/ram/600x600bb.jpg", cover)
        assertEquals(listOf("album", "song"), entitiesQueried)
    }

    @Test
    fun itunesLookup_returnsImmediatelyOnAlbumHitWithoutQueryingSong() = runBlocking {
        val entitiesQueried = mutableListOf<String>()
        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val entity = chain.request().url.queryParameter("entity") ?: ""
                entitiesQueried += entity
                val body = """
                    {
                      "resultCount": 1,
                      "results": [
                        {
                          "artistName": "Phoenix",
                          "collectionName": "Wolfgang Amadeus Phoenix",
                          "artworkUrl100": "https://example.com/wap/100x100bb.jpg"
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
        val cover = service.lookupCoverArtUrl(
            provider = CoverArtProvider.ITUNES,
            rawArtist = "Phoenix",
            rawTitle = "1901",
            rawAlbum = "Wolfgang Amadeus Phoenix"
        )

        assertEquals("https://example.com/wap/600x600bb.jpg", cover)
        assertEquals(listOf("album"), entitiesQueried)
    }

    @Test
    fun isLikelyStationLogoUrl_detectsSomaFmLogosAndStationIconMatches() {
        assertTrue(
            CoverArtLookupService.isLikelyStationLogoUrl(
                "https://somafm.com/logos/512/indiepop512.png"
            )
        )
        assertTrue(
            CoverArtLookupService.isLikelyStationLogoUrl(
                "http://www.radio.example/images/channel_card.png?v=2",
                stationIconUrl = "https://radio.example/images/channel_card.png"
            )
        )
        assertTrue(
            CoverArtLookupService.isLikelyStationLogoUrl("https://cdn.example.fm/img/default_cover.jpg")
        )
        assertTrue(
            CoverArtLookupService.isLikelyStationLogoUrl("https://cdn.example.fm/favicons/radio.png")
        )
        assertFalse(
            CoverArtLookupService.isLikelyStationLogoUrl(
                "https://is1-ssl.mzstatic.com/image/thumb/Music115/v4/12/34/56/600x600bb.jpg"
            )
        )
        assertFalse(
            CoverArtLookupService.isLikelyStationLogoUrl(
                "https://radio.example.com/api/station/1/art/track_98765.jpg",
                stationIconUrl = "https://radio.example.com/static/brand.png"
            )
        )
    }

    @Test
    fun staticStreamArtTracker_detectsRepeatedUrlAcrossDifferentArtistsOnly() {
        val tracker = StaticStreamArtTracker()
        val stationId = "station-1"
        val ambiguousStaticUrl = "https://cdn.example.fm/img/indiepop512.png"

        // First song with non-logo URL is allowed
        assertFalse(
            tracker.isStaticStreamArtUrl(
                stationId = stationId,
                streamArtUrl = ambiguousStaticUrl,
                stationIconUrl = null,
                artist = "Bibio",
                title = "Bibio - A Tout A L'Heure"
            )
        )
        // Second song by the SAME artist with the same URL (e.g. same album) is still allowed
        assertFalse(
            tracker.isStaticStreamArtUrl(
                stationId = stationId,
                streamArtUrl = ambiguousStaticUrl,
                stationIconUrl = null,
                artist = "Bibio",
                title = "Bibio - Lovers' Carvings"
            )
        )
        // Song by a DIFFERENT artist returning the exact same URL proves it is a static station image
        assertTrue(
            tracker.isStaticStreamArtUrl(
                stationId = stationId,
                streamArtUrl = ambiguousStaticUrl,
                stationIconUrl = null,
                artist = "The Shins",
                title = "The Shins - New Slang"
            )
        )
        // Subsequent songs (even back to the first artist) remain skipped
        assertTrue(
            tracker.isStaticStreamArtUrl(
                stationId = stationId,
                streamArtUrl = ambiguousStaticUrl,
                stationIconUrl = null,
                artist = "Bibio",
                title = "Bibio - A Tout A L'Heure"
            )
        )
        // Per-track URLs differentiated by query params remain allowed
        assertFalse(
            tracker.isStaticStreamArtUrl(
                stationId = stationId,
                streamArtUrl = "https://cdn.example.fm/cover.jpg?track=101",
                stationIconUrl = null,
                artist = "Artist A",
                title = "Artist A - Song 1"
            )
        )
        assertFalse(
            tracker.isStaticStreamArtUrl(
                stationId = stationId,
                streamArtUrl = "https://cdn.example.fm/cover.jpg?track=102",
                stationIconUrl = null,
                artist = "Artist B",
                title = "Artist B - Song 2"
            )
        )
    }
}
