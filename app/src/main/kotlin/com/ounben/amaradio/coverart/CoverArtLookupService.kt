package com.ounben.amaradio.coverart

import android.content.Context
import android.util.Log
import com.ounben.amaradio.Utils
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
        private const val TAG = "CoverArtLookup"
        const val PREF_COVER_ART_PROVIDER = "settings_cover_art_provider"

        private const val MAX_CACHE_ENTRIES = 250
        private const val MUSICBRAINZ_MIN_INTERVAL_MS = 1100L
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
            """\s*[-–—]\s*(?:radio\s*edit|clean|explicit|album\s*version|single\s*version|live.*|.*remaster.*|acoustic.*|.*remix.*|bonus\s*track|original\s*mix|instrumental|demo)$""",
            RegexOption.IGNORE_CASE
        )
        private val NON_ALNUM_REGEX = Regex("""[^a-z0-9\s]""")
        private val MULTI_SPACE_REGEX = Regex("""\s+""")
        private val DIACRITICS_REGEX = Regex("""\p{Mn}+""")
        private val ITUNES_SIZE_REGEX = Regex("""\d+x\d+bb""")

        fun create(context: Context, baseClient: OkHttpClient): CoverArtLookupService {
            val version = try {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0"
            } catch (_: Exception) {
                "1.0"
            }
            val ua = "AMARadio/$version (https://github.com/ounben/AMARadio)"
            val lookupClient = baseClient.newBuilder()
                .connectTimeout(6, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .build()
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

    suspend fun lookupCoverArtUrl(
        provider: CoverArtProvider,
        rawArtist: String,
        rawTitle: String,
        stationName: String = ""
    ): String? {
        if (provider == CoverArtProvider.OFF) return null
        if (isPlaceholderOrInvalid(rawArtist, rawTitle, stationName)) return null

        val normArtist = normalizeArtist(rawArtist)
        val normTitle = normalizeTitle(rawTitle)
        if (isPlaceholderOrInvalid(normArtist, normTitle, stationName)) return null

        val cacheKey = "${provider.prefValue}|${canonicalizeForMatch(normArtist)}|${canonicalizeForMatch(normTitle)}"
        synchronized(cacheLock) {
            val cached = cache[cacheKey]
            if (cached != null) {
                return cached.ifEmpty { null }
            }
        }

        val resolvedUrl = withContext(Dispatchers.IO) {
            when (provider) {
                CoverArtProvider.OFF -> null
                CoverArtProvider.ITUNES -> lookupItunes(normArtist, normTitle)
                CoverArtProvider.MUSICBRAINZ -> lookupMusicBrainz(normArtist, normTitle)
                CoverArtProvider.AUTO -> {
                    lookupMusicBrainz(normArtist, normTitle) ?: lookupItunes(normArtist, normTitle)
                }
            }
        }

        synchronized(cacheLock) {
            cache[cacheKey] = resolvedUrl ?: CACHE_MISS_SENTINEL
        }
        return resolvedUrl
    }

    private fun lookupItunes(artist: String, title: String): String? {
        return try {
            val encodedTerm = URLEncoder.encode("$artist $title", "UTF-8")
            val url = "https://itunes.apple.com/search?term=$encodedTerm&entity=song&limit=5&media=music"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string() ?: return null
                val parsed = json.decodeFromString<ItunesSearchResponse>(body)
                val match = parsed.results.firstOrNull { item ->
                    !item.artworkUrl100.isNullOrBlank() &&
                        isGoodMatch(artist, title, item.artistName.orEmpty(), item.trackName.orEmpty())
                } ?: return null

                upgradeItunesArtworkUrl(match.artworkUrl100!!)
            }
        } catch (e: Exception) {
            if (Utils.isDebug) Log.d(TAG, "iTunes lookup failed for '$artist - $title': ${e.message}")
            null
        }
    }

    private suspend fun lookupMusicBrainz(artist: String, title: String): String? {
        return try {
            // MusicBrainz asks for max 1 request/second with an identifying User-Agent
            mbRateMutex.withLock {
                val now = System.currentTimeMillis()
                val elapsed = now - lastMusicBrainzRequestMs
                if (elapsed in 0 until MUSICBRAINZ_MIN_INTERVAL_MS) {
                    delay(MUSICBRAINZ_MIN_INTERVAL_MS - elapsed)
                }
                lastMusicBrainzRequestMs = System.currentTimeMillis()
            }

            val escapedTitle = escapeLucenePhrase(title)
            val escapedArtist = escapeLucenePhrase(artist)
            val luceneQuery = """recording:"$escapedTitle" AND artist:"$escapedArtist""""
            val encodedQuery = URLEncoder.encode(luceneQuery, "UTF-8")
            val mbUrl = "https://musicbrainz.org/ws/2/recording/?query=$encodedQuery&fmt=json&limit=5"

            val mbRequest = Request.Builder()
                .url(mbUrl)
                .header("User-Agent", userAgent)
                .header("Accept", "application/json")
                .get()
                .build()

            val candidateReleaseIds = httpClient.newCall(mbRequest).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string() ?: return null
                val parsed = json.decodeFromString<MusicBrainzSearchResponse>(body)

                val ids = LinkedHashSet<String>()
                for (rec in parsed.recordings) {
                    val recArtist = rec.artistCredit.joinToString("") { credit ->
                        (credit.name ?: credit.artist?.name ?: "") + (credit.joinphrase ?: "")
                    }
                    if (!isGoodMatch(artist, title, recArtist, rec.title.orEmpty())) continue

                    // Prefer official releases first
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

            // Probe Cover Art Archive for the first matching release with front artwork
            for (releaseId in candidateReleaseIds) {
                val coverUrl = "https://coverartarchive.org/release/$releaseId/front-500"
                val headReq = Request.Builder()
                    .url(coverUrl)
                    .header("User-Agent", userAgent)
                    .head()
                    .build()
                try {
                    httpClient.newCall(headReq).execute().use { headResp ->
                        if (headResp.isSuccessful) {
                            return headResp.request.url.toString()
                        }
                    }
                } catch (_: Exception) {
                    // Try next release MBID
                }
            }
            null
        } catch (e: Exception) {
            if (Utils.isDebug) Log.d(TAG, "MusicBrainz lookup failed for '$artist - $title': ${e.message}")
            null
        }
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
        val artworkUrl100: String? = null
    )

    @Serializable
    private data class MusicBrainzSearchResponse(
        val recordings: List<MusicBrainzRecording> = emptyList()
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
