package com.ounben.amaradio.metadata

import com.ounben.amaradio.station.live.StreamLiveInfo
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.util.Locale

/**
 * Container for raw, framework-agnostic metadata fields collected from a single stream metadata
 * event (e.g., an ID3 frame batch, Vorbis comments, or MediaMetadata snapshot).
 */
data class RawMetadataBundle(
    val vorbisTitle: String? = null,
    val vorbisArtist: String? = null,
    val vorbisAlbum: String? = null,
    val id3Title: String? = null,
    val id3Artist: String? = null,
    val id3Album: String? = null,
    val id3Grouping: String? = null,
    val id3TextPayloads: List<String> = emptyList(),
    val id3CustomFields: List<Pair<String?, String>> = emptyList(),
    val artworkUrlCandidates: List<String> = emptyList()
)

/**
 * General-purpose, modular metadata normalizer and parser for live radio streams.
 *
 * Supports:
 * - Standard ID3 tags (TIT2/TPE1/TALB) and ID3 content grouping (TIT1)
 * - Custom ID3 text/TXXX/comment payloads including structured JSON track objects
 * - Vorbis comments (TITLE/ARTIST/ALBUM)
 * - MediaMetadata fallback snapshots
 *
 * Uses [Locale.ROOT] for all key/placeholder comparisons and safely ignores missing, blank,
 * malformed, or non-music/future metadata without throwing or spamming logs.
 */
object TrackMetadataNormalizer {

    private const val MAX_JSON_PAYLOAD_CHARS = 65_536
    private const val MAX_JSON_DEPTH = 6

    private val lenientJson = Json {
        isLenient = true
        ignoreUnknownKeys = true
    }

    private val CONTROL_CHARS_REGEX = Regex("""[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F]""")
    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val TECH_ALBUM_REGEX = Regex("""album="([^"]+)"""", RegexOption.IGNORE_CASE)
    private val TECH_ARTIST_REGEX = Regex("""artist="([^"]+)"""", RegexOption.IGNORE_CASE)
    private val TECH_TITLE_REGEX = Regex("""(?:title|text)="([^"]+)"""", RegexOption.IGNORE_CASE)
    private val ARTIST_TITLE_SPLIT_REGEX = Regex("""\s+[\p{Pd}\u02D7\u2212:|]\s+|\s+by\s+""", RegexOption.IGNORE_CASE)
    private val SANITIZE_TAG_REGEX = Regex("""(?:text|title|artist)="([^"]+)"""", RegexOption.IGNORE_CASE)
    private val KEY_NORMALIZE_REGEX = Regex("""[^a-z0-9]""")

    private val PLACEHOLDER_VALUES = setOf(
        "null", "none", "n/a", "na", "undefined", "unknown", "unknown artist", "unknown title",
        "-", "--", "---", ".", "..", "..."
    )

    // Container keys that represent non-current tracks and must never be treated as currently playing.
    private val EXCLUDED_JSON_CONTAINERS = setOf(
        "future", "next", "upcoming", "nextsong", "nexttrack", "nextitem",
        "previous", "prev", "previoussong", "previoustrack", "last", "lastsong", "lasttrack",
        "history", "played", "recent", "playlist", "queue", "schedule", "related"
    )

    // Container keys that explicitly indicate the currently playing item.
    // If any of these keys exist on an object, sibling containers (like show/future) are not used as fallback.
    private val CURRENT_TRACK_CONTAINERS = listOf(
        "present", "current", "nowplaying", "currenttrack", "currentsong", "playing", "onair"
    )

    // Generic wrapper containers that may wrap present/current/track objects.
    private val WRAPPER_JSON_CONTAINERS = listOf(
        "songinfo", "trackinfo", "mediainfo", "liveinfo", "track", "song", "item", "media",
        "music", "live", "payload", "data"
    )

    // Classes/types indicating commercial breaks, jingles, or promos rather than a music track.
    private val NON_TRACK_CLASS_VALUES = setOf(
        "commercial", "commercials", "ad", "ads", "advert", "advertisement",
        "jingle", "jingles", "promo", "spot", "spots", "bumper", "ident",
        "sweeper", "stationid", "station_id", "pubblicita", "werbung"
    )

    private val ARTIST_JSON_KEYS = setOf(
        "artist", "artistname", "musartname", "performer", "author", "band",
        "singer", "trackartist", "songartist", "displayartist"
    )

    private val TITLE_JSON_KEYS = setOf(
        "title", "track", "tracktitle", "trackname", "song", "songtitle",
        "songname", "mussngtitle", "displaytitle"
    )

    private val COMBINED_JSON_KEYS = setOf(
        "streamtitle", "nowplaying", "fulltitle", "displaytext"
    )

    private val ALBUM_JSON_KEYS = setOf(
        "album", "albumname", "albumtitle", "mussngitunesalbumname", "release", "releasename"
    )

    private val ARTWORK_JSON_KEYS = setOf(
        "artworkurl", "coverurl", "coverbig", "mussngitunescoverbig", "mussngcover",
        "coverart", "coverarturl", "cover", "imageurl", "artwork", "image",
        "thumbnail", "thumb", "picture", "pic"
    )

    private val CLASS_JSON_KEYS = setOf("class", "type", "category", "itemtype", "mediatype", "kind")

    private val TXXX_ARTIST_KEYS = setOf("artist", "trackartist", "songartist", "performer", "tpe1")
    private val TXXX_TITLE_KEYS = setOf(
        "title", "track", "tracktitle", "song", "songtitle", "streamtitle", "nowplaying", "tit2"
    )
    private val TXXX_ALBUM_KEYS = setOf("album", "albumtitle", "albumname", "talb")
    private val TXXX_ARTWORK_KEYS = setOf(
        "artwork", "artworkurl", "cover", "coverurl", "image", "imageurl", "streamart"
    )

    fun normalize(
        bundle: RawMetadataBundle,
        stationName: String? = null,
        onDiagnostic: ((String) -> Unit)? = null
    ): NormalizedTrackMetadata? {
        return try {
            val artworkCandidates = ArrayList<String>(bundle.artworkUrlCandidates.size + 4)
            artworkCandidates.addAll(bundle.artworkUrlCandidates)

            val jsonCandidates = ArrayList<NormalizedTrackMetadata>()
            for (payload in bundle.id3TextPayloads) {
                parseJsonTrack(payload, stationName, onDiagnostic)?.let { jsonCandidates.add(it) }
            }

            var txxxArtist: String? = null
            var txxxTitle: String? = null
            var txxxAlbum: String? = null
            var txxxCombined: String? = null

            for ((rawDesc, rawValue) in bundle.id3CustomFields) {
                val cleanedValue = cleanString(rawValue)
                if (cleanedValue.isEmpty()) continue

                if (looksLikeJsonObject(cleanedValue)) {
                    parseJsonTrack(cleanedValue, stationName, onDiagnostic)?.let { jsonCandidates.add(it) }
                    continue
                }

                val normalizedDesc = normalizeKey(rawDesc.orEmpty())
                when {
                    normalizedDesc in TXXX_ARTIST_KEYS -> {
                        if (txxxArtist == null) txxxArtist = cleanedValue
                    }
                    normalizedDesc in TXXX_TITLE_KEYS -> {
                        if (txxxTitle == null) txxxTitle = cleanedValue
                    }
                    normalizedDesc in TXXX_ALBUM_KEYS -> {
                        if (txxxAlbum == null) txxxAlbum = cleanedValue
                    }
                    normalizedDesc in TXXX_ARTWORK_KEYS -> {
                        artworkCandidates.add(cleanedValue)
                    }
                    (normalizedDesc.isEmpty() || normalizedDesc == "text" || normalizedDesc == "info" || normalizedDesc == "metadata") -> {
                        if (txxxCombined == null) txxxCombined = cleanedValue
                    }
                }
            }

            val bestJson = jsonCandidates
                .asSequence()
                .filter { it.isMeaningful(stationName) }
                .maxByOrNull { scoreCandidate(it) }

            val standardId3 = buildFromParts(
                rawArtist = bundle.id3Artist,
                rawTitle = bundle.id3Title,
                rawAlbum = bundle.id3Album,
                rawArtworkUrl = firstValidImageUrl(artworkCandidates),
                stationName = stationName,
                source = MetadataSource.ID3_STANDARD
            )

            val vorbis = buildFromParts(
                rawArtist = bundle.vorbisArtist,
                rawTitle = bundle.vorbisTitle,
                rawAlbum = bundle.vorbisAlbum,
                rawArtworkUrl = firstValidImageUrl(artworkCandidates),
                stationName = stationName,
                source = MetadataSource.VORBIS
            )

            val customTxxx = buildFromParts(
                rawArtist = txxxArtist,
                rawTitle = txxxTitle ?: txxxCombined,
                rawAlbum = txxxAlbum,
                rawArtworkUrl = firstValidImageUrl(artworkCandidates),
                stationName = stationName,
                source = MetadataSource.ID3_CUSTOM
            )

            val groupingId3 = buildFromCombinedText(
                rawText = bundle.id3Grouping,
                rawAlbum = bundle.id3Album,
                rawArtworkUrl = firstValidImageUrl(artworkCandidates),
                stationName = stationName,
                source = MetadataSource.ID3_GROUPING
            )

            // Priority:
            // 1. Structured artist+track candidates (JSON > Standard ID3 > Vorbis > TXXX)
            // 2. Remaining meaningful candidates (JSON > Standard ID3 > Vorbis > TIT1 Grouping > TXXX)
            val orderedCandidates = listOfNotNull(bestJson, standardId3, vorbis, customTxxx, groupingId3)
            val winner = orderedCandidates.firstOrNull { it.hasArtistAndTrack() }
                ?: listOfNotNull(bestJson, standardId3, vorbis, groupingId3, customTxxx).firstOrNull()
                ?: return null

            // Enrich winner with complementary album/artwork from other frames in the same batch
            val fallbackAlbum = listOfNotNull(
                winner.album.takeIf { it.isNotBlank() },
                bestJson?.album?.takeIf { it.isNotBlank() },
                cleanAlbum(bundle.id3Album, stationName).takeIf { it.isNotBlank() },
                cleanAlbum(bundle.vorbisAlbum, stationName).takeIf { it.isNotBlank() },
                cleanAlbum(txxxAlbum, stationName).takeIf { it.isNotBlank() }
            ).firstOrNull().orEmpty()

            val fallbackArt = listOfNotNull(
                winner.artworkUrl.takeIf { it.isNotBlank() },
                bestJson?.artworkUrl?.takeIf { it.isNotBlank() },
                firstValidImageUrl(artworkCandidates)
            ).firstOrNull().orEmpty()

            winner.copy(
                album = fallbackAlbum,
                artworkUrl = fallbackArt
            ).takeIf { it.isMeaningful(stationName) }
        } catch (t: Throwable) {
            onDiagnostic?.invoke("normalize failed: ${t.javaClass.simpleName}: ${t.message}")
            null
        }
    }

    fun normalizeMediaMetadata(
        title: String?,
        artist: String?,
        album: String?,
        artworkUri: String?,
        writer: String?,
        stationName: String? = null,
        onDiagnostic: ((String) -> Unit)? = null
    ): NormalizedTrackMetadata? {
        return try {
            val fromStandard = buildFromParts(
                rawArtist = artist,
                rawTitle = title,
                rawAlbum = album,
                rawArtworkUrl = artworkUri,
                stationName = stationName,
                source = MetadataSource.MEDIA_METADATA
            )
            if (fromStandard != null) {
                return fromStandard
            }

            // Fallback: Media3 maps ID3 TEXT frames into MediaMetadata.writer
            if (!writer.isNullOrBlank()) {
                val fromWriterJson = parseJsonTrack(writer, stationName, onDiagnostic)
                if (fromWriterJson != null) {
                    val enrichedArt = fromWriterJson.artworkUrl.ifBlank {
                        cleanImageUrl(artworkUri)
                    }
                    val enrichedAlbum = fromWriterJson.album.ifBlank {
                        cleanAlbum(album, stationName)
                    }
                    return fromWriterJson.copy(album = enrichedAlbum, artworkUrl = enrichedArt)
                        .takeIf { it.isMeaningful(stationName) }
                }
            }

            null
        } catch (t: Throwable) {
            onDiagnostic?.invoke("normalizeMediaMetadata failed: ${t.javaClass.simpleName}: ${t.message}")
            null
        }
    }

    internal fun parseJsonTrack(
        rawPayload: String?,
        stationName: String? = null,
        onDiagnostic: ((String) -> Unit)? = null
    ): NormalizedTrackMetadata? {
        if (rawPayload.isNullOrBlank()) return null
        if (rawPayload.length > MAX_JSON_PAYLOAD_CHARS) {
            onDiagnostic?.invoke("Skipped oversized JSON metadata payload (${rawPayload.length} chars > $MAX_JSON_PAYLOAD_CHARS)")
            return null
        }
        val trimmed = rawPayload.trim()
        if (!looksLikeJsonObject(trimmed)) return null

        val root = try {
            lenientJson.parseToJsonElement(trimmed)
        } catch (t: Throwable) {
            onDiagnostic?.invoke("Malformed JSON metadata payload ignored (${t.javaClass.simpleName}: ${t.message?.take(120)})")
            return null
        }

        if (root !is JsonObject) {
            onDiagnostic?.invoke("JSON metadata root is not an object (${root.javaClass.simpleName})")
            return null
        }
        return extractFromJsonObject(
            obj = root,
            stationName = stationName,
            insideTrackScope = false,
            depth = 0,
            onDiagnostic = onDiagnostic
        )
    }

    private fun extractFromJsonObject(
        obj: JsonObject,
        stationName: String?,
        insideTrackScope: Boolean,
        depth: Int,
        onDiagnostic: ((String) -> Unit)?
    ): NormalizedTrackMetadata? {
        if (depth > MAX_JSON_DEPTH) {
            onDiagnostic?.invoke("JSON metadata exceeded max nesting depth ($MAX_JSON_DEPTH)")
            return null
        }

        val normalizedEntries = LinkedHashMap<String, JsonElement>(obj.size)
        for (entry in obj.entries) {
            val normalizedKey = normalizeKey(entry.key)
            if (normalizedKey.isNotEmpty() && !normalizedEntries.containsKey(normalizedKey)) {
                normalizedEntries[normalizedKey] = entry.value
            }
        }

        // 1. If this object explicitly defines a current-track scope (e.g. "present" / "current" / "nowPlaying"),
        // treat that scope as authoritative and do NOT fall back to siblings such as "future" or "show".
        for (currentKey in CURRENT_TRACK_CONTAINERS) {
            if (normalizedEntries.containsKey(currentKey)) {
                val child = normalizedEntries[currentKey] as? JsonObject
                if (child == null) {
                    onDiagnostic?.invoke("JSON scope '$currentKey' is null/non-object; skipping siblings")
                    return null
                }
                val resolved = extractFromJsonObject(
                    obj = child,
                    stationName = stationName,
                    insideTrackScope = true,
                    depth = depth + 1,
                    onDiagnostic = onDiagnostic
                )
                if (resolved == null) {
                    onDiagnostic?.invoke("JSON scope '$currentKey' contained no playable track; skipping siblings")
                }
                return resolved
            }
        }

        // 2. Check if this object itself declares a non-track class (commercial/jingle/promo).
        val itemClass = firstStringByKeys(normalizedEntries, CLASS_JSON_KEYS)
        if (itemClass != null && normalizeKey(itemClass) in NON_TRACK_CLASS_VALUES) {
            onDiagnostic?.invoke("Skipped non-track JSON metadata item (class='$itemClass')")
            return null
        }

        // 3. Try extracting track fields directly from this object.
        val directArtist = extractArtistFromObject(normalizedEntries)
        val directTitle = firstStringByKeys(normalizedEntries, TITLE_JSON_KEYS)
            ?: if (insideTrackScope || directArtist != null) {
                extractStringValue(normalizedEntries["name"])
            } else {
                null
            }
        val directCombined = firstStringByKeys(normalizedEntries, COMBINED_JSON_KEYS)
        val directAlbum = firstStringByKeys(normalizedEntries, ALBUM_JSON_KEYS)
        val directArt = firstValidImageUrlFromObject(normalizedEntries)

        val directCandidate = when {
            directArtist != null || directTitle != null -> buildFromParts(
                rawArtist = directArtist,
                rawTitle = directTitle,
                rawAlbum = directAlbum,
                rawArtworkUrl = directArt,
                stationName = stationName,
                source = MetadataSource.ID3_JSON
            )
            directCombined != null -> buildFromCombinedText(
                rawText = directCombined,
                rawAlbum = directAlbum,
                rawArtworkUrl = directArt,
                stationName = stationName,
                source = MetadataSource.ID3_JSON
            )
            else -> null
        }
        if (directCandidate != null) {
            return directCandidate
        }

        // 4. Recurse into known wrapper containers (e.g. songInfo, track, data), never into excluded containers.
        for (wrapperKey in WRAPPER_JSON_CONTAINERS) {
            if (wrapperKey in EXCLUDED_JSON_CONTAINERS) continue
            when (val child = normalizedEntries[wrapperKey]) {
                is JsonObject -> {
                    val nested = extractFromJsonObject(
                        obj = child,
                        stationName = stationName,
                        insideTrackScope = true,
                        depth = depth + 1,
                        onDiagnostic = onDiagnostic
                    )
                    if (nested != null) return nested
                }
                is JsonArray -> {
                    val firstObj = child.firstOrNull() as? JsonObject
                    if (firstObj != null) {
                        val nested = extractFromJsonObject(
                            obj = firstObj,
                            stationName = stationName,
                            insideTrackScope = true,
                            depth = depth + 1,
                            onDiagnostic = onDiagnostic
                        )
                        if (nested != null) return nested
                    }
                }
                else -> {}
            }
        }

        return null
    }

    private fun extractArtistFromObject(entries: Map<String, JsonElement>): String? {
        for (key in ARTIST_JSON_KEYS) {
            val elem = entries[key] ?: continue
            when (elem) {
                is JsonPrimitive -> {
                    val value = cleanString(elem.contentOrNull)
                    if (value.isNotEmpty()) return value
                }
                is JsonObject -> {
                    val nestedName = extractStringValue(elem["name"])
                        ?: extractStringValue(elem["title"])
                        ?: extractStringValue(elem["artist"])
                    if (!nestedName.isNullOrEmpty()) return nestedName
                }
                is JsonArray -> {
                    val names = elem.mapNotNull { item ->
                        when (item) {
                            is JsonPrimitive -> cleanString(item.contentOrNull).takeIf { it.isNotEmpty() }
                            is JsonObject -> extractStringValue(item["name"])
                            else -> null
                        }
                    }
                    if (names.isNotEmpty()) return names.joinToString(", ")
                }
            }
        }
        return null
    }

    private fun firstStringByKeys(entries: Map<String, JsonElement>, keys: Set<String>): String? {
        for (key in keys) {
            val value = extractStringValue(entries[key])
            if (!value.isNullOrEmpty()) return value
        }
        return null
    }

    private fun firstValidImageUrlFromObject(entries: Map<String, JsonElement>): String? {
        for (key in ARTWORK_JSON_KEYS) {
            val raw = extractStringValue(entries[key]) ?: continue
            val valid = cleanImageUrl(raw)
            if (valid.isNotEmpty()) return valid
        }
        return null
    }

    private fun extractStringValue(element: JsonElement?): String? {
        val primitive = element as? JsonPrimitive ?: return null
        if (!primitive.isString && primitive.contentOrNull == "null") return null
        val cleaned = cleanString(primitive.contentOrNull)
        return cleaned.takeIf { it.isNotEmpty() }
    }

    internal fun buildFromParts(
        rawArtist: String?,
        rawTitle: String?,
        rawAlbum: String?,
        rawArtworkUrl: String?,
        stationName: String?,
        source: MetadataSource
    ): NormalizedTrackMetadata? {
        val artist = cleanString(rawArtist)
        val title = cleanString(rawTitle)
        val album = cleanAlbum(rawAlbum, stationName)
        val artworkUrl = cleanImageUrl(rawArtworkUrl)

        if (title.isEmpty()) return null

        // If we have both structured artist and title, preserve them verbatim without lossy re-splitting.
        if (artist.isNotEmpty()) {
            val normalizedTitle = if (title.startsWith("$artist - ", ignoreCase = true) ||
                title.equals(artist, ignoreCase = true)
            ) {
                val stripped = title.removePrefix(artist).trimStart(' ', '-', '–', '—', ':', '|')
                cleanString(stripped).ifEmpty { title }
            } else {
                title
            }
            val displayTitle = if (normalizedTitle.equals(artist, ignoreCase = true)) {
                normalizedTitle
            } else {
                "$artist - $normalizedTitle"
            }
            return NormalizedTrackMetadata(
                artist = artist,
                track = normalizedTitle,
                title = displayTitle,
                album = album,
                artworkUrl = artworkUrl,
                source = source
            ).takeIf { it.isMeaningful(stationName) }
        }

        // Only a single title string was provided: attempt standard "Artist - Title" / technical tag splitting.
        return buildFromCombinedText(
            rawText = title,
            rawAlbum = album,
            rawArtworkUrl = artworkUrl,
            stationName = stationName,
            source = source
        )
    }

    internal fun buildFromCombinedText(
        rawText: String?,
        rawAlbum: String?,
        rawArtworkUrl: String?,
        stationName: String?,
        source: MetadataSource
    ): NormalizedTrackMetadata? {
        val fullTitle = cleanString(rawText)
        if (fullTitle.isEmpty()) return null

        var album = cleanAlbum(rawAlbum, stationName)
        if (album.isEmpty()) {
            val techAlbum = TECH_ALBUM_REGEX.find(fullTitle)?.groupValues?.getOrNull(1)
            album = cleanAlbum(techAlbum, stationName)
        }
        val artworkUrl = cleanImageUrl(rawArtworkUrl)

        // 1. Technical key/value style: artist="Name" title="Song"
        val techArtist = cleanString(TECH_ARTIST_REGEX.find(fullTitle)?.groupValues?.getOrNull(1))
        val techTitle = cleanString(TECH_TITLE_REGEX.find(fullTitle)?.groupValues?.getOrNull(1))
        if (techArtist.isNotEmpty() && techTitle.isNotEmpty()) {
            return NormalizedTrackMetadata(
                artist = techArtist,
                track = techTitle,
                title = "$techArtist - $techTitle",
                album = album,
                artworkUrl = artworkUrl,
                source = source
            ).takeIf { it.isMeaningful(stationName) }
        }

        // 2. Standard "Artist - Title" splitting
        val parts = fullTitle.split(ARTIST_TITLE_SPLIT_REGEX, 2)
        val resolvedArtist: String
        val resolvedTrack: String
        val resolvedTitle: String
        if (parts.size == 2) {
            resolvedArtist = sanitizeEmbeddedField(parts[0])
            resolvedTrack = sanitizeEmbeddedField(parts[1])
            resolvedTitle = when {
                resolvedArtist.isNotEmpty() && resolvedTrack.isNotEmpty() -> "$resolvedArtist - $resolvedTrack"
                resolvedTrack.isNotEmpty() -> resolvedTrack
                else -> resolvedArtist
            }
        } else {
            resolvedArtist = ""
            resolvedTrack = sanitizeEmbeddedField(fullTitle)
            resolvedTitle = resolvedTrack
        }

        return NormalizedTrackMetadata(
            artist = resolvedArtist,
            track = resolvedTrack,
            title = resolvedTitle,
            album = album,
            artworkUrl = artworkUrl,
            source = source
        ).takeIf { it.isMeaningful(stationName) }
    }

    private fun sanitizeEmbeddedField(input: String): String {
        val extracted = SANITIZE_TAG_REGEX.find(input)?.groupValues?.getOrNull(1) ?: input
        return cleanString(extracted)
    }

    internal fun cleanString(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val withoutControl = CONTROL_CHARS_REGEX.replace(raw, "")
        val collapsed = WHITESPACE_REGEX.replace(withoutControl, " ").trim()
        if (collapsed.isEmpty()) return ""
        if (collapsed.lowercase(Locale.ROOT) in PLACEHOLDER_VALUES) return ""
        return collapsed
    }

    private fun cleanAlbum(raw: String?, stationName: String?): String {
        val cleaned = cleanString(raw)
        if (cleaned.isEmpty()) return ""
        if (!stationName.isNullOrBlank() &&
            cleaned.lowercase(Locale.ROOT) == stationName.trim().lowercase(Locale.ROOT)
        ) {
            return ""
        }
        return cleaned
    }

    private fun cleanImageUrl(raw: String?): String {
        val cleaned = cleanString(raw)
        if (cleaned.isEmpty()) return ""
        return if (StreamLiveInfo.isLikelyImageUrl(cleaned)) cleaned else ""
    }

    private fun firstValidImageUrl(candidates: List<String>): String? {
        for (candidate in candidates) {
            val valid = cleanImageUrl(candidate)
            if (valid.isNotEmpty()) return valid
        }
        return null
    }

    private fun looksLikeJsonObject(text: String): Boolean {
        return text.length >= 2 && text.first() == '{'
    }

    private fun normalizeKey(key: String): String {
        return KEY_NORMALIZE_REGEX.replace(key.trim().lowercase(Locale.ROOT), "")
    }

    private fun scoreCandidate(candidate: NormalizedTrackMetadata): Int {
        var score = 0
        if (candidate.hasArtistAndTrack()) score += 10
        else if (candidate.title.isNotBlank()) score += 4
        if (candidate.album.isNotBlank()) score += 2
        if (candidate.artworkUrl.isNotBlank()) score += 2
        return score
    }
}
