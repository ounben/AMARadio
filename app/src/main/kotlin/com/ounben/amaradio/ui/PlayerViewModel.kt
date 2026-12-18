package com.ounben.amaradio.ui

import android.app.Application
import android.content.Context
import android.media.AudioManager
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.AppEventManager
import com.ounben.amaradio.R
import com.ounben.amaradio.Utils
import com.ounben.amaradio.players.PlayState
import com.ounben.amaradio.service.PauseReason
import com.ounben.amaradio.service.PlaybackSource
import com.ounben.amaradio.service.PlayerService
import com.ounben.amaradio.service.PlayerServiceUtil
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.station.live.StreamLiveInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        private const val TAG = "PlayerViewModel"
    }

    data class PlayerUiState(
        val currentStation: DataRadioStation? = null,
        val playState: PlayState = PlayState.Idle,
        val liveInfo: StreamLiveInfo = StreamLiveInfo(null),
        val isFavorite: Boolean = false,
        val sleepTimerRemainingMinutes: Int = 0,
        val errorMessageResId: Int? = null,
        val warningMessageResId: Int? = null
    )

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val _bandwidth = MutableStateFlow("")
    val bandwidth: StateFlow<String> = _bandwidth.asStateFlow()

    private val _warningMessage = MutableStateFlow<Int?>(null)
    val warningMessage: StateFlow<Int?> = _warningMessage.asStateFlow()

    private var bandwidthJob: Job? = null
    private var lastBytes: Long = 0

    init {
        updateState()
        viewModelScope.launch {
            try {
                AppEventManager.events.collect { intent ->
                    try {
                        when (intent.action) {
                            PlayerService.PLAYER_SERVICE_STATE_CHANGE,
                            PlayerService.PLAYER_SERVICE_META_UPDATE,
                            PlayerService.PLAYER_SERVICE_BOUND -> updateState()
                            PlayerService.PLAYER_SERVICE_TIMER_UPDATE -> updateSleepTimerState()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.w(TAG, "Failed handling player event action=${intent.action}", t)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "AppEventManager.events collection failed", t)
            }
        }

        val app = application as AMARadioApp
        viewModelScope.launch {
            try {
                app.favouriteManager.stationsFlow.collect {
                    try {
                        updateFavoriteState()
                        if (_uiState.value.currentStation == null) updateState()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.w(TAG, "Failed reacting to favorites update", t)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Favorites flow collection failed", t)
            }
        }

        viewModelScope.launch {
            try {
                app.historyManager.stationsFlow.collect {
                    try {
                        if (_uiState.value.currentStation == null) updateState()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.w(TAG, "Failed reacting to history update", t)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "History flow collection failed", t)
            }
        }
        viewModelScope.launch {
            try {
                if (PlaybackSource.needsDeferredRestore(app)) {
                    PlaybackSource.awaitAndGetLastPlayedStation(app)
                    if (_uiState.value.currentStation == null) updateState()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "Deferred PlaybackSource restore in PlayerViewModel failed", t)
            }
        }
    }

    private fun updateState() {
        try {
            var state = PlayerServiceUtil.getPlayerState()
            var station = PlayerServiceUtil.getCurrentStation()

            // Initial fallback chain: PlaybackSource (when enabled & loaded) -> History -> Favorites -> Custom
            if (station == null) {
                val app = getApplication<AMARadioApp>()
                if (!PlaybackSource.needsDeferredRestore(app)) {
                    station = PlaybackSource.getLastPlayedStation(app)
                        ?: app.historyManager.first
                        ?: app.favouriteManager.first
                        ?: app.customStationManager.first
                }
                state = PlayState.Idle
            }

            val serviceErrorResId = if (state == PlayState.Error) {
                PlayerServiceUtil.getLastErrorMessageId().takeIf { it > 0 }
            } else {
                null
            }
            val serviceWarningResId = if (state == PlayState.PrePlaying) {
                PlayerServiceUtil.getLastWarningMessageId().takeIf { it > 0 }
            } else {
                null
            }

            _uiState.update {
                it.copy(
                    currentStation = station,
                    playState = state,
                    liveInfo = PlayerServiceUtil.getMetadataLive(),
                    isFavorite = station?.let { s -> (getApplication<AMARadioApp>()).favouriteManager.has(s.StationUuid) } ?: false,
                    sleepTimerRemainingMinutes = getSleepTimerRemainingMinutes(),
                    errorMessageResId = serviceErrorResId,
                    warningMessageResId = serviceWarningResId
                )
            }

            if (state == PlayState.Playing || state == PlayState.PrePlaying) {
                startBandwidthTracking()
            } else {
                stopBandwidthTracking()
            }
        } catch (t: Throwable) {
            Log.e(TAG, "updateState() failed", t)
        }
    }

    private fun startBandwidthTracking() {
        if (bandwidthJob?.isActive == true) return
        lastBytes = PlayerServiceUtil.getTransferredBytes()
        bandwidthJob = viewModelScope.launch {
            try {
                while (true) {
                    delay(1000)
                    val currentBytes = PlayerServiceUtil.getTransferredBytes()
                    val diff = currentBytes - lastBytes
                    lastBytes = currentBytes

                    val speedKBs = if (diff > 0) diff / 1024.0 else 0.0
                    val speedString = if (speedKBs > 0) "%.1f kB/s".format(speedKBs) else "0.0 kB/s"

                    _bandwidth.value = speedString
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "Bandwidth tracking failed", t)
                _bandwidth.value = ""
            }
        }
    }

    private fun stopBandwidthTracking() {
        bandwidthJob?.cancel()
        bandwidthJob = null
        _bandwidth.value = ""
    }

    private fun updateFavoriteState() {
        try {
            val station = _uiState.value.currentStation
            val fav = station?.let { s -> (getApplication<AMARadioApp>()).favouriteManager.has(s.StationUuid) } ?: false
            _uiState.update { it.copy(isFavorite = fav) }
        } catch (t: Throwable) {
            Log.w(TAG, "updateFavoriteState() failed", t)
        }
    }

    private fun getSleepTimerRemainingMinutes(): Int {
        return try {
            val seconds = PlayerServiceUtil.getTimerSeconds()
            if (seconds > 0) ((seconds + 59) / 60).toInt() else 0
        } catch (t: Throwable) {
            Log.w(TAG, "getSleepTimerRemainingMinutes() failed", t)
            0
        }
    }

    private fun updateSleepTimerState() {
        val minutes = getSleepTimerRemainingMinutes()
        _uiState.update { it.copy(sleepTimerRemainingMinutes = minutes) }
    }

    fun togglePlayPause() {
        try {
            if (PlayerServiceUtil.isPlaying()) {
                pausePlayback()
            } else {
                playIfNotPlaying()
            }
        } catch (t: Throwable) {
            Log.e(TAG, "togglePlayPause() failed", t)
        }
    }

    /**
     * Starts or resumes playback only if the player is currently not playing.
     * Prevents dedicated TV remote PLAY keys from disconnecting an active stream.
     */
    fun playIfNotPlaying() {
        try {
            if (PlayerServiceUtil.isPlaying()) return
            val app = getApplication<AMARadioApp>()
            val current = _uiState.value.currentStation
            if (current != null) {
                play(current)
            } else if (PlaybackSource.needsDeferredRestore(app)) {
                viewModelScope.launch {
                    try {
                        val station = PlaybackSource.awaitAndGetLastPlayedStation(app)
                            ?: app.historyManager.first
                            ?: app.favouriteManager.first
                            ?: app.customStationManager.first
                        if (station != null && !PlayerServiceUtil.isPlaying()) {
                            play(station)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e(TAG, "Deferred playIfNotPlaying() failed", t)
                    }
                }
            } else {
                val station = PlaybackSource.getLastPlayedStation(app)
                    ?: app.historyManager.first
                    ?: app.favouriteManager.first
                    ?: app.customStationManager.first
                if (station != null) {
                    play(station)
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "playIfNotPlaying() failed", t)
        }
    }

    /**
     * Pauses playback only if the player is currently active.
     * Prevents dedicated TV remote PAUSE/STOP keys from starting playback unintentionally.
     */
    fun pausePlayback() {
        try {
            if (PlayerServiceUtil.isPlaying()) {
                PlayerServiceUtil.pause(PauseReason.USER)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "pausePlayback() failed", t)
        }
    }

    fun play(station: DataRadioStation) {
        try {
            val app = getApplication<AMARadioApp>()

            // 1. Check Internet Connection
            if (!Utils.hasAnyConnection(app)) {
                _warningMessage.value = R.string.error_no_connection
                _uiState.update {
                    it.copy(
                        currentStation = station,
                        playState = PlayState.Error,
                        isFavorite = app.favouriteManager.has(station.StationUuid),
                        errorMessageResId = R.string.error_no_connection,
                        warningMessageResId = null
                    )
                }
                return
            }

            // 2. Clear any stale offline/error message and start playback immediately (zero UI latency)
            _uiState.update {
                it.copy(
                    errorMessageResId = null,
                    warningMessageResId = null
                )
            }
            PlayerServiceUtil.play(station)

            // 3. Check Volume asynchronously off the main thread to prevent Binder IPC ANR on OPlus/OPPO devices
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    val attributedContext = Utils.getAttributedContext(app)
                    val audioManager = attributedContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    val volume = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: return@launch
                    if (volume == 0) {
                        _warningMessage.value = R.string.warning_volume_zero
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e(TAG, "Error checking volume", t)
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "play(${station.StationUuid}) failed", t)
        }
    }

    fun clearWarning() {
        _warningMessage.value = null
    }

    fun skipToNext() = PlayerServiceUtil.skipToNext()
    fun skipToPrevious() = PlayerServiceUtil.skipToPrevious()

    fun toggleFavorite() {
        try {
            val station = _uiState.value.currentStation ?: return
            val app = getApplication<AMARadioApp>()
            if (app.favouriteManager.has(station.StationUuid)) {
                app.favouriteManager.remove(station.StationUuid)
            } else {
                app.favouriteManager.add(station)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "toggleFavorite() failed", t)
        }
    }
}

