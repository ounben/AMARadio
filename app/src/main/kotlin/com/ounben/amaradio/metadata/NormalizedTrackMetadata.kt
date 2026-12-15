package com.ounben.amaradio.metadata

import com.ounben.amaradio.station.live.StreamLiveInfo
import java.util.Locale

enum class MetadataSource {
    ID3_JSON,
    ID3_STANDARD,
    ID3_GROUPING,
    ID3_CUSTOM,
    VORBIS,
    MEDIA_METADATA,
    ICY
}

/**
 * Pure, immutable representation of normalized live-stream track metadata.
 * Decoupled from Android/Media3 framework types for clean parsing and JVM unit testing.
 */
data class NormalizedTrackMetadata(
    val artist: String = "",
    val track: String = "",
    val title: String = "",
    val album: String = "",
    val artworkUrl: String = "",
    val source: MetadataSource = MetadataSource.MEDIA_METADATA
) {
    fun hasArtistAndTrack(): Boolean = artist.isNotBlank() && track.isNotBlank()

    fun isMeaningful(stationName: String? = null): Boolean {
        val effectiveTitle = title.ifBlank { track }
        if (effectiveTitle.isBlank()) return false
        if (!stationName.isNullOrBlank()) {
            val normalizedStation = stationName.trim().lowercase(Locale.ROOT)
            if (effectiveTitle.trim().lowercase(Locale.ROOT) == normalizedStation) {
                return false
            }
            if (artist.isBlank() && track.trim().lowercase(Locale.ROOT) == normalizedStation) {
                return false
            }
        }
        return true
    }

    fun toStreamLiveInfo(): StreamLiveInfo {
        return StreamLiveInfo.fromStructured(
            artist = artist,
            track = track,
            title = title,
            album = album,
            streamArtUrl = artworkUrl
        )
    }
}
