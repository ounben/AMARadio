package com.ounben.amaradio.station.live

import android.os.Parcelable
import android.util.Log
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
        try {
            val mutableMetadata = rawMetadata?.let { HashMap(it) } ?: HashMap()
            mutableMetadata[key] = value ?: ""
            rawMetadata = mutableMetadata
            updateFromMetadata()
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to add metadata key='$key'", t)
        }
    }

    private fun updateFromMetadata() {
        try {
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
            val techAlbum = TECH_ALBUM_REGEX.find(fullTitle)?.groupValues?.getOrNull(1)
            if (!techAlbum.isNullOrBlank()) {
                album = techAlbum.trim()
            }

            // 1. Pattern: artist="Name" title="Song" (Pure Technical iHeart style)
            val techArtist = TECH_ARTIST_REGEX.find(fullTitle)?.groupValues?.getOrNull(1)
            val techTitle = TECH_TITLE_REGEX.find(fullTitle)?.groupValues?.getOrNull(1)

            if (techArtist != null && techTitle != null) {
                artist = techArtist.trim()
                track = techTitle.trim()
                title = "$artist - $track"
                return
            }

            // 2. Pattern: Standard "Artist - Title" (including Unicode dashes/minus like U+02D7 "˗", em-dash "—", minus "−")
            val parts = fullTitle.split(ARTIST_TITLE_SPLIT_REGEX, 2)
            if (parts.size == 2) {
                artist = sanitizeMetadataField(parts[0])
                track = sanitizeMetadataField(parts[1])
                title = if (artist.isNotEmpty()) "$artist - $track" else track
            } else {
                artist = ""
                track = sanitizeMetadataField(fullTitle)
                title = track
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to parse StreamLiveInfo metadata", t)
        }
    }

    private fun sanitizeMetadataField(input: String): String {
        return try {
            val match = SANITIZE_TAG_REGEX.find(input)
            match?.groupValues?.getOrNull(1)?.trim() ?: input.trim()
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to sanitize metadata field", t)
            input.trim()
        }
    }

    fun hasArtistAndTrack(): Boolean {
        return artist.isNotEmpty() && track.isNotEmpty()
    }

    fun hasArtistAndAlbum(): Boolean {
        return artist.isNotEmpty() && album.isNotEmpty()
    }

    companion object {
        private const val TAG = "StreamLiveInfo"
        private val TECH_ALBUM_REGEX = Regex("""album="([^"]+)"""", RegexOption.IGNORE_CASE)
        private val TECH_ARTIST_REGEX = Regex("""artist="([^"]+)"""", RegexOption.IGNORE_CASE)
        private val TECH_TITLE_REGEX = Regex("""(?:title|text)="([^"]+)"""", RegexOption.IGNORE_CASE)
        private val ARTIST_TITLE_SPLIT_REGEX = Regex("""\s+[\p{Pd}\u02D7\u2212:|]\s+|\s+by\s+""", RegexOption.IGNORE_CASE)
        private val SANITIZE_TAG_REGEX = Regex("""(?:text|title|artist)="([^"]+)"""", RegexOption.IGNORE_CASE)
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

        fun fromStructured(
            artist: String = "",
            track: String = "",
            title: String = "",
            album: String = "",
            streamArtUrl: String = ""
        ): StreamLiveInfo {
            val cleanArtist = artist.trim()
            val cleanTrack = track.trim()
            val resolvedTitle = title.trim().ifEmpty {
                when {
                    cleanArtist.isNotEmpty() && cleanTrack.isNotEmpty() -> "$cleanArtist - $cleanTrack"
                    cleanTrack.isNotEmpty() -> cleanTrack
                    else -> cleanArtist
                }
            }
            val cleanAlbum = album.trim()
            val cleanArtUrl = streamArtUrl.trim().takeIf { isLikelyImageUrl(it) }.orEmpty()
            return StreamLiveInfo(
                rawMetadata = null,
                title = resolvedTitle,
                artist = cleanArtist,
                track = cleanTrack,
                album = cleanAlbum,
                streamArtUrl = cleanArtUrl
            )
        }

        fun isLikelyImageUrl(raw: String): Boolean {
            return try {
                val url = raw.trim()
                val lower = url.lowercase(java.util.Locale.ROOT)
                if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
                    return false
                }
                IMAGE_EXT_REGEX.containsMatchIn(url) || IMAGE_PATH_HINT_REGEX.containsMatchIn(url)
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to validate image URL", t)
                false
            }
        }
    }
}
