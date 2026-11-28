package com.ounben.amaradio.station.live

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class StreamLiveInfo(
    var rawMetadata: Map<String, String>? = null,
    var title: String = "",
    var artist: String = "",
    var track: String = "",
    var album: String = "",
    var streamArtUrl: String = "",
    var artUrl: String = ""
) : Parcelable {

    init {
        updateFromMetadata()
    }

    fun addMetadata(key: String, value: String?) {
        val mutableMetadata = rawMetadata?.toMutableMap() ?: HashMap()
        mutableMetadata[key] = value ?: ""
        rawMetadata = mutableMetadata
        updateFromMetadata()
    }

    private fun updateFromMetadata() {
        val meta = rawMetadata
        if (meta != null) {
            // Step 1 candidate: direct artwork URL from ICY fields (e.g. StreamUrl, StreamArt, CoverUrl)
            val candidateArtUrl = findRawValueIgnoreCase(
                meta,
                "StreamArt", "CoverUrl", "ImageUrl", "ArtworkUrl", "artwork", "StreamUrl"
            )
            if (!candidateArtUrl.isNullOrBlank() && isLikelyImageUrl(candidateArtUrl)) {
                streamArtUrl = candidateArtUrl.trim()
            }

            // Step 2 candidate: separate album field in ICY/Vorbis raw metadata
            val rawAlbum = findRawValueIgnoreCase(meta, "Album", "StreamAlbum")
            if (!rawAlbum.isNullOrBlank()) {
                album = rawAlbum.trim()
            }
        }

        val fullTitle = meta?.get("StreamTitle") ?: ""
        if (fullTitle.isEmpty()) return

        // Embedded album="..." tag (iHeart / extended technical ICY style)
        val techAlbum = Regex("""album="([^"]+)"""", RegexOption.IGNORE_CASE).find(fullTitle)?.groupValues?.get(1)
        if (!techAlbum.isNullOrBlank()) {
            album = techAlbum.trim()
        }

        // 1. Pattern: artist="Name" title="Song" (Pure Technical iHeart style)
        val techArtist = Regex("""artist="([^"]+)"""", RegexOption.IGNORE_CASE).find(fullTitle)?.groupValues?.get(1)
        val techTitle = Regex("""(?:title|text)="([^"]+)"""", RegexOption.IGNORE_CASE).find(fullTitle)?.groupValues?.get(1)

        if (techArtist != null && techTitle != null) {
            artist = techArtist.trim()
            track = techTitle.trim()
            title = "$artist - $track"
            return
        }

        // 2. Pattern: Standard "Artist - Title" (including Unicode dashes/minus like U+02D7 "˗", em-dash "—", minus "−")
        val parts = fullTitle.split(Regex("""\s+[\p{Pd}\u02D7\u2212:|]\s+|\s+by\s+""", RegexOption.IGNORE_CASE), 2)
        if (parts.size == 2) {
            artist = sanitizeMetadataField(parts[0])
            track = sanitizeMetadataField(parts[1])
            title = if (artist.isNotEmpty()) "$artist - $track" else track
        } else {
            artist = ""
            track = sanitizeMetadataField(fullTitle)
            title = track
        }
    }

    private fun sanitizeMetadataField(input: String): String {
        val tagPattern = Regex("""(?:text|title|artist)="([^"]+)"""", RegexOption.IGNORE_CASE)
        val match = tagPattern.find(input)
        return if (match != null) match.groupValues[1].trim() else input.trim()
    }

    fun hasArtistAndTrack(): Boolean {
        return artist.isNotEmpty() && track.isNotEmpty()
    }

    fun hasArtistAndAlbum(): Boolean {
        return artist.isNotEmpty() && album.isNotEmpty()
    }

    companion object {
        private val IMAGE_EXT_REGEX = Regex("""\.(?:jpe?g|png|webp|avif)(?:$|\?)""", RegexOption.IGNORE_CASE)
        private val IMAGE_PATH_HINT_REGEX = Regex(
            """(/cover|/artwork|/albumart|/thumb|mzstatic\.com|coverartarchive\.org|scdn\.co|deezer\.com/images/cover)""",
            RegexOption.IGNORE_CASE
        )

        private fun findRawValueIgnoreCase(map: Map<String, String>, vararg keys: String): String? {
            for (target in keys) {
                map[target]?.takeIf { it.isNotBlank() }?.let { return it }
                map.entries.firstOrNull { it.key.equals(target, ignoreCase = true) && it.value.isNotBlank() }
                    ?.let { return it.value }
            }
            return null
        }

        fun isLikelyImageUrl(raw: String): Boolean {
            val url = raw.trim()
            if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
                return false
            }
            return IMAGE_EXT_REGEX.containsMatchIn(url) || IMAGE_PATH_HINT_REGEX.containsMatchIn(url)
        }
    }
}
