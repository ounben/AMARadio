package com.ounben.amaradio.coverart

import android.content.Context
import android.util.Log
import com.ounben.amaradio.Utils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class CoverArtProvider(val prefValue: String) {
    OFF("off"),
    MUSICBRAINZ("musicbrainz"),
    ITUNES("itunes"),
    AUTO("auto");

    companion object {
        fun fromPrefValue(value: String?): CoverArtProvider =
            entries.firstOrNull { it.prefValue == value } ?: OFF
    }
}

/**
 * Opt-in online track album art lookup supporting MusicBrainz + Cover Art Archive (open data)
 * and the iTunes Search API, with title/artist normalization, strict match validation, and caching.
 */
class CoverArtLookupService(
    private val httpClient: OkHttpClient,
    private val userAgent: String
) {
    companion object {
        const val TAG = "CoverArtLookup"
        const val PREF_COVER_ART_PROVIDER = "settings_cover_art_provider"

        private const val MAX_CACHE_ENTRIES = 250
        private const val MUSICBRAINZ_MIN_INTERVAL_MS = 1200L
        private const val MUSICBRAINZ_503_RETRY_DELAY_MS = 1500L
        private const val CACHE_MISS_SENTINEL = ""

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        private val PLACEHOLDER_VALUES = setOf(
            "unknown", "unknown artist", "unknown title", "unknown track",
            "n/a", "na", "none", "null", "untitled", "various", "various artists",
            "-", "--", "---", "live", "stream", "live stream", "radio",
            "commercial", "ad", "advert", "advertisement", "jingle",
            "station id", "news", "weather", "traffic", "promo", "bumper"
        )

        private val URL_HINT_REGEX = Regex("""(https?://|www\.|\.(com|org|net|fm|io|de|uk)\b)""", RegexOption.IGNORE_CASE)
        private val FLIP_ARTICLE_REGEX = Regex("""^(.+?),\s*(The|A|An)$""", RegexOption.IGNORE_CASE)
        private val FEAT_TRAIL_REGEX = Regex("""\s+(?:feat\.?|ft\.?|featuring|with|vs\.?)\s+.*$""", RegexOption.IGNORE_CASE)
        private val PAREN_QUALIFIER_REGEX = Regex(
            """\s*[\(\[]([^)\]]*(?:radio\s*edit|clean|explicit|album\s*version|single\s*version|edit|live|remaster|acoustic|remix|mix|bonus\s*track|original|mono|stereo|instrumental|demo|version|feat\.?|ft\.?|featuring|\d{4})[^)\]]*)[\)\]]""",
            RegexOption.IGNORE_CASE
        )
        private val DASH_QUALIFIER_REGEX = Regex(
            """\s*[\p{Pd}\u02D7\u2212]\s*(?:radio\s*edit|clean|explicit|album\s*version|single\s*version|live.*|.*remaster.*|acoustic.*|.*remix.*|bonus\s*track|original\s*mix|instrumental|demo)$""",
            RegexOption.IGNORE_CASE
        )
        private val NON_ALNUM_REGEX = Regex("""[^a-z0-9\s]""")
        private val MULTI_SPACE_REGEX = Regex("""\s+""")
        private val DIACRITICS_REGEX = Regex("""\p{Mn}+""")
        private val ITUNES_SIZE_REGEX = Regex("""\d+x\d+bb""")
        private val STATION_LOGO_PATH_REGEX = Regex(
            """/(?:station[-_]?|channel[-_]?)?logos?(?:/|[-_.\d]|$)|""" +
                """/favicons?(?:/|[-_.\d]|$)|""" +
                """/(?:default|no|missing|blank|generic|fallback)[-_]?(?:cover|art|artwork|album|image|img|thumb)|""" +
                """/(?:station|channel)[-_]?(?:icon|avatar|badge|banner|brand|img|image)|""" +
                """placeholder""",
            RegexOption.IGNORE_CASE
        )

        internal fun normalizeUrlForComparison(rawUrl: String, keepQuery: Boolean): String {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return ""
            return try {
                val uri = java.net.URI(trimmed)
                val host = (uri.host ?: "").lowercase(Locale.ROOT).removePrefix("www.")
                val path = (uri.rawPath ?: "").trimEnd('/')
                val query = if (keepQuery && !uri.rawQuery.isNullOrEmpty()) "?${uri.rawQuery}" else ""
                if (host.isNotEmpty()) "$host$path$query" else trimmed.lowercase(Locale.ROOT)
            } catch (_: Exception) {
                val withoutScheme = trimmed
                    .replaceFirst(Regex("""^https?://""", RegexOption.IGNORE_CASE), "")
                    .replaceFirst(Regex("""^www\.""", RegexOption.IGNORE_CASE), "")
                    .substringBefore('#')
                val normalized = if (keepQuery) withoutScheme else withoutScheme.substringBefore('?')
                normalized.trimEnd('/').lowercase(Locale.ROOT)
            }
        }

        internal fun isLikelyStationLogoUrl(streamArtUrl: String, stationIconUrl: String? = null): Boolean {
            val candidate = streamArtUrl.trim()
            if (candidate.isEmpty()) return false

            if (!stationIconUrl.isNullOrBlank()) {
                val normalizedCandidate = normalizeUrlForComparison(candidate, keepQuery = false)
                val normalizedIcon = normalizeUrlForComparison(stationIconUrl, keepQuery = false)
                if (normalizedCandidate.isNotEmpty() && normalizedCandidate == normalizedIcon) {
                    return true
                }
            }

            val path = try {
                java.net.URI(candidate).rawPath ?: ""
            } catch (_: Exception) {
                val withoutScheme = candidate.replaceFirst(Regex("""^https?://""", RegexOption.IGNORE_CASE), "")
                val slashIdx = withoutScheme.indexOf('/')
                if (slashIdx >= 0) withoutScheme.substring(slashIdx).substringBefore('?').substringBefore('#') else ""
            }
            return path.isNotEmpty() && STATION_LOGO_PATH_REGEX.containsMatchIn(path)
        }

        fun create(context: Context, baseClient: OkHttpClient): CoverArtLookupService {
            val version = try {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0"
            } catch (_: Exception) {
                "1.0"
            }
            val ua = "AMARadio/$version ( https://github.com/ounben/AMARadio )"
            val lookupClient = try {
                baseClient.newBuilder()
                    .connectTimeout(6, TimeUnit.SECONDS)
                    .readTimeout(8, TimeUnit.SECONDS)
                    .build()
            } catch (_: Exception) {
                baseClient
            }
            return CoverArtLookupService(lookupClient, ua)
        }

        internal fun isPlaceholderOrInvalid(artist: String, title: String, stationName: String = ""): Boolean {
            val a = artist.trim()
            val t = title.trim()
            if (a.length < 2 || t.length < 2) return true

            val aLower = a.lowercase(Locale.ROOT)
            val tLower = t.lowercase(Locale.ROOT)
            if (aLower in PLACEHOLDER_VALUES || tLower in PLACEHOLDER_VALUES) return true
            if (URL_HINT_REGEX.containsMatchIn(a) || URL_HINT_REGEX.containsMatchIn(t)) return true

            if (stationName.isNotBlank()) {
                val sLower = stationName.trim().lowercase(Locale.ROOT)
                if (tLower == sLower || aLower == sLower) return true
            }
            return false
        }

        internal fun normalizeArtist(raw: String): String {
            var s = raw.trim()
            // Flip "Smiths, The" -> "The Smiths"
            FLIP_ARTICLE_REGEX.matchEntire(s)?.let { match ->
                s = "${match.groupValues[2]} ${match.groupValues[1]}"
            }
            // Strip parenthetical / trailing featured artists
            s = PAREN_QUALIFIER_REGEX.replace(s, "")
            s = FEAT_TRAIL_REGEX.replace(s, "")
            return MULTI_SPACE_REGEX.replace(s.trim(), " ")
        }

        internal fun normalizeTitle(raw: String): String {
            var s = raw.trim()
            var prev: String
            do {
                prev = s
                s = PAREN_QUALIFIER_REGEX.replace(s, "").trim()
                s = DASH_QUALIFIER_REGEX.replace(s, "").trim()
                s = FEAT_TRAIL_REGEX.replace(s, "").trim()
            } while (s != prev)
            return MULTI_SPACE_REGEX.replace(s, " ")
        }

        internal fun canonicalizeForMatch(text: String): String {
            val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
            val ascii = DIACRITICS_REGEX.replace(decomposed, "")
                .lowercase(Locale.ROOT)
                .replace("&", " and ")
            return MULTI_SPACE_REGEX.replace(NON_ALNUM_REGEX.replace(ascii, " ").trim(), " ")
        }

        internal fun isGoodMatch(
            queryArtist: String,
            queryTitle: String,
            candidateArtist: String,
            candidateTitle: String
        ): Boolean {
            val qArtist = canonicalizeForMatch(normalizeArtist(queryArtist))
            val qTitle = canonicalizeForMatch(normalizeTitle(queryTitle))
            val cArtist = canonicalizeForMatch(normalizeArtist(candidateArtist))
            val cTitle = canonicalizeForMatch(normalizeTitle(candidateTitle))

            if (qArtist.isBlank() || qTitle.isBlank() || cArtist.isBlank() || cTitle.isBlank()) {
                return false
            }

            val artistOk = matchesField(qArtist, cArtist, minTokenOverlap = 0.65f, allowSubstring = true)
            if (!artistOk) return false

            return matchesField(qTitle, cTitle, minTokenOverlap = 0.70f, allowSubstring = false)
        }

        private fun matchesField(
            query: String,
            candidate: String,
            minTokenOverlap: Float,
            allowSubstring: Boolean
        ): Boolean {
            if (query == candidate) return true

            // Strip leading "the " for artist/title tolerance (e.g. "The Cure" vs "Cure")
            val qNoThe = query.removePrefix("the ").trim()
            val cNoThe = candidate.removePrefix("the ").trim()
            if (qNoThe.isNotEmpty() && qNoThe == cNoThe) return true

            // Ignore punctuation/space splits like "N-Joi" vs "NJOI", "R.E.M." vs "REM", "AC/DC" vs "ACDC"
            val qCompact = qNoThe.replace(" ", "")
            val cCompact = cNoThe.replace(" ", "")
            if (qCompact.length >= 3 && qCompact == cCompact) return true

            if (allowSubstring && qNoThe.length >= 4 && cNoThe.length >= 4) {
                if (cNoThe.contains(qNoThe) || qNoThe.contains(cNoThe)) return true
            }

            val qTokens = query.split(' ').filter { it.isNotEmpty() }.toSet()
            val cTokens = candidate.split(' ').filter { it.isNotEmpty() }.toSet()
            if (qTokens.isEmpty() || cTokens.isEmpty()) return false

            val intersection = qTokens.intersect(cTokens).size
            val containment = intersection.toFloat() / minOf(qTokens.size, cTokens.size).toFloat()
            val jaccard = intersection.toFloat() / qTokens.union(cTokens).size.toFloat()

            // Require strong overlap on both sides so a short single word doesn't false-match a long unrelated title
            return containment >= minTokenOverlap && jaccard >= 0.50f
        }

        internal fun upgradeItunesArtworkUrl(url: String): String {
            return ITUNES_SIZE_REGEX.replace(url, "600x600bb")
        }
    }

    private val cacheLock = Any()
    private val cache = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean {
            return size > MAX_CACHE_ENTRIES
        }
    }

    private val mbRateMutex = Mutex()
    private var lastMusicBrainzRequestMs = 0L

    private sealed class LookupOutcome {
        data class Found(val url: String) : LookupOutcome()
        data object NotFound : LookupOutcome()
        data object TransientError : LookupOutcome()
    }

    suspend fun lookupCoverArtUrl(
        provider: CoverArtProvider,
        rawArtist: String,
        rawTitle: String,
        stationName: String = "",
        rawAlbum: String = ""
    ): String? {
        if (provider == CoverArtProvider.OFF) return null

        return try {
            val normArtist = normalizeArtist(rawArtist)
            val normTitle = normalizeTitle(rawTitle)
            val normAlbum = if (rawAlbum.isNotBlank()) normalizeTitle(rawAlbum) else ""

            val hasValidAlbum = normAlbum.isNotBlank() && !isPlaceholderOrInvalid(normArtist, normAlbum, stationName)
            val hasValidTrack = !isPlaceholderOrInvalid(rawArtist, rawTitle, stationName) &&
                !isPlaceholderOrInvalid(normArtist, normTitle, stationName)

            if (!hasValidAlbum && !hasValidTrack) {
                if (Utils.isDebug) {
                    Log.d(TAG, "[${provider.name}] Skipped placeholder/invalid: artist='$rawArtist', title='$rawTitle', album='$rawAlbum', station='$stationName'")
                }
                return null
            }

            val albumKeyPart = if (hasValidAlbum) canonicalizeForMatch(normAlbum) else ""
            val trackKeyPart = if (hasValidTrack) canonicalizeForMatch(normTitle) else ""
            val cacheKey = "${provider.prefValue}|${canonicalizeForMatch(normArtist)}|$albumKeyPart|$trackKeyPart"
            synchronized(cacheLock) {
                val cached = cache[cacheKey]
                if (cached != null) {
                    if (Utils.isDebug) {
                        Log.d(TAG, "[${provider.name}] Cache HIT for '$normArtist' - '${if (hasValidTrack) normTitle else normAlbum}' -> ${cached.ifEmpty { "<no cover>" }}")
                    }
                    return cached.ifEmpty { null }
                }
            }

            val startMs = System.currentTimeMillis()
            if (Utils.isDebug) {
                val albumLog = if (hasValidAlbum) " album='$normAlbum'" else ""
                Log.d(TAG, "[${provider.name}] Lookup START: raw=('$rawArtist' - '$rawTitle') norm=('$normArtist' - '$normTitle')$albumLog station='$stationName' ua='$userAgent'")
            }

            val outcome = withContext(Dispatchers.IO) {
                when (provider) {
                    CoverArtProvider.OFF -> LookupOutcome.NotFound
                    CoverArtProvider.ITUNES -> lookupItunesCascaded(
                        artist = normArtist,
                        title = if (hasValidTrack) normTitle else "",
                        album = if (hasValidAlbum) normAlbum else ""
                    )
                    CoverArtProvider.MUSICBRAINZ -> lookupMusicBrainzCascaded(
                        artist = normArtist,
                        title = if (hasValidTrack) normTitle else "",
                        album = if (hasValidAlbum) normAlbum else ""
                    )
                    CoverArtProvider.AUTO -> {
                        val itunesOutcome = try {
                            lookupItunesCascaded(
                                artist = normArtist,
                                title = if (hasValidTrack) normTitle else "",
                                album = if (hasValidAlbum) normAlbum else ""
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            if (Utils.isDebug) {
                                Log.d(TAG, "[AUTO] iTunes unexpected error for '$normArtist' - '$normTitle': ${t.message}")
                            }
                            LookupOutcome.TransientError
                        }
                        when (itunesOutcome) {
                            is LookupOutcome.Found -> itunesOutcome
                            is LookupOutcome.TransientError -> {
                                if (Utils.isDebug) {
                                    Log.d(TAG, "[AUTO] iTunes failed/unavailable for '$normArtist' - '$normTitle', falling back to MusicBrainz")
                                }
                                when (val mbOutcome = lookupMusicBrainzCascaded(
                                    artist = normArtist,
                                    title = if (hasValidTrack) normTitle else "",
                                    album = if (hasValidAlbum) normAlbum else ""
                                )) {
                                    is LookupOutcome.Found -> mbOutcome
                                    else -> LookupOutcome.TransientError
                                }
                            }
                            is LookupOutcome.NotFound -> {
                                if (Utils.isDebug) {
                                    Log.d(TAG, "[AUTO] iTunes has no cover for '$normArtist' - '$normTitle', falling back to MusicBrainz")
                                }
                                lookupMusicBrainzCascaded(
                                    artist = normArtist,
                                    title = if (hasValidTrack) normTitle else "",
                                    album = if (hasValidAlbum) normAlbum else ""
                                )
                            }
                        }
                    }
                }
            }

            val resolvedUrl = (outcome as? LookupOutcome.Found)?.url
            if (outcome !is LookupOutcome.TransientError) {
                synchronized(cacheLock) {
                    cache[cacheKey] = resolvedUrl ?: CACHE_MISS_SENTINEL
                }
            }
            if (Utils.isDebug) {
                val totalMs = System.currentTimeMillis() - startMs
                val label = when (outcome) {
                    is LookupOutcome.Found -> outcome.url
                    is LookupOutcome.NotFound -> "<no cover>"
                    is LookupOutcome.TransientError -> "<transient error, not cached>"
                }
                Log.d(TAG, "[${provider.name}] Lookup DONE in ${totalMs}ms for '$normArtist' - '$normTitle' -> $label")
            }
            resolvedUrl
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (Utils.isDebug) {
                Log.w(TAG, "[${provider.name}] Lookup unexpected failure: ${t.message}", t)
            }
            null
        }
    }

    /** Step 2 (Album) -> Step 3 (Artist + Title) cascade for iTunes. */
    private fun lookupItunesCascaded(artist: String, title: String, album: String): LookupOutcome {
        if (album.isNotEmpty()) {
            when (val albumOutcome = lookupItunesByAlbum(artist, album)) {
                is LookupOutcome.Found -> return albumOutcome
                is LookupOutcome.TransientError -> return albumOutcome
                is LookupOutcome.NotFound -> { /* proceed to Step 3: Artist + Title */ }
            }
        }
        if (title.isNotEmpty()) {
            return lookupItunesByTrack(artist, title, album)
        }
        return LookupOutcome.NotFound
    }

    /** Step 2 (Album) -> Step 3 (Artist + Title) cascade for MusicBrainz. */
    private suspend fun lookupMusicBrainzCascaded(artist: String, title: String, album: String): LookupOutcome {
        if (album.isNotEmpty()) {
            when (val albumOutcome = lookupMusicBrainzByAlbum(artist, album)) {
                is LookupOutcome.Found -> return albumOutcome
                is LookupOutcome.TransientError -> return albumOutcome
                is LookupOutcome.NotFound -> { /* proceed to Step 3: Artist + Title */ }
            }
        }
        if (title.isNotEmpty()) {
            return lookupMusicBrainzByTrack(artist, title)
        }
        return LookupOutcome.NotFound
    }

    private fun lookupItunesByAlbum(artist: String, album: String): LookupOutcome {
        val startMs = System.currentTimeMillis()
        return try {
            val encodedTerm = URLEncoder.encode("$artist $album", "UTF-8")
            val url = "https://itunes.apple.com/search?term=$encodedTerm&entity=album&limit=5&media=music"
            if (Utils.isDebug) Log.d(TAG, "[iTunes/Album] GET $url")
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                val elapsedMs = System.currentTimeMillis() - startMs
                if (!response.isSuccessful) {
                    if (Utils.isDebug) Log.d(TAG, "[iTunes/Album] HTTP ${response.code} in ${elapsedMs}ms for '$artist' - '$album'")
                    return if (response.code >= 500 || response.code == 429) LookupOutcome.TransientError else LookupOutcome.NotFound
                }
                val body = response.body?.string() ?: return LookupOutcome.NotFound
                val parsed = json.decodeFromString<ItunesSearchResponse>(body)
                val match = parsed.results.firstOrNull { item ->
                    !item.artworkUrl100.isNullOrBlank() &&
                        isGoodMatch(artist, album, item.artistName.orEmpty(), item.collectionName.orEmpty())
                }
                if (match == null) {
                    if (Utils.isDebug) {
                        val candidates = parsed.results.joinToString("; ") { "'${it.artistName}' - '${it.collectionName}'" }
                        Log.d(TAG, "[iTunes/Album] HTTP ${response.code} in ${elapsedMs}ms: ${parsed.results.size} results, 0 matched [$candidates]")
                    }
                    return LookupOutcome.NotFound
                }

                val rawArtworkUrl = match.artworkUrl100 ?: return LookupOutcome.NotFound
                val upgradedUrl = upgradeItunesArtworkUrl(rawArtworkUrl)
                if (Utils.isDebug) {
                    Log.d(TAG, "[iTunes/Album] HTTP ${response.code} in ${elapsedMs}ms: MATCH '${match.artistName}' - '${match.collectionName}' -> $upgradedUrl")
                }
                LookupOutcome.Found(upgradedUrl)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (Utils.isDebug) {
                val elapsedMs = System.currentTimeMillis() - startMs
                Log.d(TAG, "[iTunes/Album] FAILED in ${elapsedMs}ms for '$artist' - '$album': ${t.message}")
            }
            LookupOutcome.TransientError
        }
    }

    private fun lookupItunesByTrack(artist: String, title: String, albumHint: String = ""): LookupOutcome {
        val startMs = System.currentTimeMillis()
        return try {
            val encodedTerm = URLEncoder.encode("$artist $title", "UTF-8")
            val url = "https://itunes.apple.com/search?term=$encodedTerm&entity=song&limit=5&media=music"
            if (Utils.isDebug) Log.d(TAG, "[iTunes] GET $url")
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                val elapsedMs = System.currentTimeMillis() - startMs
                if (!response.isSuccessful) {
                    if (Utils.isDebug) Log.d(TAG, "[iTunes] HTTP ${response.code} in ${elapsedMs}ms for '$artist' - '$title'")
                    return if (response.code >= 500 || response.code == 429) LookupOutcome.TransientError else LookupOutcome.NotFound
                }
                val body = response.body?.string() ?: return LookupOutcome.NotFound
                val parsed = json.decodeFromString<ItunesSearchResponse>(body)
                val matchingItems = parsed.results.filter { item ->
                    !item.artworkUrl100.isNullOrBlank() &&
                        isGoodMatch(artist, title, item.artistName.orEmpty(), item.trackName.orEmpty())
                }
                val match = if (albumHint.isNotEmpty()) {
                    matchingItems.firstOrNull { item ->
                        isGoodMatch(artist, albumHint, item.artistName.orEmpty(), item.collectionName.orEmpty())
                    } ?: matchingItems.firstOrNull()
                } else {
                    matchingItems.firstOrNull()
                }
                if (match == null) {
                    if (Utils.isDebug) {
                        val candidates = parsed.results.joinToString("; ") { "'${it.artistName}' - '${it.trackName}'" }
                        Log.d(TAG, "[iTunes] HTTP ${response.code} in ${elapsedMs}ms: ${parsed.results.size} results, 0 matched [$candidates]")
                    }
                    return LookupOutcome.NotFound
                }

                val rawArtworkUrl = match.artworkUrl100 ?: return LookupOutcome.NotFound
                val upgradedUrl = upgradeItunesArtworkUrl(rawArtworkUrl)
                if (Utils.isDebug) {
                    Log.d(TAG, "[iTunes] HTTP ${response.code} in ${elapsedMs}ms: MATCH '${match.artistName}' - '${match.trackName}' -> $upgradedUrl")
                }
                LookupOutcome.Found(upgradedUrl)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (Utils.isDebug) {
                val elapsedMs = System.currentTimeMillis() - startMs
                Log.d(TAG, "[iTunes] FAILED in ${elapsedMs}ms for '$artist' - '$title': ${t.message}")
            }
            LookupOutcome.TransientError
        }
    }

    private suspend fun executeMusicBrainzQuery(
        logPrefix: String,
        mbUrl: String,
        luceneQuery: String,
        parseReleaseIds: (String) -> List<String>
    ): Pair<List<String>?, Int> {
        val mbRequest = Request.Builder()
            .url(mbUrl)
            .header("User-Agent", userAgent)
            .header("Accept", "application/json")
            .get()
            .build()

        var candidateReleaseIds: List<String>? = null
        var lastStatusCode = 0
        for (attempt in 1..2) {
            // MusicBrainz enforces max 1 request/second with an identifying User-Agent.
            // Hold the rate-limit lock across the request so rapid zapping never overlaps.
            val retryWaitMs = mbRateMutex.withLock {
                val now = System.currentTimeMillis()
                val elapsed = now - lastMusicBrainzRequestMs
                if (elapsed in 0 until MUSICBRAINZ_MIN_INTERVAL_MS) {
                    val waitMs = MUSICBRAINZ_MIN_INTERVAL_MS - elapsed
                    if (Utils.isDebug) Log.d(TAG, "[$logPrefix] Rate-limit throttle: waiting ${waitMs}ms")
                    delay(waitMs)
                }

                if (Utils.isDebug) Log.d(TAG, "[$logPrefix] GET (attempt $attempt) $mbUrl (query=$luceneQuery)")
                val mbStartMs = System.currentTimeMillis()
                var waitForRetry: Long? = null
                httpClient.newCall(mbRequest).execute().use { response ->
                    val mbElapsedMs = System.currentTimeMillis() - mbStartMs
                    lastStatusCode = response.code
                    lastMusicBrainzRequestMs = System.currentTimeMillis()

                    if (response.code == 503 || response.code == 429) {
                        val retryAfterSec = response.header("Retry-After")?.toLongOrNull()
                        val errBody = try { response.body?.string()?.take(180)?.replace('\n', ' ') } catch (_: Exception) { null }
                        if (Utils.isDebug) {
                            Log.d(TAG, "[$logPrefix] HTTP ${response.code} in ${mbElapsedMs}ms (attempt $attempt, retryAfter=$retryAfterSec): $errBody")
                        }
                        if (attempt == 1) {
                            waitForRetry = ((retryAfterSec?.times(1000L)) ?: MUSICBRAINZ_503_RETRY_DELAY_MS)
                                .coerceIn(MUSICBRAINZ_MIN_INTERVAL_MS, 3000L)
                        }
                    } else if (!response.isSuccessful) {
                        if (Utils.isDebug) Log.d(TAG, "[$logPrefix] HTTP ${response.code} in ${mbElapsedMs}ms")
                    } else {
                        val body = response.body?.string()
                        if (body != null) {
                            val topIds = parseReleaseIds(body)
                            if (Utils.isDebug) {
                                Log.d(TAG, "[$logPrefix] HTTP ${response.code} in ${mbElapsedMs}ms: candidate releases=$topIds")
                            }
                            candidateReleaseIds = topIds
                        }
                    }
                }
                waitForRetry
            }

            if (candidateReleaseIds != null) break
            if (retryWaitMs != null) {
                if (Utils.isDebug) Log.d(TAG, "[$logPrefix] Backing off ${retryWaitMs}ms before retry...")
                delay(retryWaitMs)
            } else {
                break
            }
        }
        return candidateReleaseIds to lastStatusCode
    }

    private suspend fun lookupMusicBrainzByAlbum(artist: String, album: String): LookupOutcome {
        val startMs = System.currentTimeMillis()
        return try {
            val escapedAlbum = escapeLucenePhrase(album)
            val escapedArtist = escapeLucenePhrase(artist)
            val luceneQuery = """release:"$escapedAlbum" AND artist:"$escapedArtist""""
            val encodedQuery = URLEncoder.encode(luceneQuery, "UTF-8")
            val mbUrl = "https://musicbrainz.org/ws/2/release/?query=$encodedQuery&fmt=json&limit=5"

            val (releases, lastStatusCode) = executeMusicBrainzQuery(
                logPrefix = "MusicBrainz/Album",
                mbUrl = mbUrl,
                luceneQuery = luceneQuery
            ) { body ->
                val parsed = json.decodeFromString<MusicBrainzReleaseSearchResponse>(body)
                val sorted = parsed.releases.sortedByDescending {
                    if (it.status.equals("Official", ignoreCase = true)) 1 else 0
                }
                val ids = LinkedHashSet<String>()
                for (rel in sorted) {
                    val relArtist = rel.artistCredit.joinToString("") { credit ->
                        (credit.name ?: credit.artist?.name ?: "") + (credit.joinphrase ?: "")
                    }
                    if (!isGoodMatch(artist, album, relArtist, rel.title.orEmpty())) continue
                    if (!rel.id.isNullOrBlank()) {
                        ids.add(rel.id)
                    }
                }
                ids.take(3)
            }

            if (releases == null) {
                return if (lastStatusCode == 503 || lastStatusCode == 429 || lastStatusCode >= 500) {
                    LookupOutcome.TransientError
                } else {
                    LookupOutcome.NotFound
                }
            }
            probeCoverArtArchive(releases)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (Utils.isDebug) {
                val elapsedMs = System.currentTimeMillis() - startMs
                Log.d(TAG, "[MusicBrainz/Album] FAILED in ${elapsedMs}ms for '$artist' - '$album': ${t.message}")
            }
            LookupOutcome.TransientError
        }
    }

    private suspend fun lookupMusicBrainzByTrack(artist: String, title: String): LookupOutcome {
        val startMs = System.currentTimeMillis()
        return try {
            val escapedTitle = escapeLucenePhrase(title)
            val escapedArtist = escapeLucenePhrase(artist)
            val luceneQuery = """recording:"$escapedTitle" AND artist:"$escapedArtist""""
            val encodedQuery = URLEncoder.encode(luceneQuery, "UTF-8")
            val mbUrl = "https://musicbrainz.org/ws/2/recording/?query=$encodedQuery&fmt=json&limit=5"

            val (releases, lastStatusCode) = executeMusicBrainzQuery(
                logPrefix = "MusicBrainz",
                mbUrl = mbUrl,
                luceneQuery = luceneQuery
            ) { body ->
                val parsed = json.decodeFromString<MusicBrainzSearchResponse>(body)
                val ids = LinkedHashSet<String>()
                for (rec in parsed.recordings) {
                    val recArtist = rec.artistCredit.joinToString("") { credit ->
                        (credit.name ?: credit.artist?.name ?: "") + (credit.joinphrase ?: "")
                    }
                    if (!isGoodMatch(artist, title, recArtist, rec.title.orEmpty())) continue

                    val sortedReleases = rec.releases.sortedByDescending {
                        if (it.status.equals("Official", ignoreCase = true)) 1 else 0
                    }
                    for (rel in sortedReleases) {
                        if (!rel.id.isNullOrBlank()) {
                            ids.add(rel.id)
                        }
                    }
                }
                ids.take(3)
            }

            if (releases == null) {
                return if (lastStatusCode == 503 || lastStatusCode == 429 || lastStatusCode >= 500) {
                    LookupOutcome.TransientError
                } else {
                    LookupOutcome.NotFound
                }
            }
            probeCoverArtArchive(releases)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (Utils.isDebug) {
                val elapsedMs = System.currentTimeMillis() - startMs
                Log.d(TAG, "[MusicBrainz] FAILED in ${elapsedMs}ms for '$artist' - '$title': ${t.message}")
            }
            LookupOutcome.TransientError
        }
    }

    private fun probeCoverArtArchive(releaseIds: List<String>): LookupOutcome {
        var hadTransientError = false
        for (releaseId in releaseIds) {
            val coverUrl = "https://coverartarchive.org/release/$releaseId/front-500"
            val caaStartMs = System.currentTimeMillis()
            try {
                val headReq = Request.Builder()
                    .url(coverUrl)
                    .header("User-Agent", userAgent)
                    .head()
                    .build()
                httpClient.newCall(headReq).execute().use { headResp ->
                    val caaElapsedMs = System.currentTimeMillis() - caaStartMs
                    if (headResp.isSuccessful) {
                        val finalUrl = headResp.request.url.toString()
                        if (Utils.isDebug) {
                            Log.d(TAG, "[CoverArtArchive] HEAD $coverUrl -> HTTP ${headResp.code} in ${caaElapsedMs}ms (finalUrl=$finalUrl)")
                        }
                        return LookupOutcome.Found(finalUrl)
                    } else {
                        if (headResp.code >= 500 || headResp.code == 429) {
                            hadTransientError = true
                        }
                        if (Utils.isDebug) {
                            Log.d(TAG, "[CoverArtArchive] HEAD $coverUrl -> HTTP ${headResp.code} in ${caaElapsedMs}ms (no front art)")
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                hadTransientError = true
                if (Utils.isDebug) {
                    val caaElapsedMs = System.currentTimeMillis() - caaStartMs
                    Log.d(TAG, "[CoverArtArchive] HEAD $coverUrl FAILED in ${caaElapsedMs}ms: ${t.message}")
                }
            }
        }
        return if (hadTransientError) LookupOutcome.TransientError else LookupOutcome.NotFound
    }

    private fun escapeLucenePhrase(input: String): String {
        return input.replace("\\", "\\\\").replace("\"", "\\\"")
    }

    @Serializable
    private data class ItunesSearchResponse(
        val results: List<ItunesTrackResult> = emptyList()
    )

    @Serializable
    private data class ItunesTrackResult(
        val artistName: String? = null,
        val trackName: String? = null,
        val collectionName: String? = null,
        val artworkUrl100: String? = null
    )

    @Serializable
    private data class MusicBrainzSearchResponse(
        val recordings: List<MusicBrainzRecording> = emptyList()
    )

    @Serializable
    private data class MusicBrainzReleaseSearchResponse(
        val releases: List<MusicBrainzReleaseEntry> = emptyList()
    )

    @Serializable
    private data class MusicBrainzReleaseEntry(
        val id: String? = null,
        val title: String? = null,
        val status: String? = null,
        @SerialName("artist-credit") val artistCredit: List<MusicBrainzArtistCredit> = emptyList()
    )

    @Serializable
    private data class MusicBrainzRecording(
        val title: String? = null,
        @SerialName("artist-credit") val artistCredit: List<MusicBrainzArtistCredit> = emptyList(),
        val releases: List<MusicBrainzRelease> = emptyList()
    )

    @Serializable
    private data class MusicBrainzArtistCredit(
        val name: String? = null,
        val joinphrase: String? = null,
        val artist: MusicBrainzArtist? = null
    )

    @Serializable
    private data class MusicBrainzArtist(
        val name: String? = null
    )

    @Serializable
    private data class MusicBrainzRelease(
        val id: String? = null,
        val status: String? = null
    )
}

/**
 * Detects stations whose ICY/HLS StreamUrl serves a static station logo instead of per-song
 * album artwork, both via URL heuristics/station-icon matching and runtime repetition detection
 * across distinct artists on the same station.
 */
class StaticStreamArtTracker(
    private val maxStations: Int = 50,
    private val maxUrlsPerStation: Int = 20
) {
    private val seenUrlToArtistByStation =
        object : LinkedHashMap<String, LinkedHashMap<String, String>>(16, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, LinkedHashMap<String, String>>?
            ): Boolean = size > maxStations
        }

    private val confirmedStaticUrlsByStation =
        object : LinkedHashMap<String, MutableSet<String>>(16, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, MutableSet<String>>?
            ): Boolean = size > maxStations
        }

    @Synchronized
    fun isStaticStreamArtUrl(
        stationId: String,
        streamArtUrl: String,
        stationIconUrl: String?,
        artist: String,
        title: String
    ): Boolean {
        val trimmedUrl = streamArtUrl.trim()
        if (trimmedUrl.isEmpty()) return false

        // 1. Immediate static check: matches station favicon or known logo/placeholder URL pattern
        if (CoverArtLookupService.isLikelyStationLogoUrl(trimmedUrl, stationIconUrl)) {
            return true
        }

        if (stationId.isBlank()) return false
        val urlKey = CoverArtLookupService.normalizeUrlForComparison(trimmedUrl, keepQuery = true)
        if (urlKey.isEmpty()) return false

        // 2. Already confirmed static for this station on a previous song
        if (confirmedStaticUrlsByStation[stationId]?.contains(urlKey) == true) {
            return true
        }

        // 3. Dynamic repetition detection across different artists on the same station
        val identityKey = CoverArtLookupService.canonicalizeForMatch(
            CoverArtLookupService.normalizeArtist(artist)
        ).ifBlank {
            CoverArtLookupService.canonicalizeForMatch(title)
        }
        if (identityKey.length < 2) return false

        val seenUrls = seenUrlToArtistByStation.getOrPut(stationId) {
            object : LinkedHashMap<String, String>(16, 0.75f, true) {
                override fun removeEldestEntry(
                    eldest: MutableMap.MutableEntry<String, String>?
                ): Boolean = size > maxUrlsPerStation
            }
        }
        val firstIdentity = seenUrls[urlKey]
        if (firstIdentity == null) {
            seenUrls[urlKey] = identityKey
            return false
        }
        if (firstIdentity != identityKey) {
            confirmedStaticUrlsByStation.getOrPut(stationId) { mutableSetOf() }.add(urlKey)
            return true
        }
        return false
    }

    @Synchronized
    fun clear() {
        seenUrlToArtistByStation.clear()
        confirmedStaticUrlsByStation.clear()
    }
}
