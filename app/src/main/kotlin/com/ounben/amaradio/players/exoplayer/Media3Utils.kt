package com.ounben.amaradio.players.exoplayer

import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.support.v4.media.MediaMetadataCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.session.MediaConstants
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.utils.StationIconProvider
import java.io.ByteArrayOutputStream

@UnstableApi
object Media3Utils {
    
    /**
     * Compresses a Bitmap to JPEG bytes for MediaMetadata artworkData.
     * Call this on a background dispatcher (Dispatchers.IO) and pass the result via `artworkData`
     * to avoid blocking the Main Thread during playback or MediaSession queries.
     */
    fun compressBitmapToJpeg(bitmap: Bitmap?): ByteArray? {
        val safeBitmap = try {
            bitmap?.takeUnless { it.isRecycled }
        } catch (_: Exception) {
            null
        } ?: return null
        return try {
            val byteStream = ByteArrayOutputStream()
            safeBitmap.compress(Bitmap.CompressFormat.JPEG, 70, byteStream)
            byteStream.toByteArray()
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Centralized metadata builder for Radio Stations.
     */
    fun buildMetadata(
        station: DataRadioStation,
        liveTitle: String? = null,
        bitmap: Bitmap? = null,
        groupTitle: String? = null,
        coverArtUri: Uri? = null,
        artworkData: ByteArray? = null
    ): MediaMetadata {
        val stationName = station.Name
        
        // STRICT: Only use liveTitle if available. No fallbacks, no "old" data.
        val line2 = if (!liveTitle.isNullOrEmpty() && liveTitle != stationName) {
            liveTitle 
        } else {
            ""
        }
        
        val builder = MediaMetadata.Builder()
            .setTitle(stationName)
            .setDisplayTitle(stationName)
            .setArtist(line2)
            .setSubtitle(line2)
            .setAlbumTitle(stationName)
            .setAlbumArtist(stationName)
            .setStation(stationName)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .setIsBrowsable(false)
            .setIsPlayable(true)
            
        val artworkUri = coverArtUri ?: try {
            StationIconProvider.getIconUri(station.StationUuid, station.Name, station.IconUrl)
        } catch (_: Exception) {
            null
        }
        val safeBitmap = try {
            bitmap?.takeUnless { it.isRecycled }
        } catch (_: Exception) {
            null
        }
        val hasInlineArtwork = (artworkData != null && artworkData.isNotEmpty()) || safeBitmap != null
        
        if (!hasInlineArtwork && artworkUri != null) {
            builder.setArtworkUri(artworkUri)
        }

        val extras = Bundle().apply {
            putString("com.ounben.amaradio.STATION_ID", station.StationUuid)
            putString(MediaMetadataCompat.METADATA_KEY_TITLE, stationName)
            putString(MediaMetadataCompat.METADATA_KEY_ARTIST, line2)
            putString(MediaMetadataCompat.METADATA_KEY_ALBUM, stationName)
            putInt("androidx.media.utils.extras.CONTENT_TYPE", 1)
            putInt("androidx.media.utils.extras.MEDIA_TYPE", 1)
            if (!groupTitle.isNullOrEmpty()) {
                putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, groupTitle)
            }
            
            if (!hasInlineArtwork && artworkUri != null) {
                putString("android.media.metadata.DISPLAY_ICON_URI", artworkUri.toString())
            }
        }
        
        if (hasInlineArtwork) {
            val resolvedBytes = artworkData?.takeIf { it.isNotEmpty() } ?: compressBitmapToJpeg(safeBitmap)
            if (resolvedBytes != null) {
                builder.setArtworkData(resolvedBytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                if (safeBitmap != null && !safeBitmap.isRecycled) {
                    extras.putParcelable("android.media.metadata.DISPLAY_ICON", safeBitmap)
                }
            } else if (artworkUri != null) {
                builder.setArtworkUri(artworkUri)
                extras.putString("android.media.metadata.DISPLAY_ICON_URI", artworkUri.toString())
            }
        }
        
        builder.setExtras(extras)
        return builder.build()
    }

    /**
     * Builds metadata specifically for browsable folders in Android Auto.
     */
    fun buildFolderMetadata(
        title: String,
        iconUri: Uri?,
        subtitle: String? = null,
        mediaType: Int = MediaMetadata.MEDIA_TYPE_MUSIC,
        groupTitle: String? = null
    ): MediaMetadata {
        return MediaMetadata.Builder()
            .setTitle(title)
            .apply {
                if (!subtitle.isNullOrEmpty()) {
                    setSubtitle(subtitle)
                }
            }
            .setIsBrowsable(true)
            .setIsPlayable(false)
            .setMediaType(mediaType)
            .setArtworkUri(iconUri)
            .setExtras(Bundle().apply {
                putInt("androidx.media.utils.extras.CONTENT_TYPE", 1)
                putInt(
                    MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                    MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_LIST_ITEM
                )
                if (!groupTitle.isNullOrEmpty()) {
                    putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, groupTitle)
                }
                if (iconUri != null) {
                    putString("android.media.metadata.DISPLAY_ICON_URI", iconUri.toString())
                }
            })
            .build()
    }
    
    /**
     * Factory for extractors optimized for live radio streams.
     * We DISABLE seeking and indexing flags as they cause long delays 
     * while the player tries to "calculate" the duration of an infinite stream.
     */
    fun getRadioExtractorsFactory(): DefaultExtractorsFactory {
        return DefaultExtractorsFactory()
            .setMp3ExtractorFlags(Mp3Extractor.FLAG_DISABLE_ID3_METADATA)
            .setAdtsExtractorFlags(0)
    }

    /**
     * Builds a MediaItem optimized for infinite live radio streams.
     */
    fun buildLiveMediaItem(uri: Uri, metadata: MediaMetadata?, mediaId: String? = null): MediaItem {
        val liveConfig = MediaItem.LiveConfiguration.Builder()
            .setMaxPlaybackSpeed(1.0f)
            .setMinPlaybackSpeed(1.0f)
            .setTargetOffsetMs(C.TIME_UNSET)
            .build()

        return MediaItem.Builder()
            .setUri(uri)
            .apply { 
                if (mediaId != null) setMediaId(mediaId)
                if (metadata != null) setMediaMetadata(metadata)
            }
            .setLiveConfiguration(liveConfig)
            .build()
    }
}
