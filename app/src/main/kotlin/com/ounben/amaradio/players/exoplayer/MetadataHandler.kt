package com.ounben.amaradio.players.exoplayer

import android.util.Log
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.icy.IcyHeaders
import androidx.media3.extractor.metadata.icy.IcyInfo
import androidx.media3.extractor.metadata.id3.CommentFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.id3.UrlLinkFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import com.ounben.amaradio.Utils
import com.ounben.amaradio.metadata.NormalizedTrackMetadata
import com.ounben.amaradio.metadata.RawMetadataBundle
import com.ounben.amaradio.metadata.TrackMetadataNormalizer
import com.ounben.amaradio.station.live.ShoutcastInfo
import com.ounben.amaradio.station.live.StreamLiveInfo
import java.util.Locale

@UnstableApi
object MetadataHandler {
    private const val TAG = "MetadataHandler"

    /**
     * Centralized metadata adapter for Media3 Player.Listener.onMetadata().
     * Extracts Icecast headers, Vorbis comments, and ID3 frames (TIT1, TIT2, TPE1, TALB,
     * TEXT, TXXX, COMM, URL links) with per-entry fault isolation and delegates normalization
     * to [TrackMetadataNormalizer].
     *
     * Note: IcyInfo is intentionally ignored here because IcyDataSource parses ICY inline
     * metadata with tighter timing and without double-parsing.
     *
     * @return The normalized metadata if a meaningful track update was emitted, or null otherwise.
     */
    fun handleMetadata(
        metadata: Metadata,
        stationName: String? = null,
        onStreamLiveInfo: (StreamLiveInfo) -> Unit,
        onShoutcastInfo: (ShoutcastInfo) -> Unit,
    ): NormalizedTrackMetadata? {
        return try {
            val debugEnabled = Utils.isDebug
            val debugLog: ((String) -> Unit)? = if (debugEnabled) { msg -> Log.d(TAG, msg) } else null

            var vorbisTitle: String? = null
            var vorbisArtist: String? = null
            var vorbisAlbum: String? = null

            var id3Title: String? = null
            var id3Artist: String? = null
            var id3AlbumArtist: String? = null
            var id3Album: String? = null
            var id3Grouping: String? = null
            val id3TextPayloads = ArrayList<String>()
            val id3CustomFields = ArrayList<Pair<String?, String>>()
            val artworkUrlCandidates = ArrayList<String>()
            val seenFrames = if (debugEnabled) ArrayList<String>(metadata.length()) else null

            for (i in 0 until metadata.length()) {
                try {
                    when (val entry = metadata[i]) {
                        is IcyInfo -> {
                            seenFrames?.add("IcyInfo(ignored)")
                            // IGNORED: IcyDataSource handles progressive ICY metadata
                            // to avoid flickering and sync issues.
                        }
                        is IcyHeaders -> {
                            seenFrames?.add("IcyHeaders")
                            val shoutcastInfo = ShoutcastInfo()
                            shoutcastInfo.audioName = entry.name
                            shoutcastInfo.bitrate = entry.bitrate / 1000
                            try {
                                onShoutcastInfo(shoutcastInfo)
                            } catch (t: Throwable) {
                                Log.w(TAG, "onShoutcastInfo callback failed", t)
                            }
                        }
                        is VorbisComment -> {
                            val key = entry.key.uppercase(Locale.ROOT)
                            seenFrames?.add("Vorbis:$key")
                            when (key) {
                                "TITLE" -> vorbisTitle = entry.value
                                "ARTIST" -> vorbisArtist = entry.value
                                "ALBUM" -> vorbisAlbum = entry.value
                            }
                        }
                        is TextInformationFrame -> {
                            val frameId = entry.id.uppercase(Locale.ROOT)
                            seenFrames?.add(
                                if (frameId == "TXXX" && !entry.description.isNullOrBlank()) {
                                    "ID3:TXXX(${entry.description})"
                                } else {
                                    "ID3:$frameId"
                                }
                            )
                            val primaryValue = entry.values.firstOrNull { it.isNotBlank() } ?: continue
                            when (frameId) {
                                "TIT2", "TT2" -> if (id3Title == null) id3Title = primaryValue
                                "TPE1", "TP1" -> if (id3Artist == null) id3Artist = primaryValue
                                "TPE2", "TP2" -> if (id3AlbumArtist == null) id3AlbumArtist = primaryValue
                                "TALB", "TAL" -> if (id3Album == null) id3Album = primaryValue
                                "TIT1", "TT1" -> if (id3Grouping == null) id3Grouping = primaryValue
                                "TEXT", "TXT" -> entry.values.filter { it.isNotBlank() }.forEach { id3TextPayloads.add(it) }
                                "TXXX", "TXX" -> entry.values.filter { it.isNotBlank() }.forEach { value ->
                                    id3CustomFields.add(entry.description to value)
                                }
                            }
                        }
                        is CommentFrame -> {
                            seenFrames?.add("ID3:COMM")
                            if (entry.text.isNotBlank()) {
                                id3TextPayloads.add(entry.text)
                            }
                        }
                        is UrlLinkFrame -> {
                            seenFrames?.add("ID3:${entry.id}")
                            if (entry.url.isNotBlank()) {
                                artworkUrlCandidates.add(entry.url)
                            }
                        }
                        else -> {
                            seenFrames?.add(entry.javaClass.simpleName)
                        }
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed to process metadata entry[$i] of ${metadata.length()}", t)
                }
            }

            val bundle = RawMetadataBundle(
                vorbisTitle = vorbisTitle,
                vorbisArtist = vorbisArtist,
                vorbisAlbum = vorbisAlbum,
                id3Title = id3Title,
                id3Artist = id3Artist ?: id3AlbumArtist,
                id3Album = id3Album,
                id3Grouping = id3Grouping,
                id3TextPayloads = id3TextPayloads,
                id3CustomFields = id3CustomFields,
                artworkUrlCandidates = artworkUrlCandidates,
            )

            val normalized = TrackMetadataNormalizer.normalize(bundle, stationName, debugLog)
            if (normalized == null) {
                if (debugEnabled && !seenFrames.isNullOrEmpty()) {
                    Log.d(TAG, "onMetadata yielded no track update (frames=${seenFrames.joinToString()})")
                }
                return null
            }

            if (debugEnabled) {
                Log.d(
                    TAG,
                    "onMetadata resolved [${normalized.source}] (frames=${seenFrames?.joinToString()}): " +
                        "artist='${normalized.artist}', track='${normalized.track}', " +
                        "album='${normalized.album}', hasArt=${normalized.artworkUrl.isNotEmpty()}"
                )
            }
            onStreamLiveInfo(normalized.toStreamLiveInfo())
            normalized
        } catch (t: Throwable) {
            Log.w(TAG, "handleMetadata failed", t)
            null
        }
    }

    /**
     * Fallback for HLS or other streams where metadata is surfaced only via MediaMetadata.
     *
     * @return The normalized metadata if a meaningful track update was emitted, or null otherwise.
     */
    fun handleMediaMetadata(
        mediaMetadata: MediaMetadata,
        stationName: String?,
        onStreamLiveInfo: (StreamLiveInfo) -> Unit,
    ): NormalizedTrackMetadata? {
        return try {
            val debugEnabled = Utils.isDebug
            val debugLog: ((String) -> Unit)? = if (debugEnabled) { msg -> Log.d(TAG, msg) } else null

            // Guard: Ignore static station metadata pushed by PlayerService to prevent
            // flickering back to the station name.
            if (mediaMetadata.extras?.containsKey("com.ounben.amaradio.STATION_ID") == true) {
                return null
            }

            val normalized = TrackMetadataNormalizer.normalizeMediaMetadata(
                title = mediaMetadata.title?.toString(),
                artist = mediaMetadata.artist?.toString(),
                album = mediaMetadata.albumTitle?.toString(),
                artworkUri = mediaMetadata.artworkUri?.toString(),
                writer = mediaMetadata.writer?.toString(),
                stationName = stationName,
                onDiagnostic = debugLog,
            ) ?: return null

            if (debugEnabled) {
                Log.d(
                    TAG,
                    "onMediaMetadataChanged resolved [${normalized.source}]: " +
                        "artist='${normalized.artist}', track='${normalized.track}', " +
                        "album='${normalized.album}', hasArt=${normalized.artworkUrl.isNotEmpty()}"
                )
            }
            onStreamLiveInfo(normalized.toStreamLiveInfo())
            normalized
        } catch (t: Throwable) {
            Log.w(TAG, "handleMediaMetadata failed", t)
            null
        }
    }
}
