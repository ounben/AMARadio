package com.ounben.amaradio.service

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.ounben.amaradio.AppEventManager
import com.ounben.amaradio.R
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
            // Grant all library commands (incl. search / unsubscribe) plus custom Favorite & Shuffle commands
            val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                .add(ADD_FAVORITE_SESSION_COMMAND)
                .add(SHUFFLE_SESSION_COMMAND)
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

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle
    ): ListenableFuture<SessionResult> {
        when (customCommand.customAction) {
            COMMAND_ADD_FAVORITE -> {
                return try {
                    val service = context as? PlayerService
                    if (service != null) {
                        service.addCurrentStationToFavoritesFromMediaSession()
                        Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    } else {
                        Log.w(TAG, "onCustomCommand($COMMAND_ADD_FAVORITE): context is not PlayerService")
                        Futures.immediateFuture(SessionResult(SessionError.ERROR_UNKNOWN))
                    }
                } catch (t: Throwable) {
                    Log.e(TAG, "onCustomCommand($COMMAND_ADD_FAVORITE) failed", t)
                    Futures.immediateFuture(SessionResult(SessionError.ERROR_UNKNOWN))
                }
            }
            COMMAND_SHUFFLE_PLAY -> {
                return try {
                    val service = context as? PlayerService
                    if (service != null) {
                        service.playRandomStationFromMediaSession()
                        Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    } else {
                        Log.w(TAG, "onCustomCommand($COMMAND_SHUFFLE_PLAY): context is not PlayerService")
                        Futures.immediateFuture(SessionResult(SessionError.ERROR_UNKNOWN))
                    }
                } catch (t: Throwable) {
                    Log.e(TAG, "onCustomCommand($COMMAND_SHUFFLE_PLAY) failed", t)
                    Futures.immediateFuture(SessionResult(SessionError.ERROR_UNKNOWN))
                }
            }
        }
        return super.onCustomCommand(session, controller, customCommand, args)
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
        return scope.future {
            try {
                val count = amaradioBrowser.search(query).size
                session.notifySearchResultChanged(browser, query, count, params)
                LibraryResult.ofVoid()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "onSearch failed for query='$query'", t)
                LibraryResult.ofError(SessionError.ERROR_UNKNOWN)
            }
        }
    }

    override fun onGetSearchResult(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, query: String, page: Int, pageSize: Int, params: LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        return try {
            amaradioBrowser.onGetSearchResult(browser, query, page, pageSize, params)
        } catch (t: Throwable) {
            Log.e(TAG, "onGetSearchResult failed for query='$query'", t)
            Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_UNKNOWN))
        }
    }

    override fun onSetMediaItems(session: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        return scope.future {
            val service = context as? PlayerService
            var hadSearchRequest = false
            val resolvedItems = mediaItems.mapNotNull { item ->
                try {
                    // Items that already carry a playable URI need no resolution.
                    if (item.localConfiguration != null) return@mapNotNull item

                    val searchQuery = item.requestMetadata.searchQuery
                    val isSearch = searchQuery != null || item.mediaId.isEmpty()
                    if (isSearch) hadSearchRequest = true

                    // 1. Resolve Search Query (voice command) or Browsed MediaId to Station ID (+ optional Playlist/List ID)
                    val resolved = if (!searchQuery.isNullOrBlank()) {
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
                    if (stationId.isNullOrEmpty()) {
                        Log.w(TAG, "Could not resolve media item mediaId='${item.mediaId}' query='$searchQuery'")
                        return@mapNotNull null
                    }

                    // 2. Load the station (falls back to global station DB) so both the
                    //    returned MediaItem and the PlayerService can resolve it.
                    val station = amaradioBrowser.getOrLoadStationById(stationId)
                    val streamUrl = station?.let {
                        (if (!it.playableUrl.isNullOrEmpty()) it.playableUrl else it.StreamUrl) ?: ""
                    }.orEmpty()
                    if (station == null || streamUrl.isEmpty()) {
                        Log.w(TAG, "No playable stream for stationId=$stationId")
                        return@mapNotNull null
                    }

                    // 3. Notify Service to start playback with proper warnings/history/list queue
                    val intent = Intent(BROADCAST_PLAY_STATION_BY_ID)
                    intent.putExtra(EXTRA_STATION_ID, stationId)
                    resolved.playlistId?.takeIf { it.isNotEmpty() }?.let { intent.putExtra(EXTRA_PLAYLIST_ID, it) }
                    resolved.listId?.takeIf { it.isNotEmpty() }?.let { intent.putExtra(EXTRA_LIST_ID, it) }
                    AppEventManager.sendEvent(intent)

                    // 4. Build valid MediaItem for immediate player preparation
                    com.ounben.amaradio.players.exoplayer.Media3Utils.buildLiveMediaItem(
                        streamUrl.toUri(),
                        com.ounben.amaradio.players.exoplayer.Media3Utils.buildMetadata(station),
                        station.StationUuid
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to resolve media item ${item.mediaId} in onSetMediaItems", t)
                    null
                }
            }

            if (resolvedItems.isNotEmpty()) {
                val safeStartIndex = if (resolvedItems.size == mediaItems.size) startIndex else 0
                return@future MediaSession.MediaItemsWithStartPosition(resolvedItems, safeStartIndex, startPositionMs)
            }

            // Nothing resolvable. For an unspecific voice request ("Play AMARadio") resume
            // the last station; otherwise fail cleanly instead of handing the player items
            // without a URI (which surfaces as an "internal error" in Android Auto).
            val allEmptyQueries = hadSearchRequest && mediaItems.all { it.requestMetadata.searchQuery.isNullOrBlank() }
            if (allEmptyQueries) {
                val app = context.applicationContext as? com.ounben.amaradio.AMARadioApp
                val station = service?.itsCurrentStation
                    ?: app?.let { PlaybackSource.awaitAndGetLastPlayedStation(it) }
                    ?: app?.historyManager?.first
                    ?: app?.favouriteManager?.first
                    ?: app?.customStationManager?.first
                buildResumptionResult(service, station)?.let { return@future it }
            }
            throw UnsupportedOperationException("No playable station found for request")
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
        const val PREF_KEY_SHOW_SHUFFLE_BUTTON = "settings_show_shuffle_button"
        const val COMMAND_ADD_FAVORITE = "com.ounben.amaradio.COMMAND_ADD_FAVORITE"
        val ADD_FAVORITE_SESSION_COMMAND = SessionCommand(COMMAND_ADD_FAVORITE, Bundle.EMPTY)
        const val COMMAND_SHUFFLE_PLAY = "com.ounben.amaradio.COMMAND_SHUFFLE_PLAY"
        val SHUFFLE_SESSION_COMMAND = SessionCommand(COMMAND_SHUFFLE_PLAY, Bundle.EMPTY)
        const val BROADCAST_PLAY_STATION_BY_ID = "PLAY_STATION_BY_ID"
        const val EXTRA_STATION_ID = "STATION_ID"
        const val EXTRA_PLAYLIST_ID = "PLAYLIST_ID"
        const val EXTRA_LIST_ID = "LIST_ID"
        const val ACTION_PLAY_STATION_BY_UUID = "PLAY_STATION_BY_UUID"
        const val EXTRA_STATION_UUID = "STATION_UUID"

        fun isShuffleButtonEnabled(context: Context): Boolean = try {
            androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean(PREF_KEY_SHOW_SHUFFLE_BUTTON, true)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read $PREF_KEY_SHOW_SHUFFLE_BUTTON preference", t)
            true
        }

        /**
         * Builds the ordered list of Media3 custom buttons for Android Auto / SystemUI:
         * 1. Favorite star (filled when already a favorite, outlined when not; always first so
         *    toggling Shuffle off never shifts its position).
         * 2. Shuffle button (optional, follows [PREF_KEY_SHOW_SHUFFLE_BUTTON]).
         */
        fun buildMediaButtonPreferences(
            context: Context,
            isCurrentStationFavorite: Boolean = false
        ): List<CommandButton> {
            val buttons = ArrayList<CommandButton>(2)

            val favoriteIcon = if (isCurrentStationFavorite) {
                CommandButton.ICON_STAR_FILLED
            } else {
                CommandButton.ICON_STAR_UNFILLED
            }
            val favoriteLabel = try {
                if (isCurrentStationFavorite) {
                    context.getString(R.string.action_favorite)
                } else {
                    context.getString(R.string.action_starred_add)
                }
            } catch (_: Throwable) {
                if (isCurrentStationFavorite) "Favorite" else "Add to favorites"
            }
            buttons.add(
                CommandButton.Builder(favoriteIcon)
                    .setDisplayName(favoriteLabel)
                    .setSessionCommand(ADD_FAVORITE_SESSION_COMMAND)
                    .setEnabled(true)
                    .build()
            )

            if (isShuffleButtonEnabled(context)) {
                val shuffleLabel = try {
                    context.getString(R.string.action_shuffle_play)
                } catch (_: Throwable) {
                    "Shuffle"
                }
                buttons.add(
                    CommandButton.Builder(CommandButton.ICON_SHUFFLE_ON)
                        .setDisplayName(shuffleLabel)
                        .setSessionCommand(SHUFFLE_SESSION_COMMAND)
                        .setEnabled(true)
                        .build()
                )
            }

            return buttons
        }
    }
}
