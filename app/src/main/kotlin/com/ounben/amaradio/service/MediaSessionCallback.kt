package com.ounben.amaradio.service

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.ounben.amaradio.AppEventManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.guava.future

class MediaSessionCallback(
    private val context: Context,
    private val amaradioBrowser: AMARadioBrowser
) : MediaLibrarySession.Callback {

    private val scope = CoroutineScope(
        Dispatchers.Main + SupervisorJob() + CoroutineExceptionHandler { _, throwable ->
            Log.e(TAG, "Uncaught coroutine exception in MediaSessionCallback", throwable)
        }
    )

    override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
        return try {
            val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                .add(SessionCommand.COMMAND_CODE_LIBRARY_GET_CHILDREN)
                .add(SessionCommand.COMMAND_CODE_LIBRARY_GET_ITEM)
                .add(SessionCommand.COMMAND_CODE_LIBRARY_GET_LIBRARY_ROOT)
                .add(SessionCommand.COMMAND_CODE_LIBRARY_SUBSCRIBE)
                .build()

            val playerCommands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
                .add(Player.COMMAND_SEEK_TO_NEXT)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                .add(Player.COMMAND_STOP)
                .add(Player.COMMAND_PLAY_PAUSE)
                .build()

            MediaSession.ConnectionResult.accept(
                sessionCommands,
                playerCommands
            )
        } catch (t: Throwable) {
            Log.e(TAG, "onConnect failed, falling back to default", t)
            super.onConnect(session, controller)
        }
    }

    override fun onGetLibraryRoot(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?): ListenableFuture<LibraryResult<MediaItem>> {
        return try {
            amaradioBrowser.onGetLibraryRoot(browser, params)
        } catch (t: Throwable) {
            Log.e(TAG, "onGetLibraryRoot failed", t)
            Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_UNKNOWN))
        }
    }

    override fun onGetChildren(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String, page: Int, pageSize: Int, params: LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        return try {
            amaradioBrowser.onGetChildren(browser, parentId, page, pageSize, params)
        } catch (t: Throwable) {
            Log.e(TAG, "onGetChildren failed for parentId=$parentId", t)
            Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_UNKNOWN))
        }
    }

    override fun onGetItem(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String): ListenableFuture<LibraryResult<MediaItem>> {
        return try {
            amaradioBrowser.onGetItem(browser, mediaId)
        } catch (t: Throwable) {
            Log.e(TAG, "onGetItem failed for mediaId=$mediaId", t)
            Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_UNKNOWN))
        }
    }

    override fun onSearch(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, query: String, params: LibraryParams?): ListenableFuture<LibraryResult<Void>> {
        return try {
            session.notifySearchResultChanged(browser, query, 10, params)
            Futures.immediateFuture(LibraryResult.ofVoid())
        } catch (t: Throwable) {
            Log.w(TAG, "onSearch failed for query='$query'", t)
            Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_UNKNOWN))
        }
    }

    override fun onSetMediaItems(session: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        return scope.future {
            try {
                val resolvedItems = mediaItems.map { item ->
                    var finalItem = item
                    try {
                        val searchQuery = item.requestMetadata.searchQuery

                        // 1. Resolve Search Query or Browsed MediaId to Station ID (+ optional Playlist ID)
                        val resolved = if (!searchQuery.isNullOrEmpty()) {
                            amaradioBrowser.resolvePlaybackByKeywords(searchQuery)
                        } else {
                            val sid = AMARadioBrowser.stationIdFromMediaId(item.mediaId)
                            if (sid.isNotEmpty()) {
                                AMARadioBrowser.ResolvedMedia(
                                    stationId = sid,
                                    playlistId = AMARadioBrowser.playlistIdFromMediaId(item.mediaId),
                                    listId = AMARadioBrowser.listIdFromMediaId(item.mediaId)
                                )
                            } else {
                                null
                            }
                        }
                        val stationId = resolved?.stationId
                        val playlistId = resolved?.playlistId
                        val listId = resolved?.listId

                        if (!stationId.isNullOrEmpty()) {
                            // 2. Notify Service to start playback with proper warnings/history/list queue
                            val intent = Intent(BROADCAST_PLAY_STATION_BY_ID)
                            intent.putExtra(EXTRA_STATION_ID, stationId)
                            if (!playlistId.isNullOrEmpty()) {
                                intent.putExtra(EXTRA_PLAYLIST_ID, playlistId)
                            }
                            if (!listId.isNullOrEmpty()) {
                                intent.putExtra(EXTRA_LIST_ID, listId)
                            }
                            AppEventManager.sendEvent(intent)

                            // 3. Build valid MediaItem for immediate player preparation
                            val service = context as? PlayerService
                            val station = service?.amaradioBrowser?.getStationById(stationId)
                            if (station != null) {
                                val streamUrl = (if (!station.playableUrl.isNullOrEmpty()) station.playableUrl else station.StreamUrl) ?: ""
                                if (streamUrl.isNotEmpty()) {
                                    val fullMetadata = com.ounben.amaradio.players.exoplayer.Media3Utils.buildMetadata(station)
                                    finalItem = com.ounben.amaradio.players.exoplayer.Media3Utils.buildLiveMediaItem(
                                        streamUrl.toUri(),
                                        fullMetadata,
                                        station.StationUuid
                                    )
                                }
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e(TAG, "Failed to resolve media item ${item.mediaId} in onSetMediaItems", t)
                    }
                    finalItem
                }
                MediaSession.MediaItemsWithStartPosition(resolvedItems, startIndex, startPositionMs)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "onSetMediaItems failed", t)
                MediaSession.MediaItemsWithStartPosition(mediaItems, startIndex, startPositionMs)
            }
        }
    }

    override fun onAddMediaItems(session: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>): ListenableFuture<MutableList<MediaItem>> {
        val resolvedItems = mediaItems.map { item ->
            try {
                val stationId = AMARadioBrowser.stationIdFromMediaId(item.mediaId)
                val service = context as? PlayerService
                val station = service?.amaradioBrowser?.getStationById(stationId)

                if (station != null) {
                    val streamUrl = (if (!station.playableUrl.isNullOrEmpty()) station.playableUrl else station.StreamUrl) ?: ""
                    if (streamUrl.isNotEmpty()) {
                        val fullMetadata = com.ounben.amaradio.players.exoplayer.Media3Utils.buildMetadata(station)
                        return@map com.ounben.amaradio.players.exoplayer.Media3Utils.buildLiveMediaItem(
                            streamUrl.toUri(),
                            fullMetadata,
                            item.mediaId
                        )
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to resolve media item ${item.mediaId} in onAddMediaItems", t)
            }
            item
        }.toMutableList()

        return Futures.immediateFuture(resolvedItems)
    }

    @Deprecated("Deprecated in Media3")
    override fun onPlaybackResumption(session: MediaSession, controller: MediaSession.ControllerInfo): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        return try {
            val player = session.player
            val currentItem = player.currentMediaItem

            if (currentItem != null) {
                Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(listOf(currentItem), 0, 0))
            } else {
                // Fallback: If no item is set, query most recent station from saved source or history/favorites
                val app = context.applicationContext as? com.ounben.amaradio.AMARadioApp
                val service = context as? PlayerService

                if (service?.itsCurrentStation == null && app != null && PlaybackSource.needsDeferredRestore(app)) {
                    return scope.future {
                        val station = service?.itsCurrentStation
                            ?: PlaybackSource.awaitAndGetLastPlayedStation(app)
                            ?: app.historyManager.first
                            ?: app.favouriteManager.first
                            ?: app.customStationManager.first
                        buildResumptionResult(service, station)
                            ?: throw UnsupportedOperationException("No media item to resume")
                    }
                }

                val station = service?.itsCurrentStation
                    ?: app?.let { PlaybackSource.getLastPlayedStation(it) }
                    ?: app?.historyManager?.first
                    ?: app?.favouriteManager?.first
                    ?: app?.customStationManager?.first

                val result = buildResumptionResult(service, station)
                if (result != null) {
                    Futures.immediateFuture(result)
                } else {
                    Futures.immediateFailedFuture(UnsupportedOperationException("No media item to resume"))
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "onPlaybackResumption failed", t)
            Futures.immediateFailedFuture(UnsupportedOperationException("Failed to resume playback", t))
        }
    }

    private fun buildResumptionResult(
        service: PlayerService?,
        station: com.ounben.amaradio.station.DataRadioStation?
    ): MediaSession.MediaItemsWithStartPosition? {
        val streamUrl = if (station != null) {
            (if (!station.playableUrl.isNullOrEmpty()) station.playableUrl else station.StreamUrl) ?: ""
        } else {
            ""
        }
        if (station == null || streamUrl.isEmpty()) return null
        if (service?.itsCurrentStation == null) {
            service?.setStation(station)
        }
        val fullMetadata = com.ounben.amaradio.players.exoplayer.Media3Utils.buildMetadata(station)
        val item = com.ounben.amaradio.players.exoplayer.Media3Utils.buildLiveMediaItem(
            streamUrl.toUri(),
            fullMetadata,
            station.StationUuid
        )
        return MediaSession.MediaItemsWithStartPosition(listOf(item), 0, 0)
    }

    companion object {
        private const val TAG = "MediaSessionCallback"
        const val BROADCAST_PLAY_STATION_BY_ID = "PLAY_STATION_BY_ID"
        const val EXTRA_STATION_ID = "STATION_ID"
        const val EXTRA_PLAYLIST_ID = "PLAYLIST_ID"
        const val EXTRA_LIST_ID = "LIST_ID"
        const val ACTION_PLAY_STATION_BY_UUID = "PLAY_STATION_BY_UUID"
        const val EXTRA_STATION_UUID = "STATION_UUID"
    }
}
