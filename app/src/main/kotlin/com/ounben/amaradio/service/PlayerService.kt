package com.ounben.amaradio.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothHeadset
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.ToneGenerator
import android.media.audiofx.AudioEffect
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.CountDownTimer
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcelable
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.IntentCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.preference.PreferenceManager
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.ActivityMain
import com.ounben.amaradio.ui.showAppToast
import com.ounben.amaradio.AppEventManager
import com.ounben.amaradio.IPlayerService
import com.ounben.amaradio.InMemoryStationQueue
import com.ounben.amaradio.R
import com.ounben.amaradio.Utils
import com.ounben.amaradio.coverart.CoverArtLookupService
import com.ounben.amaradio.coverart.CoverArtProvider
import com.ounben.amaradio.database.toDataStation
import com.ounben.amaradio.database.user.AMARadioUserDatabase
import com.ounben.amaradio.favorites.FavoriteListHelper
import com.ounben.amaradio.history.TrackHistoryEntry
import com.ounben.amaradio.history.TrackHistoryRepository
import com.ounben.amaradio.players.PlayState
import com.ounben.amaradio.players.RadioPlayer
import com.ounben.amaradio.players.selector.PlayerType
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.station.live.ShoutcastInfo
import com.ounben.amaradio.station.live.StreamLiveInfo
import com.ounben.amaradio.utils.CoilBitmapLoader
import com.ounben.amaradio.utils.StationPlaceholderUtils
import com.ounben.amaradio.widget.WidgetUpdateHelper
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import java.util.Calendar
import java.util.Date
import android.os.Bundle
import android.support.v4.media.MediaMetadataCompat
import androidx.media3.common.C
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.ounben.amaradio.database.AMARadioDatabase
import com.ounben.amaradio.players.exoplayer.Media3Utils
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

@Suppress("DEPRECATION")
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlayerService : MediaLibraryService(), RadioPlayer.PlayerListener {
    private val tag = "PlayerService"
    private val skipDebounceLock = Any()
    private var lastSkipNextAt = 0L
    private var lastSkipPreviousAt = 0L
    private var sharedPref: SharedPreferences? = null
    private var trackHistoryRepository: TrackHistoryRepository? = null
    private var itsContext: Context? = null
    private var handler: Handler? = null
    internal var itsCurrentStation: DataRadioStation? = null
    @Volatile
    private var currentStationBitmap: Bitmap? = null
    @Volatile
    private var currentStationArtworkBytes: ByteArray? = null
    @Volatile
    private var currentCoverArtBitmap: Bitmap? = null
    @Volatile
    private var currentCoverArtBytes: ByteArray? = null
    @Volatile
    private var currentCoverArtUrl: String? = null
    @Volatile
    private var openedAudioEffectSessionId: Int = 0
    private var coverArtJob: Job? = null
    private val staticStreamArtTracker = com.ounben.amaradio.coverart.StaticStreamArtTracker()
    private var backgroundShakeDetector: com.ounben.amaradio.shake.ShakeDetector? = null
    @Volatile
    private var currentPlayStateForShake: PlayState = PlayState.Idle
    private val shakeForegroundListener: (Boolean) -> Unit = {
        try {
            handler?.post { updateBackgroundShakeDetector() }
        } catch (t: Throwable) {
            Log.w(tag, "shakeForegroundListener failed", t)
        }
    }
    private val shakePrefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        try {
            if (key in com.ounben.amaradio.shake.ShakeSettings.ALL_PREF_KEYS) {
                handler?.post { updateBackgroundShakeDetector() }
            }
        } catch (t: Throwable) {
            Log.w(tag, "shakePrefListener failed for key=$key", t)
        }
    }
    private val mediaButtonPrefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        try {
            if (key == MediaSessionCallback.PREF_KEY_SHOW_SHUFFLE_BUTTON || key == "settings_language") {
                handler?.post { syncMediaSessionButtonPreferences() }
            }
        } catch (t: Throwable) {
            Log.w(tag, "mediaButtonPrefListener failed for key=$key", t)
        }
    }
    private var radioPlayer: RadioPlayer? = null
    private var currentForwardingPlayer: Player? = null
    private var audioManager: AudioManager? = null
    private var mediaSession: MediaLibrarySession? = null
    private var powerManager: PowerManager? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            try {
                if ((AudioManager.ACTION_AUDIO_BECOMING_NOISY == intent.action) && (radioPlayer?.isPlaying() == true)) {
                    val prefs = PreferenceManager.getDefaultSharedPreferences(context)
                    if (prefs.getBoolean("pause_when_noisy", true)) {
                        pause(PauseReason.BECAME_NOISY)
                    }
                }
            } catch (t: Throwable) {
                Log.w(tag, "becomingNoisyReceiver failed", t)
            }
        }
    }
    private val headsetConnectionReceiver = HeadsetConnectionReceiver()
    private var headsetReceiverRegistered = false
    private var noisyReceiverRegistered = false
    private val connectivityChecker = ConnectivityChecker()
    private var pauseReason = PauseReason.NONE
    @Volatile
    private var lastErrorFromPlayer = -1
    @Volatile
    private var lastWarningFromPlayer = -1
    private var lastMeteredConnectionWarningTime: Long = 0
    private var toneGenerator: ToneGenerator? = null
    private var toneGeneratorStopRunnable: Runnable? = null
    private var timer: CountDownTimer? = null
    private var seconds: Long = 0
    @Volatile
    private var audioFocusRequest: AudioFocusRequest? = null
    private val playbackGeneration = java.util.concurrent.atomic.AtomicLong(0L)
    private val audioFocusDispatcher = Dispatchers.IO.limitedParallelism(1)
    private var playJob: Job? = null
    @Volatile
    private var alarmWatchdogGeneration: Long = -1L
    @Volatile
    private var alarmWatchdogStationName: String = ""
    private var alarmWatchdogJob: Job? = null
    private var liveInfo = StreamLiveInfo(null)
    private var streamInfo: ShoutcastInfo? = null
    private var isHls = false
    private var lastPlayStartTime: Long = 0
    private var notificationIsActive = false
    private var isTransitioning = false
    private var lastNotificationUpdateTime: Long = 0
    private var lastNotifiedState: PlayState? = null
    private var lastNotifiedStationUuid: String? = null
    private var lastNotifiedSubtitle: String? = null
    private var lastNotifiedCoverArtUrl: String? = null
    private val NOTIFICATION_THROTTLE_MS = 1200L 
    private val pendingIntentFlag = PendingIntent.FLAG_IMMUTABLE
    internal lateinit var amaradioBrowser: AMARadioBrowser
    private val serviceScopeExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e(tag, "Unhandled coroutine exception in PlayerService", throwable)
    }
    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob() + serviceScopeExceptionHandler)

    fun launchInServiceScope(block: suspend CoroutineScope.() -> Unit) {
        serviceScope.launch(block = block)
    }

    private fun sendBroadCast(action: String) {
        val local = Intent()
        local.action = action
        AppEventManager.sendEvent(local)
    }

    private val itsBinder: IPlayerService.Stub = object : IPlayerService.Stub() {
        override fun SetStation(station: DataRadioStation) {
            // One-Click Fix: Sofortige Wiedergabe inklusive Warnung bei mobilen Daten
            this@PlayerService.playAndWarnIfMetered(station)
        }
        override fun SkipToNext() { this@PlayerService.next() }
        override fun SkipToPrevious() { this@PlayerService.previous() }
        override fun Play() { this@PlayerService.playCurrentStation() }
        override fun Pause(reason: PauseReason) { this@PlayerService.pause(reason) }
        override fun Resume() { this@PlayerService.resume() }
        override fun Stop() { this@PlayerService.stop() }
        override fun addTimer(secondsAdd: Int) { this@PlayerService.addTimer(secondsAdd) }
        override fun clearTimer() { this@PlayerService.clearTimer() }
        override fun getTimerSeconds(): Long = this@PlayerService.getTimerSeconds()
        override fun getCurrentStationID(): String? = this@PlayerService.itsCurrentStation?.StationUuid
        override fun getCurrentStation(): DataRadioStation? = this@PlayerService.itsCurrentStation
        override fun getMetadataLive(): StreamLiveInfo = this@PlayerService.liveInfo.copy()
        override fun getShoutcastInfo(): ShoutcastInfo? = this@PlayerService.streamInfo
        override fun getIsHls(): Boolean = this@PlayerService.isHls
        override fun isPlaying(): Boolean = this@PlayerService.radioPlayer?.isPlaying() ?: false
        override fun getPlayerState(): PlayState = this@PlayerService.radioPlayer?.playState ?: PlayState.Idle
        override fun getTransferredBytes(): Long = this@PlayerService.radioPlayer?.currentPlaybackTransferredBytes ?: 0
        override fun getBufferedSeconds(): Long = this@PlayerService.radioPlayer?.bufferedSeconds ?: 0
        override fun getLastPlayStartTime(): Long = this@PlayerService.lastPlayStartTime
        override fun getPauseReason(): PauseReason = this@PlayerService.pauseReason
        override fun warnAboutMeteredConnection(playerType: PlayerType) { this@PlayerService.warnAboutMeteredConnection(playerType) }
        override fun isNotificationActive(): Boolean = this@PlayerService.notificationIsActive
        override fun getAudioSessionId(): Int = this@PlayerService.radioPlayer?.audioSessionId ?: 0
        override fun getLastErrorMessageId(): Int = this@PlayerService.lastErrorFromPlayer
        override fun getLastWarningMessageId(): Int = this@PlayerService.lastWarningFromPlayer
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = ensureMediaSession()

    /**
     * Override onUpdateNotification to prevent Media3 from showing its own default notification.
     * This allows us to maintain our custom notification logic while still being a MediaLibraryService.
     */
    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        try {
            val logicalState = if (pauseReason == PauseReason.USER) PlayState.Paused else (radioPlayer?.playState ?: PlayState.Idle)
            updateNotification(logicalState)
        } catch (t: Throwable) {
            Log.w(tag, "onUpdateNotification failed", t)
        }
    }

    private val afChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        try {
            if (radioPlayer?.isLocal == false) return@OnAudioFocusChangeListener
            if (Utils.isDebug) {
                Log.d(tag, "afChangeListener: focusChange=$focusChange")
            }
            when (focusChange) {
                AudioManager.AUDIOFOCUS_GAIN -> {
                    if (Utils.isDebug) {
                        Log.d(tag, "audio focus gain")
                    }
                    if (isAutoResumeAudioFocusEnabled() && pauseReason == PauseReason.FOCUS_LOSS_TRANSIENT) {
                        resume()
                    }
                    radioPlayer?.setVolume(FULL_VOLUME)
                }
                AudioManager.AUDIOFOCUS_LOSS -> {
                    if (Utils.isDebug) {
                        Log.d(tag, "audio focus loss")
                    }
                    pause(PauseReason.FOCUS_LOSS)
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    if (Utils.isDebug) {
                        Log.d(tag, "audio focus loss transient")
                    }
                    pause(PauseReason.FOCUS_LOSS_TRANSIENT)
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                    if (Utils.isDebug) {
                        Log.d(tag, "audio focus loss transient can duck")
                    }
                    radioPlayer?.setVolume(DUCK_VOLUME)
                }
            }
        } catch (t: Throwable) {
            Log.w(tag, "afChangeListener failed for focusChange=$focusChange", t)
        }
    }

    private val connectivityCallback = ConnectivityChecker.ConnectivityCallback { _, connectionType ->
        try {
            val warnMetered = sharedPref?.getBoolean(METERED_CONNECTION_WARNING_KEY, false) == true
            if (connectionType == ConnectivityChecker.ConnectionType.METERED && warnMetered) {
                warnAboutMeteredConnection(PlayerType.AMARadio)
            }
        } catch (t: Throwable) {
            Log.w(tag, "connectivityCallback failed", t)
        }
    }

    private fun getTimerSeconds(): Long = seconds

    private fun clearTimer() {
        try {
            timer?.cancel()
        } catch (t: Throwable) {
            Log.w(tag, "Failed to cancel sleep timer", t)
        }
        timer = null
        seconds = 0
        sendBroadCast(PLAYER_SERVICE_TIMER_UPDATE)
    }

    private fun addTimer(secondsAdd: Int) {
        try {
            timer?.cancel()
            seconds += secondsAdd.toLong()
            if (seconds <= 0) {
                clearTimer()
                return
            }
            sendBroadCast(PLAYER_SERVICE_TIMER_UPDATE)
            timer = object : CountDownTimer(seconds * 1000, 1000) {
                override fun onTick(millisUntilFinished: Long) {
                    seconds = millisUntilFinished / 1000
                    if (Utils.isDebug) Log.d(tag, seconds.toString())
                    sendBroadCast(PLAYER_SERVICE_TIMER_UPDATE)
                }
                override fun onFinish() {
                    seconds = 0
                    timer = null
                    sendBroadCast(PLAYER_SERVICE_TIMER_UPDATE)
                    stop()
                }
            }.start()
        } catch (t: Throwable) {
            Log.e(tag, "Failed to start sleep timer", t)
        }
    }

    private fun isMediaServiceBindAction(action: String?): Boolean =
        action == SERVICE_INTERFACE ||
            action == androidx.media3.session.MediaSessionService.SERVICE_INTERFACE ||
            action == "android.media.browse.MediaBrowserService"

    private fun isCurrentStationFavorite(): Boolean {
        val uuid = itsCurrentStation?.StationUuid
        if (uuid.isNullOrEmpty()) return false
        return try {
            (application as? AMARadioApp)?.favouriteManager?.has(uuid) == true
        } catch (t: Throwable) {
            Log.w(tag, "isCurrentStationFavorite check failed for uuid=$uuid", t)
            false
        }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun syncMediaSessionButtonPreferences() {
        try {
            mediaSession?.setMediaButtonPreferences(
                MediaSessionCallback.buildMediaButtonPreferences(
                    context = this,
                    isCurrentStationFavorite = isCurrentStationFavorite()
                )
            )
        } catch (t: Throwable) {
            Log.w(tag, "syncMediaSessionButtonPreferences failed", t)
        }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun ensureMediaSession(): MediaLibrarySession? {
        mediaSession?.let { return it }
        val initialPlayer = currentForwardingPlayer ?: radioPlayer?.player
        if (initialPlayer == null) {
            Log.e(tag, "Skipping MediaLibrarySession creation: initial player is null")
            return null
        }
        if (!::amaradioBrowser.isInitialized) {
            amaradioBrowser = AMARadioBrowser(applicationContext as AMARadioApp)
        }
        val startActivityIntent = Intent(this, ActivityMain::class.java)
        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this,
            0,
            startActivityIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or pendingIntentFlag
        )
        val sessionId = "AMARadioSession_${System.currentTimeMillis()}"
        return try {
            MediaLibrarySession.Builder(this, initialPlayer, MediaSessionCallback(this, amaradioBrowser))
                .setId(sessionId)
                .setSessionActivity(sessionActivityPendingIntent)
                .setBitmapLoader(CoilBitmapLoader(this))
                .setMediaButtonPreferences(
                    MediaSessionCallback.buildMediaButtonPreferences(
                        context = this,
                        isCurrentStationFavorite = isCurrentStationFavorite()
                    )
                )
                .setSessionExtras(Bundle().apply { putString("android.media.metadata.ATTRIBUTION_TAG", "player_service") })
                .build()
                .also { mediaSession = it }
        } catch (t: Throwable) {
            Log.e(tag, "Failed to build MediaLibrarySession", t)
            null
        }
    }

    override fun onBind(intent: Intent?): IBinder? {
        if (Utils.isDebug) {
            Log.d(tag, "onBind: intent action=${intent?.action}")
        }
        ensureMediaSession()
        val superBinder = super.onBind(intent)
        if (superBinder != null) {
            return superBinder
        }
        if (isMediaServiceBindAction(intent?.action)) {
            Log.w(tag, "onBind: Media3 returned null binder for media action=${intent?.action}; refusing AIDL fallback")
            return null
        }
        return itsBinder
    }

    override fun onCreate() {
        super.onCreate()
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        } catch (t: Throwable) {
            Log.w(tag, "Failed to set audio thread priority", t)
        }

        try {
            sharedPref = PreferenceManager.getDefaultSharedPreferences(this)
            sharedPref?.registerOnSharedPreferenceChangeListener(coverArtPrefListener)
            sharedPref?.registerOnSharedPreferenceChangeListener(shakePrefListener)
            sharedPref?.registerOnSharedPreferenceChangeListener(mediaButtonPrefListener)
        } catch (t: Throwable) {
            Log.e(tag, "Failed to initialize SharedPreferences in PlayerService", t)
        }
        handler = Handler(mainLooper)
        com.ounben.amaradio.shake.ShakeCoordinator.addForegroundListener(shakeForegroundListener)
        if (com.ounben.amaradio.recorder.schedule.isRecordingFeatureEnabled(applicationContext)) {
            serviceScope.launch {
                var lastRecordingState: Boolean? = null
                try {
                    com.ounben.amaradio.recorder.RecordManager.getInstance(applicationContext)
                        .recordingState
                        .collect { recState ->
                            if (lastRecordingState != recState.isRecording) {
                                lastRecordingState = recState.isRecording
                                handler?.post { updateBackgroundShakeDetector() }
                            }
                        }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.w(tag, "Recording state observer for background shake failed", t)
                }
            }
        }

        itsContext = this

        powerManager = getSystemService(POWER_SERVICE) as? PowerManager
        audioManager = getSystemService(AUDIO_SERVICE) as? AudioManager

        // 1. Initialize RadioPlayer & Pre-initialize station from History for Cold Starts (Android Auto MediaResume)
        radioPlayer = RadioPlayer(this).apply { setPlayerListener(this@PlayerService) }
        val resumeApp = applicationContext as? AMARadioApp
        val deferredRestore = resumeApp != null && PlaybackSource.needsDeferredRestore(resumeApp)
        // In source mode (setting) restored with the list it was last played from once loaded
        itsCurrentStation = if (deferredRestore) {
            null
        } else {
            resumeApp?.let { PlaybackSource.getLastPlayedStation(it) }
                ?: resumeApp?.historyManager?.first ?: resumeApp?.favouriteManager?.first ?: resumeApp?.customStationManager?.first
        }

        amaradioBrowser = AMARadioBrowser(applicationContext as AMARadioApp)

        // 2 & 3. Create MediaSession with a unique ID to avoid IllegalStateException on rapid restarts
        ensureMediaSession()

        // 4. Load initial station to ensure non-empty state (wait for migration & user DB load before SQL fallback)
        val app = application as AMARadioApp
        // Source mode with lists still loading: restore below once they are loaded
        val initialStation = if (deferredRestore) null else PlaybackSource.getLastPlayedStation(app)
            ?: app.historyManager.first
            ?: app.favouriteManager.first
            ?: app.customStationManager.first
        if (initialStation != null) {
            setStation(initialStation)
        } else {
            serviceScope.launch {
                try {
                    app.userDbMigrationJob?.join()
                    app.historyManager.awaitLoaded()
                    app.favouriteManager.awaitLoaded()
                    app.customStationManager.awaitLoaded()
                    app.favoriteListManager.awaitLoaded()

                    val restoredStation = PlaybackSource.awaitAndGetLastPlayedStation(app)
                        ?: app.historyManager.first
                        ?: app.favouriteManager.first
                        ?: app.customStationManager.first

                    val stationToSet = restoredStation ?: withContext(Dispatchers.IO) {
                        val countryCode = com.ounben.amaradio.Utils.getCountryCode(this@PlayerService)
                        val db = com.ounben.amaradio.database.AMARadioDatabase.getDatabase(this@PlayerService)
                        db.stationDao().getStationsByCountryCode(countryCode.uppercase()).firstOrNull()?.toDataStation()
                    }

                    stationToSet?.let { station ->
                        withContext(Dispatchers.Main) {
                            if (itsCurrentStation == null) {
                                setStation(station)
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e(tag, "Failed to restore initial station in PlayerService.onCreate", t)
                }
            }
        }

        trackHistoryRepository = app.trackHistoryRepository
        val headsetConnectionFilter = IntentFilter().apply {
            addAction(Intent.ACTION_HEADSET_PLUG)
            addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
        }
        try {
            registerReceiver(headsetConnectionReceiver, headsetConnectionFilter)
            headsetReceiverRegistered = true
        } catch (t: Throwable) {
            Log.e(tag, "Failed to register headsetConnectionReceiver", t)
        }
        try {
            registerReceiver(becomingNoisyReceiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
            noisyReceiverRegistered = true
        } catch (t: Throwable) {
            Log.e(tag, "Failed to register becomingNoisyReceiver", t)
        }

        serviceScope.launch {
            AppEventManager.events.collect { intent ->
                try {
                    if (intent.action == MediaSessionCallback.BROADCAST_PLAY_STATION_BY_ID) {
                        val stationId = intent.getStringExtra(MediaSessionCallback.EXTRA_STATION_ID)
                        val playlistId = intent.getStringExtra(MediaSessionCallback.EXTRA_PLAYLIST_ID)
                        val listId = intent.getStringExtra(MediaSessionCallback.EXTRA_LIST_ID)
                        if (!stationId.isNullOrEmpty()) {
                            val baseStation = amaradioBrowser.getStationById(stationId)
                                ?: app.favouriteManager.getById(stationId)
                                ?: app.historyManager.getById(stationId)
                            baseStation?.let { station ->
                                val stationToPlay = when {
                                    !playlistId.isNullOrEmpty() -> buildPlaylistStationWithQueue(stationId, playlistId, station)
                                    !listId.isNullOrEmpty() -> buildListStationWithQueue(stationId, listId, station)
                                    else -> station
                                }
                                playWithoutWarnings(stationToPlay)
                            }
                        }
                    } else if (intent.action == ACTION_TOGGLE_PLAY_PAUSE) {
                        if (radioPlayer?.isPlaying() == true) pause(PauseReason.USER) else resume()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e(tag, "Error processing AppEventManager event action=${intent.action}", t)
                }
            }
        }

        try {
            val notificationManager = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager
            val channel = NotificationChannel(NOTIFICATION_CHANNEL_ID, "AMARadio Player", NotificationManager.IMPORTANCE_LOW)
            channel.description = "AMARadio Playback Controls"
            channel.enableLights(false)
            channel.enableVibration(false)
            notificationManager?.createNotificationChannel(channel)
        } catch (t: Throwable) {
            Log.e(tag, "Failed to create player notification channel", t)
        }

        // Keep Android Auto / MediaSession favorite star icon in sync whenever favorites change
        serviceScope.launch {
            try {
                app.favouriteManager.stationsFlow.collect {
                    handler?.post { syncMediaSessionButtonPreferences() }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(tag, "Favorites flow observer for MediaSession button state failed", t)
            }
        }

        // 5. Observe History, Favorites & Favorite Playlists for Media3 Library updates (Android Auto Sync)
        serviceScope.launch {
            var knownPlaylistIds = emptySet<String>()

            combine(
                app.historyManager.stationsFlow,
                app.favouriteManager.stationsFlow,
                app.favoriteListManager.listsFlow,
                app.favoriteListManager.allItemsFlow,
                Utils.observeLoadIcons(this@PlayerService)
            ) { h, f, lists, items, loadIcons ->
                Triple(h to f, lists to items, loadIcons)
            }
            .distinctUntilChanged()
            .collect { (_, playlistPair, _) ->
                try {
                    val lists = playlistPair.first
                    // Debounce to settle DB transactions
                    delay(500)
                    Log.d("PLAYER_SERVICE", "History, Favorites, or Playlists changed, notifying Android Auto.")

                    val currentPlaylistIds = lists.mapTo(HashSet()) { it.id }
                    val affectedPlaylistIds = knownPlaylistIds + currentPlaylistIds
                    knownPlaylistIds = currentPlaylistIds

                    mediaSession?.let { session ->
                        session.notifyChildrenChanged(AMARadioBrowser.MEDIA_ID_MUSICS_HISTORY, Int.MAX_VALUE, null)
                        session.notifyChildrenChanged(AMARadioBrowser.MEDIA_ID_MUSICS_FAVORITE, Int.MAX_VALUE, null)
                        affectedPlaylistIds.forEach { listId ->
                            session.notifyChildrenChanged(AMARadioBrowser.MEDIA_ID_PLAYLIST_PREFIX + listId, Int.MAX_VALUE, null)
                        }
                        session.notifyChildrenChanged(AMARadioBrowser.MEDIA_ID_ROOT, Int.MAX_VALUE, null)
                    }

                    WidgetUpdateHelper.updateAllWidgets(this@PlayerService, itsCurrentStation, radioPlayer?.isPlaying() ?: false, getCurrentTrackInfo())
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.w(tag, "Failed to propagate library/widget update", t)
                }
            }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val className = rootIntent?.component?.className ?: ""
        if (Utils.isDebug) {
            Log.d(tag, "onTaskRemoved called for component: $className")
        }

        // Ignore temporary Glance trampoline activities from AppWidget list item clicks
        if (className.contains("InvisibleActionTrampolineActivity") ||
            className.contains("ActionTrampolineActivity") ||
            className.contains("glance", ignoreCase = true)
        ) {
            if (Utils.isDebug) {
                Log.d(tag, "Ignoring onTaskRemoved for Glance trampoline activity: $className")
            }
            return
        }

        // ALWAYS remove notification, stop playback, and stop service when main app task is closed/swiped away from Recents
        try {
            if (Utils.isDebug) Log.d(tag, "onTaskRemoved: Main task closed ($className). Stopping playback, releasing session and cancelling notification")
            stop()
            mediaSession?.run {
                release()
                mediaSession = null
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            val manager = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager
            manager?.cancel(NOTIFY_ID)
            notificationIsActive = false
            PlayerServiceUtil.shutdownService()
            stopSelf()
        } catch (t: Throwable) {
            Log.e(tag, "Error in onTaskRemoved", t)
        }
    }

    override fun onDestroy() {
        if (Utils.isDebug) Log.d(tag, "PlayService should be destroyed.")
        PlaybackSource.clearFilterCache()
        com.ounben.amaradio.shake.ShakeCoordinator.removeForegroundListener(shakeForegroundListener)
        try { backgroundShakeDetector?.stop() } catch (t: Throwable) { Log.w(tag, "Failed to stop backgroundShakeDetector", t) }
        backgroundShakeDetector = null
        try { sharedPref?.unregisterOnSharedPreferenceChangeListener(coverArtPrefListener) } catch (t: Throwable) { Log.w(tag, "Failed to unregister pref listener", t) }
        try { sharedPref?.unregisterOnSharedPreferenceChangeListener(shakePrefListener) } catch (t: Throwable) { Log.w(tag, "Failed to unregister shake pref listener", t) }
        try { sharedPref?.unregisterOnSharedPreferenceChangeListener(mediaButtonPrefListener) } catch (t: Throwable) { Log.w(tag, "Failed to unregister media button pref listener", t) }
        clearTrackCoverArt()
        try { serviceScope.cancel() } catch (t: Throwable) { Log.w(tag, "Failed to cancel serviceScope", t) }
        try { stop() } catch (t: Throwable) { Log.w(tag, "stop() failed during onDestroy", t) }
        try {
            mediaSession?.run {
                release()
                mediaSession = null
            }
        } catch (t: Throwable) {
            Log.w(tag, "Failed to release mediaSession during onDestroy", t)
        }
        try { (applicationContext as? AMARadioApp)?.inAppEqualizerManager?.releaseSession() } catch (t: Throwable) { Log.w(tag, "Failed to release EQ session during onDestroy", t) }
        try { (applicationContext as? AMARadioApp)?.dynamicRangeCompressorManager?.releaseSession() } catch (t: Throwable) { Log.w(tag, "Failed to release DRC session during onDestroy", t) }
        closeAudioEffectControlSession()
        try { radioPlayer?.destroy() } catch (t: Throwable) { Log.w(tag, "Failed to destroy radioPlayer during onDestroy", t) }
        if (headsetReceiverRegistered) {
            headsetReceiverRegistered = false
            try { unregisterReceiver(headsetConnectionReceiver) } catch (t: Throwable) { Log.w(tag, "Failed to unregister headsetConnectionReceiver", t) }
        }
        if (noisyReceiverRegistered) {
            noisyReceiverRegistered = false
            try { unregisterReceiver(becomingNoisyReceiver) } catch (t: Throwable) { Log.w(tag, "Failed to unregister becomingNoisyReceiver", t) }
        }
        super.onDestroy()
    }

    private fun ensureForegroundStarted(playState: PlayState = PlayState.Idle) {
        if (!notificationIsActive) {
            try {
                val station = itsCurrentStation
                val title = station?.Name ?: getString(R.string.app_name)
                val subtitle = getDisplaySubtitle().ifEmpty { title }
                val ticker = if (playState == PlayState.PrePlaying) {
                    resources.getString(R.string.notify_pre_play)
                } else {
                    title
                }
                val notification = buildNotificationObject(title, subtitle, ticker, playState)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(NOTIFY_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
                } else {
                    startForeground(NOTIFY_ID, notification)
                }
                notificationIsActive = true
            } catch (t: Throwable) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && t is android.app.ForegroundServiceStartNotAllowedException) {
                    Log.w(tag, "ForegroundServiceStartNotAllowedException in ensureForegroundStarted: ${t.message}")
                } else {
                    Log.e(tag, "Failed to start foreground service in ensureForegroundStarted", t)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureMediaSession()
        super.onStartCommand(intent, flags, startId)
        PlayerServiceUtil.bindService(applicationContext)
        if (Utils.isDebug) {
            Log.d(tag, "onStartCommand: action=${intent?.action}")
        }
        if (itsCurrentStation == null) {
            val app = application as? AMARadioApp
            if (app != null && !PlaybackSource.needsDeferredRestore(app)) {
                itsCurrentStation = PlaybackSource.getLastPlayedStation(app)
                    ?: app.historyManager.first
                    ?: app.favouriteManager.first
                    ?: app.customStationManager.first
            }
        }

        // CRITICAL FAST-PATH: Always call ensureForegroundStarted() immediately to satisfy Android 12-16 5s FGS contract
        ensureForegroundStarted()

        try {
            intent?.let {
                it.action?.let { action ->
                    when (action) {
                        ACTION_SKIP_TO_PREVIOUS -> previous()
                        ACTION_SKIP_TO_NEXT -> next()
                        ACTION_STOP -> { stop(); return START_NOT_STICKY }
                        ACTION_PAUSE -> pause(PauseReason.USER)
                        ACTION_RESUME -> resume()
                        ACTION_TOGGLE_PLAY_PAUSE -> {
                            if (radioPlayer?.isPlaying() == true) pause(PauseReason.USER) else resume()
                        }
                        ACTION_PLAY_STATION -> {
                            val stationId = it.getStringExtra(EXTRA_STATION_ID)
                            val playlistId = it.getStringExtra(EXTRA_PLAYLIST_ID)
                            val listId = it.getStringExtra(EXTRA_LIST_ID)
                            if (!stationId.isNullOrEmpty()) {
                                val placeholderStation = DataRadioStation(StationUuid = stationId, Name = "Connecting...")
                                if (itsCurrentStation == null) {
                                    itsCurrentStation = placeholderStation
                                }
                                updateNotification(PlayState.PrePlaying)

                                serviceScope.launch {
                                    try {
                                        val app = application as? AMARadioApp
                                        val station = amaradioBrowser.getStationById(stationId)
                                            ?: app?.favouriteManager?.getById(stationId)
                                            ?: app?.historyManager?.getById(stationId)
                                            ?: placeholderStation

                                        val stationToPlay = when {
                                            !playlistId.isNullOrEmpty() -> buildPlaylistStationWithQueue(stationId, playlistId, station)
                                            !listId.isNullOrEmpty() -> buildListStationWithQueue(stationId, listId, station)
                                            else -> station
                                        }

                                        withContext(Dispatchers.Main) {
                                            playWithoutWarnings(stationToPlay)
                                        }
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (t: Throwable) {
                                        Log.e(tag, "Failed to start station $stationId from ACTION_PLAY_STATION", t)
                                    }
                                }
                            }
                        }
                        ACTION_PLAY_ALARM -> {
                            val alarmId = it.getStringExtra(EXTRA_ALARM_ID)
                            val alarmStationName = it.getStringExtra(EXTRA_ALARM_STATION_NAME).orEmpty()
                            disarmAlarmWatchdog(stopTone = true)
                            if (!alarmId.isNullOrBlank()) {
                                val placeholderStation = DataRadioStation(
                                    StationUuid = alarmId,
                                    Name = alarmStationName.ifBlank { getString(R.string.action_alarm) }
                                )
                                if (itsCurrentStation == null) {
                                    itsCurrentStation = placeholderStation
                                }
                                updateNotification(PlayState.PrePlaying)

                                serviceScope.launch {
                                    try {
                                        val alarmStation = com.ounben.amaradio.alarm.RadioAlarmManager
                                            .getInstance(applicationContext)
                                            .prepareAlarmPlayback(alarmId)
                                        if (alarmStation != null) {
                                            val app = application as? AMARadioApp
                                            val resolvedStation = amaradioBrowser.getStationById(alarmStation.StationUuid)
                                                ?: app?.favouriteManager?.getById(alarmStation.StationUuid)
                                                ?: app?.historyManager?.getById(alarmStation.StationUuid)
                                                ?: alarmStation
                                            val stationToPlay = if (resolvedStation.StreamUrl.isBlank() && alarmStation.StreamUrl.isNotBlank()) {
                                                alarmStation
                                            } else {
                                                resolvedStation
                                            }
                                            try {
                                                app?.historyManager?.add(stationToPlay)
                                            } catch (t: Throwable) {
                                                Log.w(tag, "Failed adding alarm station to history", t)
                                            }
                                            if (stationToPlay.StreamUrl.isBlank()) {
                                                withContext(Dispatchers.Main) {
                                                    triggerAlarmFallbackTone(
                                                        reason = "empty_stream_url",
                                                        fallbackName = stationToPlay.Name.ifBlank { alarmStationName }
                                                    )
                                                }
                                            } else {
                                                withContext(Dispatchers.Main) {
                                                    playAlarmWithoutWarnings(
                                                        station = stationToPlay,
                                                        fallbackName = stationToPlay.Name.ifBlank { alarmStationName }
                                                    )
                                                }
                                            }
                                        }
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (t: Throwable) {
                                        Log.e(tag, "Failed to start alarm playback for alarmId=$alarmId", t)
                                        withContext(Dispatchers.Main) {
                                            triggerAlarmFallbackTone(
                                                reason = "exception:${t.javaClass.simpleName}",
                                                fallbackName = alarmStationName
                                            )
                                        }
                                    } finally {
                                        com.ounben.amaradio.alarm.RadioAlarmWakeLock.releaseTransitionLock()
                                    }
                                }
                            } else {
                                com.ounben.amaradio.alarm.RadioAlarmWakeLock.releaseTransitionLock()
                            }
                        }
                        ACTION_PLAY_SCHEDULED_RECORDING -> {
                            val scheduleId = it.getStringExtra(EXTRA_SCHEDULE_ID)
                            val fallbackStationId = it.getStringExtra(EXTRA_STATION_ID).orEmpty()
                            val scheduleStationName = it.getStringExtra(EXTRA_ALARM_STATION_NAME).orEmpty()
                            if (!scheduleId.isNullOrBlank()) {
                                val placeholderStation = DataRadioStation(
                                    StationUuid = fallbackStationId.ifBlank { scheduleId },
                                    Name = scheduleStationName.ifBlank { getString(R.string.action_schedule_recording) }
                                )
                                if (itsCurrentStation == null) {
                                    itsCurrentStation = placeholderStation
                                }
                                updateNotification(PlayState.PrePlaying)

                                serviceScope.launch {
                                    try {
                                        val scheduledStation = com.ounben.amaradio.recorder.schedule.RecordingScheduleManager
                                            .getInstance(applicationContext)
                                            .prepareScheduledAudioPlayback(scheduleId)
                                        if (scheduledStation != null) {
                                            val app = application as? AMARadioApp
                                            val resolvedStation = amaradioBrowser.getStationById(scheduledStation.StationUuid)
                                                ?: app?.favouriteManager?.getById(scheduledStation.StationUuid)
                                                ?: app?.historyManager?.getById(scheduledStation.StationUuid)
                                                ?: scheduledStation
                                            val stationToPlay = if (resolvedStation.StreamUrl.isBlank() && scheduledStation.StreamUrl.isNotBlank()) {
                                                scheduledStation
                                            } else {
                                                resolvedStation
                                            }
                                            try {
                                                app?.historyManager?.add(stationToPlay)
                                            } catch (t: Throwable) {
                                                Log.w(tag, "Failed adding scheduled recording station to history", t)
                                            }
                                            withContext(Dispatchers.Main) {
                                                playWithoutWarnings(stationToPlay)
                                            }
                                        }
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (t: Throwable) {
                                        Log.e(tag, "Failed to start scheduled recording playback for scheduleId=$scheduleId", t)
                                    }
                                }
                            }
                        }
                        Intent.ACTION_MEDIA_BUTTON -> {
                            val keyEvent = IntentCompat.getParcelableExtra(it, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                            if (keyEvent != null && keyEvent.action == KeyEvent.ACTION_UP) {
                                when (keyEvent.keyCode) {
                                    KeyEvent.KEYCODE_HEADSETHOOK,
                                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                                        if (radioPlayer?.isPlaying() == true) pause(PauseReason.USER) else resume()
                                    }
                                    KeyEvent.KEYCODE_MEDIA_PLAY -> resume()
                                    KeyEvent.KEYCODE_MEDIA_PAUSE -> pause(PauseReason.USER)
                                    KeyEvent.KEYCODE_MEDIA_STOP -> stop()
                                    KeyEvent.KEYCODE_MEDIA_NEXT -> next()
                                    KeyEvent.KEYCODE_MEDIA_PREVIOUS -> previous()
                                }
                            }
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            Log.e(tag, "Error handling intent in onStartCommand (action=${intent?.action})", t)
        }

        if ((itsCurrentStation != null) && (radioPlayer?.playState != PlayState.Idle)) {
            updateNotification(radioPlayer?.playState ?: PlayState.Paused)
            try {
                WidgetUpdateHelper.updateAllWidgets(this, itsCurrentStation, radioPlayer?.isPlaying() ?: false, getCurrentTrackInfo())
            } catch (t: Throwable) {
                Log.w(tag, "Widget update failed in onStartCommand", t)
            }
        }

        return START_STICKY
    }

    private suspend fun buildPlaylistStationWithQueue(
        stationId: String,
        playlistId: String,
        fallback: DataRadioStation
    ): DataRadioStation {
        return try {
            val playlistStations = withContext(Dispatchers.IO) {
                val userDb = AMARadioUserDatabase.getDatabase(this@PlayerService)
                val allFavorites = userDb.favoriteDao().getAllFavorites().map { entity -> entity.toDataStation() }
                val allItems = userDb.favoriteListDao().getAllItems()
                FavoriteListHelper.filterStationsForList(allFavorites, allItems, playlistId)
            }
            attachQueueToStation(stationId, playlistStations, fallback, PlaybackSource.SOURCE_FAVORITES, playlistId)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(tag, "Failed to build playlist queue for playlistId=$playlistId", t)
            fallback
        }
    }

    private suspend fun buildListStationWithQueue(
        stationId: String,
        listId: String,
        fallback: DataRadioStation
    ): DataRadioStation {
        return try {
            val listStations = withContext(Dispatchers.IO) {
                amaradioBrowser.getStationsForList(listId)
            }
            val filterId = if (listId.startsWith(AMARadioBrowser.MEDIA_ID_FILTER_PREFIX)) {
                listId.substring(AMARadioBrowser.MEDIA_ID_FILTER_PREFIX.length).ifEmpty { null }
            } else {
                null
            }
            val source = when {
                listId == AMARadioBrowser.MEDIA_ID_MUSICS_FAVORITE -> PlaybackSource.SOURCE_FAVORITES
                listId == AMARadioBrowser.MEDIA_ID_MUSICS_HISTORY -> PlaybackSource.SOURCE_HISTORY
                listId == AMARadioBrowser.MEDIA_ID_MUSICS_CUSTOM -> PlaybackSource.SOURCE_CUSTOM
                filterId != null -> PlaybackSource.SOURCE_FILTER
                else -> null
            }
            attachQueueToStation(stationId, listStations, fallback, source, filterId = filterId)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(tag, "Failed to build list queue for listId=$listId", t)
            fallback
        }
    }

    private fun attachQueueToStation(
        stationId: String,
        stations: List<DataRadioStation>,
        fallback: DataRadioStation,
        source: String? = null,
        playlistId: String? = null,
        filterId: String? = null
    ): DataRadioStation {
        if (stations.isEmpty()) return fallback
        val isolatedStations = stations.map { s ->
            s.copy().apply { playableUrl = s.playableUrl }
        }
        val queue = InMemoryStationQueue(this@PlayerService, isolatedStations, source, playlistId, filterId)
        val matched = isolatedStations.find { it.StationUuid == stationId }
        if (matched != null) {
            if (matched.playableUrl.isNullOrEmpty() && !fallback.playableUrl.isNullOrEmpty()) {
                matched.playableUrl = fallback.playableUrl
            }
            return matched
        }
        return fallback.copy().apply {
            this.playableUrl = fallback.playableUrl
            this.queue = queue
        }
    }

    private fun getCurrentTrackInfo(): String? {
        val info = liveInfo
        if (info.track.isNotEmpty() && info.artist.isNotEmpty()) {
            return "${info.artist} - ${info.track}"
        }
        if (info.track.isNotEmpty()) return info.track
        if (info.title.isNotEmpty()) return info.title
        return null
    }

    private fun playWithoutWarnings(station: DataRadioStation) {
        disarmAlarmWatchdog(stopTone = true)
        val generation = playbackGeneration.incrementAndGet()
        playJob?.cancel()
        playJob = serviceScope.launch {
            val fullStation = ensureFullStation(station)
            if (playbackGeneration.get() != generation) return@launch
            this@PlayerService.itsCurrentStation = fullStation
            PlaybackSource.record(this@PlayerService, fullStation)
            startPlaybackForGeneration(generation)
        }
    }

    private fun playAlarmWithoutWarnings(station: DataRadioStation, fallbackName: String) {
        val generation = playbackGeneration.incrementAndGet()
        armAlarmPlaybackWatchdog(generation, fallbackName.ifBlank { station.Name })
        playJob?.cancel()
        playJob = serviceScope.launch {
            val fullStation = ensureFullStation(station)
            if (playbackGeneration.get() != generation) return@launch
            this@PlayerService.itsCurrentStation = fullStation
            PlaybackSource.record(this@PlayerService, fullStation)
            startPlaybackForGeneration(generation)
        }
    }

    private fun armAlarmPlaybackWatchdog(generation: Long, stationName: String) {
        disarmAlarmWatchdog(stopTone = true)
        alarmWatchdogGeneration = generation
        alarmWatchdogStationName = stationName
        alarmWatchdogJob = serviceScope.launch {
            delay(ALARM_FALLBACK_TIMEOUT_MS)
            if (alarmWatchdogGeneration == generation &&
                playbackGeneration.get() == generation &&
                radioPlayer?.isPlaying() != true
            ) {
                triggerAlarmFallbackTone(reason = "timeout")
            }
        }
    }

    private fun isAlarmWatchdogArmedForCurrentGeneration(): Boolean {
        val armed = alarmWatchdogGeneration
        return armed > 0L && armed == playbackGeneration.get()
    }

    private fun disarmAlarmWatchdog(stopTone: Boolean = false) {
        alarmWatchdogGeneration = -1L
        alarmWatchdogStationName = ""
        alarmWatchdogJob?.cancel()
        alarmWatchdogJob = null
        if (stopTone) {
            com.ounben.amaradio.alarm.RadioAlarmFallbackTone.stop(applicationContext)
        }
    }

    private fun triggerAlarmFallbackTone(reason: String, fallbackName: String? = null) {
        val stationName = fallbackName?.takeIf { it.isNotBlank() }
            ?: alarmWatchdogStationName.takeIf { it.isNotBlank() }
            ?: itsCurrentStation?.Name.orEmpty()
        disarmAlarmWatchdog(stopTone = false)
        Log.w(tag, "Alarm playback failed ($reason) for '$stationName' — triggering fallback alarm tone")
        try {
            radioPlayer?.stop()
        } catch (t: Throwable) {
            Log.w(tag, "Failed stopping radioPlayer before fallback alarm tone", t)
        }
        releaseWakeLockAndWifiLock()
        com.ounben.amaradio.alarm.RadioAlarmFallbackTone.start(applicationContext, stationName)
    }

    private fun playAndWarnIfMetered(station: DataRadioStation) {
        val delta = System.currentTimeMillis() - lastMeteredConnectionWarningTime
        val bypass = pauseReason == PauseReason.METERED_CONNECTION &&
            delta in (1 until METERED_CONNECTION_WARNING_COOLDOWN)
        if (bypass) {
            pauseReason = PauseReason.NONE
            lastMeteredConnectionWarningTime = 0
            startMeteredConnectionListener()
            playWithoutWarnings(station)
            return
        }
        Utils.playAndWarnIfMetered(
            application as AMARadioApp,
            station,
            PlayerType.AMARadio,
            { playWithoutWarnings(station) },
            object : Utils.MeteredWarningCallback {
                override fun warn(station: DataRadioStation, playerType: PlayerType) {
                    PlaybackSource.record(this@PlayerService, station)
                    setStation(station)
                    warnAboutMeteredConnection(playerType)
                }
            },
        )
    }

    fun setStation(station: DataRadioStation) {
        serviceScope.launch {
            try {
                val fullStation = ensureFullStation(station)

                withContext(Dispatchers.Main) {
                    if (this@PlayerService.itsCurrentStation?.StationUuid != fullStation.StationUuid) {
                        currentStationBitmap = null
                        currentStationArtworkBytes = null
                        clearTrackCoverArt()
                    }
                    this@PlayerService.itsCurrentStation = fullStation
                    this@PlayerService.lastPlayStartTime = 0 // Reset time basis for new station to prevent AA sync issues

                    // Prepare full metadata in background (including JPEG compression off Main Thread)
                    val (bitmap, bitmapBytes) = withContext(Dispatchers.IO) { fetchStationArtwork(fullStation) }
                    currentStationBitmap = bitmap
                    currentStationArtworkBytes = bitmapBytes

                    // Initial metadata: Use current live title if available, else null (will fallback to tags)
                    val metadata = Media3Utils.buildMetadata(
                        fullStation,
                        liveInfo.title,
                        getActiveArtworkBitmap() ?: bitmap,
                        coverArtUri = getActiveCoverArtUri(),
                        artworkData = getActiveArtworkBytes() ?: bitmapBytes
                    )

                    // 1. Update Player Playlist Metadata
                    radioPlayer?.player?.let { player ->
                        if (radioPlayer?.isLocal == true) {
                            try {
                                player.playlistMetadata = metadata
                                val itemIndex = player.currentMediaItemIndex.coerceAtLeast(0)
                                if (player.mediaItemCount > itemIndex) {
                                    val currentItem = player.getMediaItemAt(itemIndex)
                                    if (currentItem.mediaMetadata != metadata) {
                                        val updatedItem = currentItem.buildUpon()
                                            .setMediaMetadata(metadata)
                                            .build()
                                        player.replaceMediaItem(itemIndex, updatedItem)
                                    }
                                }
                            } catch (t: Throwable) {
                                Log.w(tag, "setStation player metadata update skipped", t)
                            }
                        }
                    }

                    // 2. Ensure MediaSession is aware of the changes
                    syncMediaSessionButtonPreferences()
                    updateNotification(if (radioPlayer?.isPlaying() == true) PlayState.Playing else PlayState.Paused)

                    if (Utils.isDebug) {
                        Log.d(tag, "Station set: ${fullStation.Name}")
                    }
                    try {
                        WidgetUpdateHelper.updateAllWidgets(this@PlayerService, fullStation, radioPlayer?.isPlaying() ?: false, getCurrentTrackInfo())
                    } catch (t: Throwable) {
                        Log.w(tag, "Widget update failed in setStation", t)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(tag, "setStation failed for ${station.Name}", t)
            }
        }
    }

    private suspend fun ensureFullStation(station: DataRadioStation): DataRadioStation {
        val app = application as? AMARadioApp ?: return station
        val originalQueue = station.queue
        val fullStation = try {
            app.favouriteManager.getById(station.StationUuid)
                ?: app.historyManager.getById(station.StationUuid)
                ?: app.customStationManager.getById(station.StationUuid)
                ?: withContext(Dispatchers.IO) {
                    AMARadioDatabase.getDatabase(app)
                        .stationDao().getStationByUuid(station.StationUuid)?.toDataStation()
                }
                ?: station
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(tag, "ensureFullStation lookup failed for ${station.StationUuid}", t)
            station
        }

        val finalStation = fullStation.getLightweightCopy()
        finalStation.HomePageUrl = fullStation.HomePageUrl
        finalStation.Country = fullStation.Country
        finalStation.State = fullStation.State
        finalStation.TagsAll = fullStation.TagsAll
        finalStation.Language = fullStation.Language
        finalStation.Codec = fullStation.Codec
        finalStation.Bitrate = fullStation.Bitrate
        finalStation.Votes = fullStation.Votes
        finalStation.ClickCount = fullStation.ClickCount
        finalStation.ClickTrend = fullStation.ClickTrend
        finalStation.Hls = fullStation.Hls
        finalStation.LastChangeTime = fullStation.LastChangeTime
        finalStation.Creation = fullStation.Creation
        finalStation.ChangeUuid = fullStation.ChangeUuid
        finalStation.LastCheckOkTime = fullStation.LastCheckOkTime

        if (originalQueue != null) {
            finalStation.queue = originalQueue
        }
        return finalStation
    }

    fun playCurrentStation() {
        val generation = playbackGeneration.incrementAndGet()
        playJob?.cancel()
        playJob = serviceScope.launch {
            startPlaybackForGeneration(generation)
        }
    }

    private suspend fun startPlaybackForGeneration(generation: Long) {
        try {
            val station = itsCurrentStation
            if (station != null) {
                // ALWAYS reset metadata & bitmap for a fresh start. NO "old" data.
                clearTrackCoverArt()
                liveInfo = StreamLiveInfo(null)
                lastPushedLiveTitle = null
                currentStationBitmap = null
                currentStationArtworkBytes = null

                serviceScope.launch {
                    try {
                        val (bitmap, bitmapBytes) = withContext(Dispatchers.IO) { fetchStationArtwork(station) }
                        if (itsCurrentStation?.StationUuid == station.StationUuid) {
                            currentStationBitmap = bitmap
                            currentStationArtworkBytes = bitmapBytes
                            updateNotification(if (radioPlayer?.isPlaying() == true) PlayState.Playing else PlayState.PrePlaying)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.w(tag, "Failed to fetch station bitmap on playback start", t)
                    }
                }

                updateMetadata() // Sync current state (clears subtitle)

                if (Utils.isDebug) {
                    Log.d(tag, "Playing station: ${station.Name}")
                }
                try {
                    WidgetUpdateHelper.updateAllWidgets(this@PlayerService, station, radioPlayer?.isPlaying() ?: false, getCurrentTrackInfo())
                } catch (t: Throwable) {
                    Log.w(tag, "Widget update failed on playback start", t)
                }

                // Fire & Forget: Report click to official API for community ranking
                try {
                    val app = application as? AMARadioApp
                    if (app != null) {
                        Utils.reportClickToOfficialApi(this@PlayerService, app.httpClient, station.StationUuid)
                    }
                } catch (t: Throwable) {
                    Log.w(tag, "Failed to report station click", t)
                }
            }

            lastErrorFromPlayer = -1
            lastWarningFromPlayer = -1
            lastPlayStartTime = 0 // Reset timer for new playback
            this.pauseReason = PauseReason.NONE
            streamInfo = null
            // Promote to foreground synchronously BEFORE requesting audio focus so Android 17
            // background audio hardening sees an active mediaPlayback FGS on resume.
            ensureForegroundStarted(PlayState.PrePlaying)
            updateNotification(PlayState.PrePlaying)

            val focusResult = acquireAudioFocusAsync(generation)
            if (playbackGeneration.get() != generation || pauseReason != PauseReason.NONE) {
                return
            }

            if (focusResult == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                acquireWakeLockAndWifiLock()
                radioPlayer?.setVolume(FULL_VOLUME)
                station?.let { radioPlayer?.play(it) }
            } else if (focusResult == AudioManager.AUDIOFOCUS_REQUEST_FAILED) {
                Log.e(tag, "acquiring audio focus failed!")
                toastOnUi(R.string.error_grant_audiofocus)
                updateNotification(PlayState.Paused)
                if (alarmWatchdogGeneration == generation) {
                    triggerAlarmFallbackTone(reason = "audio_focus_failed")
                }
            } else {
                updateNotification(PlayState.Paused)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(tag, "startPlaybackForGeneration failed", t)
            updateNotification(PlayState.Error)
            if (alarmWatchdogGeneration == generation) {
                triggerAlarmFallbackTone(reason = "start_exception:${t.javaClass.simpleName}")
            }
        }
    }

    fun pause(reason: PauseReason) {
        if (Utils.isDebug) Log.d(tag, "pausing playback, reason $reason")
        disarmAlarmWatchdog(stopTone = true)
        playbackGeneration.incrementAndGet()
        playJob?.cancel()
        this.pauseReason = reason
        this.isTransitioning = false
        lastErrorFromPlayer = -1
        lastWarningFromPlayer = -1
        forceStopAudioWarning()
        if (reason == PauseReason.METERED_CONNECTION) lastMeteredConnectionWarningTime = System.currentTimeMillis()
        releaseWakeLockAndWifiLock()
        if (reason != PauseReason.FOCUS_LOSS_TRANSIENT || !isAutoResumeAudioFocusEnabled()) {
            releaseAudioFocus()
        }
        
        try {
            radioPlayer?.pause()
        } catch (t: Throwable) {
            Log.e(tag, "radioPlayer.pause() failed", t)
        }

        // Sync with MediaSession immediately on the Main thread
        // No heavy metadata replacement here to avoid disrupting the Pause transition
        syncMediaSessionButtonPreferences()
    }

    fun next() {
        try {
            if (Utils.isDebug) {
                Log.d(tag, "next() called")
            }
            if (isDuplicateSkip(next = true)) return
            val app = application as? AMARadioApp ?: return
            val station = itsCurrentStation
            if (station == null) {
                if (PlaybackSource.needsDeferredRestore(app)) {
                    serviceScope.launch {
                        try {
                            val restored = itsCurrentStation
                                ?: PlaybackSource.awaitAndGetLastPlayedStation(app)
                                ?: app.historyManager.first
                                ?: app.favouriteManager.first
                                ?: app.customStationManager.first
                                ?: return@launch
                            withContext(Dispatchers.Main) {
                                if (itsCurrentStation == null) {
                                    itsCurrentStation = restored
                                }
                                performSkip(app, itsCurrentStation ?: restored, next = true)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            Log.e(tag, "Deferred next() failed", t)
                        }
                    }
                }
                return
            }

            performSkip(app, station, next = true)
        } catch (t: Throwable) {
            Log.e(tag, "next() failed", t)
        }
    }

    /**
     * The same skip request may arrive twice, e.g. when the service is started by a
     * media key: super.onStartCommand (Media3) can dispatch the key to the session
     * (seekToNext -> next()) while onStartCommand also handles ACTION_MEDIA_BUTTON.
     * Ignore a repeat within a short window so one key press skips one station.
     */
    private fun isDuplicateSkip(next: Boolean): Boolean {
        synchronized(skipDebounceLock) {
            val now = SystemClock.elapsedRealtime()
            val last = if (next) lastSkipNextAt else lastSkipPreviousAt
            if (now - last < SKIP_DEBOUNCE_MS) return true
            if (next) lastSkipNextAt = now else lastSkipPreviousAt = now
            return false
        }
    }

    fun previous() {
        try {
            if (Utils.isDebug) {
                Log.d(tag, "previous() called")
            }
            if (isDuplicateSkip(next = false)) return
            val app = application as? AMARadioApp ?: return
            val station = itsCurrentStation
            if (station == null) {
                if (PlaybackSource.needsDeferredRestore(app)) {
                    serviceScope.launch {
                        try {
                            val restored = itsCurrentStation
                                ?: PlaybackSource.awaitAndGetLastPlayedStation(app)
                                ?: app.historyManager.first
                                ?: app.favouriteManager.first
                                ?: app.customStationManager.first
                                ?: return@launch
                            withContext(Dispatchers.Main) {
                                if (itsCurrentStation == null) {
                                    itsCurrentStation = restored
                                }
                                performSkip(app, itsCurrentStation ?: restored, next = false)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            Log.e(tag, "Deferred previous() failed", t)
                        }
                    }
                }
                return
            }

            performSkip(app, station, next = false)
        } catch (t: Throwable) {
            Log.e(tag, "previous() failed", t)
        }
    }

    private fun performSkip(app: AMARadioApp, station: DataRadioStation, next: Boolean) {
        // Station's list; without one (e.g. from search) depends on the setting
        val queue = PlaybackSource.queueForSkip(app, station)
        val targetStation = if (next) {
            queue.getNextById(station.StationUuid)
        } else {
            queue.getPreviousById(station.StationUuid)
        } ?: run {
            if (Utils.isDebug) {
                Log.w(tag, "${if (next) "next" else "previous"}() - no station found in queue")
            }
            return
        }

        if (radioPlayer?.isPlaying() == true) playWithoutWarnings(targetStation) else playAndWarnIfMetered(targetStation)
    }

    private fun updateBackgroundShakeDetector() {
        try {
            val config = com.ounben.amaradio.shake.ShakeSettings.load(sharedPref)
            val recordingFeatureEnabled = com.ounben.amaradio.recorder.schedule.isRecordingFeatureEnabled(applicationContext)
            val recordModeUnsupported =
                config.actionMode == com.ounben.amaradio.shake.ShakeActionMode.RECORD && !recordingFeatureEnabled
            val playbackActive = currentPlayStateForShake == PlayState.Playing ||
                currentPlayStateForShake == PlayState.PrePlaying ||
                isTransitioning
            val activeRecordingForShake =
                config.actionMode == com.ounben.amaradio.shake.ShakeActionMode.RECORD &&
                    recordingFeatureEnabled &&
                    try {
                        com.ounben.amaradio.recorder.RecordManager.getInstance(applicationContext)
                            .recordingState.value.isRecording
                    } catch (t: Throwable) {
                        Log.w(tag, "Failed to check recording state in updateBackgroundShakeDetector", t)
                        false
                    }
            val shouldListen = config.isEnabled &&
                !recordModeUnsupported &&
                config.workInBackground &&
                !com.ounben.amaradio.shake.ShakeCoordinator.isForegroundActive &&
                (playbackActive || activeRecordingForShake) &&
                com.ounben.amaradio.shake.ShakeDetector.isSupported(applicationContext)

            if (shouldListen) {
                val detector = backgroundShakeDetector ?: com.ounben.amaradio.shake.ShakeDetector(
                    context = applicationContext,
                    sensitivity = config.sensitivity,
                    onShake = {
                        handler?.post { handleBackgroundShake() }
                    }
                ).also { backgroundShakeDetector = it }
                detector.updateSensitivity(config.sensitivity)
                detector.start()
            } else {
                backgroundShakeDetector?.stop()
            }
        } catch (t: Throwable) {
            Log.w(tag, "updateBackgroundShakeDetector failed", t)
        }
    }

    private fun handleBackgroundShake() {
        try {
            val config = com.ounben.amaradio.shake.ShakeSettings.load(sharedPref)
            if (!config.isEnabled || !config.workInBackground || com.ounben.amaradio.shake.ShakeCoordinator.isForegroundActive) {
                if (Utils.isDebug) {
                    Log.d(
                        tag,
                        "Background shake skipped (enabled=${config.isEnabled}, bg=${config.workInBackground}, fg=${com.ounben.amaradio.shake.ShakeCoordinator.isForegroundActive})"
                    )
                }
                return
            }
            val recordingFeatureEnabled = com.ounben.amaradio.recorder.schedule.isRecordingFeatureEnabled(applicationContext)
            val recordingActive = try {
                recordingFeatureEnabled &&
                    com.ounben.amaradio.recorder.RecordManager.getInstance(applicationContext).recordingState.value.isRecording
            } catch (t: Throwable) {
                Log.w(tag, "Failed to check recording state on background shake", t)
                false
            }
            if (config.actionMode != com.ounben.amaradio.shake.ShakeActionMode.RECORD &&
                config.ignoreWhileRecording &&
                recordingActive
            ) {
                if (Utils.isDebug) {
                    Log.d(tag, "Background shake ignored: recording active")
                }
                return
            }
            if (Utils.isDebug) {
                Log.d(
                    tag,
                    "Background shake triggered (action=${config.actionMode}, source=${config.randomSource}, sensitivity=${config.sensitivity})"
                )
            }
            when (config.actionMode) {
                com.ounben.amaradio.shake.ShakeActionMode.NEXT -> {
                    if (config.hapticFeedback) {
                        com.ounben.amaradio.shake.ShakeFeedback.performHaptic(applicationContext)
                    }
                    next()
                }
                com.ounben.amaradio.shake.ShakeActionMode.RANDOM -> {
                    if (config.hapticFeedback) {
                        com.ounben.amaradio.shake.ShakeFeedback.performHaptic(applicationContext)
                    }
                    playRandomStationFromShake(
                        fromCurrentList = config.randomSource == com.ounben.amaradio.shake.ShakeRandomSource.CURRENT_LIST
                    )
                }
                com.ounben.amaradio.shake.ShakeActionMode.RECORD -> {
                    if (!recordingFeatureEnabled) return
                    val recordManager = com.ounben.amaradio.recorder.RecordManager.getInstance(applicationContext)
                    if (recordingActive) {
                        if (config.hapticFeedback) {
                            com.ounben.amaradio.shake.ShakeFeedback.performHaptic(
                                applicationContext,
                                com.ounben.amaradio.shake.ShakeHapticStyle.RECORDING_STOP
                            )
                        }
                        recordManager.stopRecording()
                    } else {
                        val station = itsCurrentStation ?: run {
                            if (Utils.isDebug) {
                                Log.d(tag, "Background shake-to-record skipped: no current station")
                            }
                            return
                        }
                        recordManager.startRecording(station, 0L)
                        if (config.hapticFeedback) {
                            com.ounben.amaradio.shake.ShakeFeedback.performHaptic(
                                applicationContext,
                                com.ounben.amaradio.shake.ShakeHapticStyle.RECORDING_START
                            )
                        }
                    }
                }
                com.ounben.amaradio.shake.ShakeActionMode.OFF -> Unit
            }
        } catch (t: Throwable) {
            Log.e(tag, "handleBackgroundShake failed", t)
        }
    }

    private fun playRandomStationFromShake(fromCurrentList: Boolean) {
        val app = application as? AMARadioApp ?: run {
            Log.w(tag, "playRandomStationFromShake aborted: application is not AMARadioApp")
            return
        }
        val currentStation = itsCurrentStation
        val currentUuid = currentStation?.StationUuid
        serviceScope.launch(Dispatchers.IO) {
            try {
                val fromQueue = if (fromCurrentList && currentStation != null) {
                    try {
                        val activeQueue = PlaybackSource.queueForSkip(app, currentStation)
                        val queueList = activeQueue.getList()
                        if (queueList.size > 1) {
                            val picked = com.ounben.amaradio.shake.ShakeSettings.pickRandomExcluding(
                                queueList,
                                currentUuid
                            )
                            picked?.copy()?.apply {
                                playableUrl = picked.playableUrl
                                this.queue = activeQueue
                            }
                        } else {
                            null
                        }
                    } catch (t: Throwable) {
                        Log.w(tag, "Failed to pick random station from current queue, falling back to database", t)
                        null
                    }
                } else {
                    null
                }

                val target = fromQueue ?: run {
                    val dao = com.ounben.amaradio.database.AMARadioDatabase.getDatabase(applicationContext).stationDao()
                    val entity = if (!currentUuid.isNullOrBlank()) {
                        dao.getRandomStationExcluding(currentUuid) ?: dao.getRandomStation()
                    } else {
                        dao.getRandomStation()
                    }
                    entity?.toDataStation()
                }
                if (target == null) {
                    Log.w(tag, "playRandomStationFromShake: no random station available")
                    return@launch
                }

                if (Utils.isDebug) {
                    Log.d(
                        tag,
                        "playRandomStationFromShake: playing '${target.Name}' (fromQueue=${fromQueue != null})"
                    )
                }
                withContext(Dispatchers.Main) {
                    if (radioPlayer?.isPlaying() == true) {
                        playWithoutWarnings(target)
                    } else {
                        playAndWarnIfMetered(target)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(tag, "playRandomStationFromShake failed", t)
            }
        }
    }

    /**
     * Plays a random station triggered from a MediaSession controller (e.g. Android Auto Shuffle button).
     * Mirrors the main app's shuffle scope: shuffles within Favorites / the active Favorite Playlist
     * when currently listening to Favorites, otherwise picks randomly from the full station database.
     */
    fun playRandomStationFromMediaSession() {
        val app = application as? AMARadioApp ?: run {
            Log.w(tag, "playRandomStationFromMediaSession aborted: application is not AMARadioApp")
            return
        }
        val currentStation = itsCurrentStation
        val currentUuid = currentStation?.StationUuid
        serviceScope.launch(Dispatchers.IO) {
            try {
                val activeQueue = currentStation?.queue
                val isFavoritesScope = activeQueue === app.favouriteManager ||
                    (activeQueue is com.ounben.amaradio.InMemoryStationQueue &&
                        (activeQueue.source == PlaybackSource.SOURCE_FAVORITES || !activeQueue.playlistId.isNullOrEmpty()))

                val fromFavorites = if (currentStation != null && isFavoritesScope) {
                    try {
                        val resolvedQueue = PlaybackSource.queueForSkip(app, currentStation)
                        val queueList = resolvedQueue.getList()
                        if (queueList.size > 1) {
                            val picked = com.ounben.amaradio.shake.ShakeSettings.pickRandomExcluding(
                                queueList,
                                currentUuid
                            )
                            picked?.copy()?.apply {
                                playableUrl = picked.playableUrl
                                this.queue = resolvedQueue
                            }
                        } else {
                            null
                        }
                    } catch (t: Throwable) {
                        Log.w(tag, "Failed to pick random station from favorites queue, falling back to database", t)
                        null
                    }
                } else {
                    null
                }

                val target = fromFavorites ?: run {
                    val dao = com.ounben.amaradio.database.AMARadioDatabase.getDatabase(applicationContext).stationDao()
                    val entity = if (!currentUuid.isNullOrBlank()) {
                        dao.getRandomStationExcluding(currentUuid) ?: dao.getRandomStation()
                    } else {
                        dao.getRandomStation()
                    }
                    entity?.toDataStation()
                }
                if (target == null) {
                    Log.w(tag, "playRandomStationFromMediaSession: no random station available")
                    return@launch
                }

                if (Utils.isDebug) {
                    Log.d(
                        tag,
                        "playRandomStationFromMediaSession: playing '${target.Name}' (fromFavorites=${fromFavorites != null})"
                    )
                }
                withContext(Dispatchers.Main) {
                    playWithoutWarnings(target)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(tag, "playRandomStationFromMediaSession failed", t)
            }
        }
    }

    /**
     * Adds the currently selected/playing station to favorites from a MediaSession controller
     * (e.g. Android Auto Star button). Intentionally add-only so tapping an already-favorited
     * station while driving cannot accidentally remove it.
     */
    fun addCurrentStationToFavoritesFromMediaSession() {
        try {
            val app = application as? AMARadioApp ?: run {
                Log.w(tag, "addCurrentStationToFavoritesFromMediaSession aborted: application is not AMARadioApp")
                return
            }
            val station = itsCurrentStation ?: run {
                if (Utils.isDebug) {
                    Log.d(tag, "addCurrentStationToFavoritesFromMediaSession: no current station")
                }
                return
            }
            if (station.StationUuid.isEmpty()) return
            if (!app.favouriteManager.has(station.StationUuid)) {
                app.favouriteManager.add(station)
                if (Utils.isDebug) {
                    Log.d(tag, "addCurrentStationToFavoritesFromMediaSession: added '${station.Name}' to favorites")
                }
            }
            handler?.post { syncMediaSessionButtonPreferences() }
        } catch (t: Throwable) {
            Log.e(tag, "addCurrentStationToFavoritesFromMediaSession failed", t)
        }
    }

    fun resume() {
        try {
            if (Utils.isDebug) Log.d(tag, "resuming playback.")
            disarmAlarmWatchdog(stopTone = true)
            forceStopAudioWarning()
            var bypass = false
            if (pauseReason == PauseReason.METERED_CONNECTION) {
                val delta = System.currentTimeMillis() - lastMeteredConnectionWarningTime
                bypass = delta in (1 until METERED_CONNECTION_WARNING_COOLDOWN)
            }
            pauseReason = PauseReason.NONE
            lastMeteredConnectionWarningTime = 0
            val app = application as? AMARadioApp
            val current = itsCurrentStation
            if (current == null && app != null && PlaybackSource.needsDeferredRestore(app)) {
                val generation = playbackGeneration.get()
                serviceScope.launch {
                    try {
                        val restored = itsCurrentStation
                            ?: PlaybackSource.awaitAndGetLastPlayedStation(app)
                            ?: app.historyManager.first
                            ?: app.favouriteManager.first
                            ?: app.customStationManager.first
                            ?: return@launch
                        withContext(Dispatchers.Main) {
                            if (playbackGeneration.get() != generation || pauseReason != PauseReason.NONE) {
                                return@withContext
                            }
                            if (radioPlayer?.isPlaying() == false) {
                                if (bypass) {
                                    startMeteredConnectionListener()
                                    playWithoutWarnings(restored)
                                } else {
                                    playAndWarnIfMetered(restored)
                                }
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e(tag, "Deferred resume() failed", t)
                    }
                }
                return
            }
            val station = current ?: app?.let { PlaybackSource.getLastPlayedStation(it) }
                ?: app?.historyManager?.first
                ?: app?.favouriteManager?.first
                ?: app?.customStationManager?.first
            if ((radioPlayer?.isPlaying() == false) && (station != null)) {
                if (bypass) {
                    startMeteredConnectionListener()
                    playWithoutWarnings(station)
                } else {
                    playAndWarnIfMetered(station)
                }
            }
        } catch (t: Throwable) {
            Log.e(tag, "resume() failed", t)
        }
    }

    fun stop() {
        if (Utils.isDebug) Log.d(tag, "stopping playback.")
        disarmAlarmWatchdog(stopTone = true)
        playbackGeneration.incrementAndGet()
        playJob?.cancel()
        isTransitioning = false
        // User pause reason keeps the Play button in system UI
        pauseReason = PauseReason.USER 
        lastErrorFromPlayer = -1
        lastWarningFromPlayer = -1
        lastMeteredConnectionWarningTime = 0
        notificationIsActive = false
        clearTrackCoverArt()
        liveInfo = StreamLiveInfo(null)
        streamInfo = null
        forceStopAudioWarning()
        releaseAudioFocus()
        closeAudioEffectControlSession()
        try {
            radioPlayer?.stop()
        } catch (t: Throwable) {
            Log.e(tag, "radioPlayer.stop() failed", t)
        }
        releaseWakeLockAndWifiLock()
        clearTimer()
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (t: Throwable) {
            Log.w(tag, "stopForeground failed in stop()", t)
        }
        stopMeteredConnectionListener()

        // Final sync to show Play button instead of nothing in Android Media Player
        syncMediaSessionButtonPreferences()
        try {
            WidgetUpdateHelper.updateAllWidgets(this, itsCurrentStation, false, null)
        } catch (t: Throwable) {
            Log.w(tag, "Widget update failed in stop()", t)
        }
    }

    private suspend fun acquireAudioFocusAsync(generation: Long): Int = withContext(audioFocusDispatcher) {
        if (playbackGeneration.get() != generation) {
            return@withContext AudioManager.AUDIOFOCUS_REQUEST_FAILED
        }
        if (Utils.isDebug) Log.d(tag, "acquiring audio focus.")
        val am = audioManager ?: return@withContext AudioManager.AUDIOFOCUS_REQUEST_FAILED
        try {
            val playbackAttributes = android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            val builder = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(playbackAttributes)
                .setAcceptsDelayedFocusGain(true)
            val mainHandler = handler
            if (mainHandler != null) {
                builder.setOnAudioFocusChangeListener(afChangeListener, mainHandler)
            } else {
                builder.setOnAudioFocusChangeListener(afChangeListener)
            }
            val req = builder.build()
            val result = try {
                am.requestAudioFocus(req)
            } catch (t: Throwable) {
                Log.e(tag, "requestAudioFocus threw exception", t)
                AudioManager.AUDIOFOCUS_REQUEST_FAILED
            }
            if (Utils.isDebug) Log.d(tag, "audio focus result: $result")

            if (playbackGeneration.get() != generation) {
                if (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED || result == AudioManager.AUDIOFOCUS_REQUEST_DELAYED) {
                    try {
                        am.abandonAudioFocusRequest(req)
                    } catch (t: Throwable) {
                        Log.w(tag, "Failed to abandon stale audio focus request", t)
                    }
                }
                return@withContext AudioManager.AUDIOFOCUS_REQUEST_FAILED
            }

            if (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED || result == AudioManager.AUDIOFOCUS_REQUEST_DELAYED) {
                audioFocusRequest = req
            }
            result
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(tag, "acquireAudioFocusAsync failed", t)
            AudioManager.AUDIOFOCUS_REQUEST_FAILED
        }
    }

    private fun releaseAudioFocus() {
        if (Utils.isDebug) Log.d(tag, "releasing audio focus.")
        val am = audioManager ?: return
        val req = audioFocusRequest ?: return
        audioFocusRequest = null
        CoroutineScope(audioFocusDispatcher + serviceScopeExceptionHandler).launch {
            try {
                am.abandonAudioFocusRequest(req)
            } catch (t: Throwable) {
                Log.w(tag, "Failed to abandon audio focus", t)
            }
        }
    }

    @Suppress("WakelockTimeout")
    fun acquireWakeLockAndWifiLock() {
        if (Utils.isDebug) Log.d(tag, "acquiring wake lock and wifi lock.")
        try {
            val pm = powerManager
            if (pm != null) {
                if (wakeLock == null) {
                    wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PlayerService:")
                }
                wakeLock?.let {
                    if (!it.isHeld) it.acquire()
                }
            }
        } catch (t: Throwable) {
            Log.w(tag, "Failed to acquire wake lock", t)
        }

        try {
            val wm = itsContext?.getSystemService(WIFI_SERVICE) as? WifiManager
            wm?.let {
                if (wifiLock == null) {
                    val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                    } else {
                        @Suppress("DEPRECATION")
                        WifiManager.WIFI_MODE_FULL_HIGH_PERF
                    }
                    wifiLock = it.createWifiLock(mode, "PlayerService")
                }
                wifiLock?.let { wl ->
                    if (!wl.isHeld) wl.acquire()
                }
            }
        } catch (t: Throwable) {
            Log.w(tag, "Failed to acquire wifi lock", t)
        }
    }

    private fun releaseWakeLockAndWifiLock() {
        if (Utils.isDebug) Log.d(tag, "releasing wake lock and wifi lock.")
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (t: Throwable) {
            Log.w(tag, "Failed to release wake lock", t)
        } finally {
            wakeLock = null
        }
        try {
            wifiLock?.let { if (it.isHeld) it.release() }
        } catch (t: Throwable) {
            Log.w(tag, "Failed to release wifi lock", t)
        } finally {
            wifiLock = null
        }
    }

    private fun buildNotificationObject(theTitle: String, theMessage: String, theTicker: String, playState: PlayState?): Notification {
        var msg = theMessage
        val notificationIntent = Intent(this, ActivityMain::class.java).apply {
            putExtra("stationid", itsCurrentStation?.StationUuid)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val stopIntent = Intent(this, PlayerService::class.java).apply { action = ACTION_STOP }
        val pendingIntentStop = PendingIntent.getService(this, 0, stopIntent, pendingIntentFlag)
        val nextIntent = Intent(this, PlayerService::class.java).apply { action = ACTION_SKIP_TO_NEXT }
        val pendingIntentNext = PendingIntent.getService(this, 0, nextIntent, pendingIntentFlag)
        val previousIntent = Intent(this, PlayerService::class.java).apply { action = ACTION_SKIP_TO_PREVIOUS }
        val pendingIntentPrevious = PendingIntent.getService(this, 0, previousIntent, pendingIntentFlag)

        if (((playState == PlayState.Paused) || (playState == PlayState.Idle)) && (pauseReason == PauseReason.METERED_CONNECTION)) {
            msg = resources.getString(R.string.notify_metered_connection)
        } else if (lastErrorFromPlayer != -1) {
            try { msg = resources.getString(lastErrorFromPlayer) } catch (_: Exception) {}
        }

        val contentIntent = PendingIntent.getActivity(itsContext ?: this, 0, notificationIntent, PendingIntent.FLAG_UPDATE_CURRENT or pendingIntentFlag)
        val builder = NotificationCompat.Builder(itsContext ?: this, NOTIFICATION_CHANNEL_ID)
            .setContentIntent(contentIntent)
            .setContentTitle(theTitle)
            .setContentText(msg)
            .setWhen(System.currentTimeMillis())
            .setTicker(theTicker)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setSmallIcon(R.drawable.ic_play_arrow_24dp)
            .setLargeIcon(getActiveArtworkBitmap())
            .addAction(R.drawable.ic_stop_24dp, getString(R.string.action_stop), pendingIntentStop)
            .addAction(R.drawable.ic_skip_previous_24dp, getString(R.string.action_skip_to_previous), pendingIntentPrevious)

        if ((playState == PlayState.Playing) || (playState == PlayState.PrePlaying)) {
            val pauseIntent = Intent(this, PlayerService::class.java).apply { action = ACTION_PAUSE }
            val pendingIntentPause = PendingIntent.getService(this, 0, pauseIntent, pendingIntentFlag)
            builder.addAction(R.drawable.ic_pause_24dp, getString(R.string.action_pause), pendingIntentPause)
            builder.setUsesChronometer(true).setOngoing(true)
        } else {
            val resumeIntent = Intent(this, PlayerService::class.java).apply { action = ACTION_RESUME }
            val pendingIntentResume = PendingIntent.getService(this, 0, resumeIntent, pendingIntentFlag)
            builder.addAction(R.drawable.ic_play_arrow_24dp, getString(R.string.action_resume), pendingIntentResume)
            builder.setUsesChronometer(false).setDeleteIntent(pendingIntentStop).setOngoing(false)
        }
        builder.addAction(R.drawable.ic_skip_next_24dp, getString(R.string.action_skip_to_next), pendingIntentNext)

        mediaSession?.let {
            builder.setStyle(androidx.media3.session.MediaStyleNotificationHelper.MediaStyle(it).setShowActionsInCompactView(1, 2, 3))
        }
        return builder.build()
    }

    private fun sendMessage(theTitle: String, theMessage: String, theTicker: String, playState: PlayState?) {
        val notification = try {
            buildNotificationObject(theTitle, theMessage, theTicker, playState)
        } catch (t: Throwable) {
            Log.e(tag, "Failed to build notification object", t)
            return
        }
        val manager = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager

        try {
            val isPlayingOrPaused = (playState == PlayState.Playing || playState == PlayState.PrePlaying || playState == PlayState.Paused)

            if (isPlayingOrPaused || !notificationIsActive) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(NOTIFY_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
                } else {
                    startForeground(NOTIFY_ID, notification)
                }
                notificationIsActive = true
            } else {
                if (notificationIsActive) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    notificationIsActive = false
                } else {
                    manager?.cancel(NOTIFY_ID)
                }
            }
        } catch (t: Throwable) {
            Log.w(tag, "Foreground state update failed: ${t.message}", t)
            try {
                manager?.notify(NOTIFY_ID, notification)
            } catch (notifyErr: Throwable) {
                Log.w(tag, "Fallback notification notify failed", notifyErr)
            }
        }
    }

    private fun toastOnUi(messageId: Int) {
        handler?.post {
            showAppToast(this, messageId)
        }
    }

    private var lastPushedLiveTitle: String? = null
    private var lastPushedStationUuid: String? = null

    private val coverArtPrefListener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == CoverArtLookupService.PREF_COVER_ART_PROVIDER) {
            try {
                val provider = CoverArtProvider.fromPrefValue(
                    prefs.getString(CoverArtLookupService.PREF_COVER_ART_PROVIDER, CoverArtProvider.OFF.prefValue)
                )
                handler?.post {
                    try {
                        if (provider == CoverArtProvider.OFF) {
                            clearTrackCoverArt()
                            if (liveInfo.artUrl.isNotEmpty()) {
                                liveInfo = liveInfo.copy(artUrl = "")
                                sendBroadCast(PLAYER_SERVICE_META_UPDATE)
                            }
                            updateMetadata(forceArtworkRefresh = true)
                        } else {
                            val station = itsCurrentStation
                            if (station != null && radioPlayer?.isPlaying() == true &&
                                (liveInfo.streamArtUrl.isNotBlank() || liveInfo.hasArtistAndTrack() || liveInfo.hasArtistAndAlbum())
                            ) {
                                clearTrackCoverArt()
                                if (liveInfo.artUrl.isNotEmpty()) {
                                    liveInfo = liveInfo.copy(artUrl = "")
                                    sendBroadCast(PLAYER_SERVICE_META_UPDATE)
                                }
                                fetchTrackCoverArtIfEnabled(station, liveInfo)
                            }
                        }
                    } catch (t: Throwable) {
                        Log.w(CoverArtLookupService.TAG, "[PlayerService] coverArtPrefListener UI update failed", t)
                    }
                }
            } catch (t: Throwable) {
                Log.w(CoverArtLookupService.TAG, "[PlayerService] coverArtPrefListener failed", t)
            }
        } else if (key == Utils.PREF_LOAD_ICONS) {
            try {
                // Keep cached load_icons flag synchronized before refreshing metadata
                Utils.shouldLoadIcons(this@PlayerService)
                handler?.post {
                    try {
                        currentStationBitmap = null
                        currentStationArtworkBytes = null
                        updateMetadata(forceArtworkRefresh = true)
                    } catch (t: Throwable) {
                        Log.w(tag, "Failed to refresh station artwork after load_icons change", t)
                    }
                }
            } catch (t: Throwable) {
                Log.w(tag, "load_icons preference listener failed", t)
            }
        }
    }

    private fun clearTrackCoverArt() {
        try {
            coverArtJob?.cancel()
        } catch (_: Exception) {}
        coverArtJob = null
        currentCoverArtUrl = null
        currentCoverArtBitmap = null
        currentCoverArtBytes = null
    }

    private fun getActiveArtworkBitmap(): Bitmap? {
        return try {
            val coverBmp = currentCoverArtBitmap?.takeUnless { it.isRecycled }
            val stationBmp = currentStationBitmap?.takeUnless { it.isRecycled }
            if (radioPlayer?.isPlaying() == true || isTransitioning) {
                coverBmp ?: stationBmp
            } else {
                stationBmp
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun getActiveArtworkBytes(): ByteArray? {
        return try {
            val coverBmp = currentCoverArtBitmap?.takeUnless { it.isRecycled }
            val stationBmp = currentStationBitmap?.takeUnless { it.isRecycled }
            if (radioPlayer?.isPlaying() == true || isTransitioning) {
                if (coverBmp != null) currentCoverArtBytes else if (stationBmp != null) currentStationArtworkBytes else null
            } else {
                if (stationBmp != null) currentStationArtworkBytes else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun fetchStationArtwork(station: DataRadioStation): Pair<Bitmap?, ByteArray?> {
        val bitmap = fetchStationBitmap(station)
        val bytes = Media3Utils.compressBitmapToJpeg(bitmap)
        return bitmap to bytes
    }

    private fun getActiveCoverArtUri(): Uri? {
        if (radioPlayer?.isPlaying() != true && !isTransitioning) return null
        return try {
            currentCoverArtUrl?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchTrackCoverArtIfEnabled(station: DataRadioStation, info: StreamLiveInfo) {
        val provider = try {
            CoverArtProvider.fromPrefValue(
                sharedPref?.getString(CoverArtLookupService.PREF_COVER_ART_PROVIDER, CoverArtProvider.OFF.prefValue)
            )
        } catch (_: Exception) {
            CoverArtProvider.OFF
        }
        if (provider == CoverArtProvider.OFF) return

        val rawStreamArtUrl = info.streamArtUrl.trim()
        val streamArtUrl = if (rawStreamArtUrl.isNotEmpty() && staticStreamArtTracker.isStaticStreamArtUrl(
                stationId = station.StationUuid,
                streamArtUrl = rawStreamArtUrl,
                stationIconUrl = station.IconUrl,
                artist = info.artist,
                title = info.title
            )
        ) {
            if (Utils.isDebug) {
                Log.d(
                    CoverArtLookupService.TAG,
                    "[PlayerService] Step 1 (Stream URL) skipped (station logo / static image): $rawStreamArtUrl"
                )
            }
            ""
        } else {
            rawStreamArtUrl
        }
        val hasLookupMetadata = info.hasArtistAndTrack() || info.hasArtistAndAlbum()
        if (streamArtUrl.isEmpty() && !hasLookupMetadata) {
            if (Utils.isDebug && info.title.isNotBlank()) {
                Log.d(CoverArtLookupService.TAG, "[PlayerService] Skip lookup: no stream art URL or artist/track split in '${info.title}' (station='${station.Name}')")
            }
            return
        }

        val expectedStationUuid = station.StationUuid
        val expectedTitle = info.title
        val artist = info.artist
        val track = info.track
        val album = info.album
        val stationName = station.Name
        val app = applicationContext as? AMARadioApp ?: return

        coverArtJob?.cancel()
        coverArtJob = serviceScope.launch {
            try {
                var resolvedArtUrl: String? = null
                var coverBitmap: Bitmap? = null
                var bmpElapsedMs = 0L

                // Step 1: Direct artwork URL from stream metadata (ICY StreamUrl/StreamArt or HLS artworkUri)
                if (streamArtUrl.isNotEmpty()) {
                    val bmpStartMs = System.currentTimeMillis()
                    if (Utils.isDebug) {
                        Log.d(CoverArtLookupService.TAG, "[PlayerService] Step 1 (Stream URL): downloading $streamArtUrl")
                    }
                    val streamBmp = withContext(Dispatchers.IO) { fetchCoverArtBitmap(streamArtUrl) }
                    bmpElapsedMs = System.currentTimeMillis() - bmpStartMs
                    if (streamBmp != null) {
                        resolvedArtUrl = streamArtUrl
                        coverBitmap = streamBmp
                    } else if (Utils.isDebug) {
                        Log.d(CoverArtLookupService.TAG, "[PlayerService] Step 1 (Stream URL) failed in ${bmpElapsedMs}ms, falling back to metadata lookup")
                    }
                }

                // Step 2 (Album) -> Step 3 (Artist + Title) via online lookup
                if (coverBitmap == null && hasLookupMetadata) {
                    val lookupService = app.getCoverArtLookupServiceOrNull() ?: return@launch
                    val artUrl = lookupService.lookupCoverArtUrl(
                        provider = provider,
                        rawArtist = artist,
                        rawTitle = track,
                        stationName = stationName,
                        rawAlbum = album
                    ) ?: return@launch

                    if (itsCurrentStation?.StationUuid != expectedStationUuid || liveInfo.title != expectedTitle) {
                        if (Utils.isDebug) {
                            Log.d(CoverArtLookupService.TAG, "[PlayerService] Discarded stale cover URL for '$expectedTitle' (now '${liveInfo.title}')")
                        }
                        return@launch
                    }

                    val bmpStartMs = System.currentTimeMillis()
                    if (Utils.isDebug) {
                        Log.d(CoverArtLookupService.TAG, "[PlayerService] Downloading cover bitmap: $artUrl")
                    }
                    var finalLookupUrl = artUrl
                    var lookedUpBmp = withContext(Dispatchers.IO) { fetchCoverArtBitmap(artUrl) }
                    bmpElapsedMs = System.currentTimeMillis() - bmpStartMs
                    if (lookedUpBmp == null) {
                        if (Utils.isDebug) {
                            Log.d(CoverArtLookupService.TAG, "[PlayerService] Cover bitmap download FAILED in ${bmpElapsedMs}ms: $artUrl")
                        }
                        if (provider == CoverArtProvider.AUTO) {
                            val isItunesUrl = artUrl.contains("mzstatic.com", ignoreCase = true) ||
                                artUrl.contains("apple.com", ignoreCase = true)
                            val fallbackProvider = if (isItunesUrl) {
                                CoverArtProvider.MUSICBRAINZ
                            } else {
                                CoverArtProvider.ITUNES
                            }
                            val fallbackUrl = lookupService.lookupCoverArtUrl(
                                provider = fallbackProvider,
                                rawArtist = artist,
                                rawTitle = track,
                                stationName = stationName,
                                rawAlbum = album
                            )
                            if (fallbackUrl != null && fallbackUrl != artUrl) {
                                if (itsCurrentStation?.StationUuid != expectedStationUuid || liveInfo.title != expectedTitle) {
                                    if (Utils.isDebug) {
                                        Log.d(CoverArtLookupService.TAG, "[PlayerService] Discarded stale ${fallbackProvider.name} fallback URL for '$expectedTitle' (now '${liveInfo.title}')")
                                    }
                                    return@launch
                                }
                                val fallbackStartMs = System.currentTimeMillis()
                                if (Utils.isDebug) {
                                    Log.d(CoverArtLookupService.TAG, "[PlayerService] Falling back to ${fallbackProvider.name} cover bitmap: $fallbackUrl")
                                }
                                lookedUpBmp = withContext(Dispatchers.IO) { fetchCoverArtBitmap(fallbackUrl) }
                                bmpElapsedMs = System.currentTimeMillis() - fallbackStartMs
                                if (lookedUpBmp != null) {
                                    finalLookupUrl = fallbackUrl
                                } else if (Utils.isDebug) {
                                    Log.d(CoverArtLookupService.TAG, "[PlayerService] ${fallbackProvider.name} fallback bitmap download FAILED in ${bmpElapsedMs}ms: $fallbackUrl")
                                }
                            }
                        }
                        if (lookedUpBmp == null) {
                            return@launch
                        }
                    }
                    resolvedArtUrl = finalLookupUrl
                    coverBitmap = lookedUpBmp
                }

                val finalArtUrl = resolvedArtUrl ?: return@launch
                val finalBitmap = coverBitmap?.takeUnless { it.isRecycled } ?: return@launch

                if (itsCurrentStation?.StationUuid != expectedStationUuid || liveInfo.title != expectedTitle) {
                    if (Utils.isDebug) {
                        Log.d(CoverArtLookupService.TAG, "[PlayerService] Discarded stale cover bitmap for '$expectedTitle' (now '${liveInfo.title}')")
                    }
                    return@launch
                }

                val (savedArtUrl, coverArtBytes) = withContext(Dispatchers.IO) {
                    val saved = trackHistoryRepository?.coverStorage?.saveCoverBitmap(finalArtUrl, finalBitmap)
                    val jpegBytes = Media3Utils.compressBitmapToJpeg(finalBitmap)
                    saved to jpegBytes
                }
                val persistedArtUrl = savedArtUrl ?: finalArtUrl

                currentCoverArtUrl = finalArtUrl
                currentCoverArtBitmap = finalBitmap
                currentCoverArtBytes = coverArtBytes
                liveInfo = liveInfo.copy(artUrl = persistedArtUrl)
                trackHistoryRepository?.setTrackArtUrlForMatchingLatest(expectedStationUuid, expectedTitle, persistedArtUrl)
                sendBroadCast(PLAYER_SERVICE_META_UPDATE)
                updateMetadata(station, expectedTitle, forceArtworkRefresh = true)
                if (Utils.isDebug) {
                    Log.d(
                        CoverArtLookupService.TAG,
                        "[PlayerService] Cover applied in ${bmpElapsedMs}ms (${finalBitmap.width}x${finalBitmap.height}) for '$expectedTitle' -> $persistedArtUrl"
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(CoverArtLookupService.TAG, "[PlayerService] Cover art job failed for '$expectedTitle': ${t.message}", t)
            }
        }
    }

    private suspend fun fetchCoverArtBitmap(artUrl: String): Bitmap? {
        return try {
            val localFile = trackHistoryRepository?.coverStorage?.findCachedFile(artUrl)
            if (localFile != null) {
                val cachedRequest = ImageRequest.Builder(this)
                    .data(localFile)
                    .size(512, 512)
                    .allowHardware(false)
                    .build()
                val cachedResult = imageLoader.execute(cachedRequest)
                if (cachedResult is SuccessResult) {
                    val cachedBmp = (cachedResult.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
                        ?: cachedResult.drawable.toBitmap(512, 512, Bitmap.Config.ARGB_8888)
                    return cachedBmp.takeUnless { it.isRecycled }
                } else {
                    try { localFile.delete() } catch (_: Exception) {}
                }
            }
            val request = ImageRequest.Builder(this)
                .data(artUrl)
                .size(512, 512)
                .allowHardware(false)
                .build()
            val result = imageLoader.execute(request)
            if (result is SuccessResult) {
                val bmp = (result.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
                    ?: result.drawable.toBitmap(512, 512, Bitmap.Config.ARGB_8888)
                bmp.takeUnless { it.isRecycled }
            } else {
                null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (Utils.isDebug) {
                Log.d(CoverArtLookupService.TAG, "[PlayerService] fetchCoverArtBitmap failed for $artUrl: ${t.message}")
            }
            null
        }
    }

    private fun updateMetadata(
        station: DataRadioStation,
        liveTitle: String,
        forceArtworkRefresh: Boolean = false
    ) {
        val stationUuid = station.StationUuid
        val stationChanged = (stationUuid != lastPushedStationUuid)

        if (!forceArtworkRefresh && !stationChanged && liveTitle == lastPushedLiveTitle && currentStationBitmap != null) {
            return
        }

        serviceScope.launch {
            try {
                if (stationChanged) {
                    currentStationBitmap = null
                    currentStationArtworkBytes = null
                }

                val existingBitmap = currentStationBitmap?.takeUnless { it.isRecycled }
                val existingBytes = if (existingBitmap != null) currentStationArtworkBytes else null
                val (stationBitmap, stationBytes) = if (existingBitmap != null && existingBytes != null) {
                    existingBitmap to existingBytes
                } else {
                    withContext(Dispatchers.IO) { fetchStationArtwork(station) }
                }

                if (itsCurrentStation?.StationUuid == stationUuid) {
                    currentStationBitmap = stationBitmap
                    currentStationArtworkBytes = stationBytes
                    lastPushedLiveTitle = liveTitle
                    lastPushedStationUuid = stationUuid

                    val activeBitmap = getActiveArtworkBitmap() ?: stationBitmap
                    val activeArtworkBytes = getActiveArtworkBytes() ?: stationBytes
                    val metadata = Media3Utils.buildMetadata(
                        station,
                        liveTitle,
                        activeBitmap,
                        coverArtUri = getActiveCoverArtUri(),
                        artworkData = activeArtworkBytes
                    )

                    radioPlayer?.player?.let { player ->
                        if (radioPlayer?.isLocal == true) {
                            try {
                                player.playlistMetadata = metadata
                                val itemIndex = player.currentMediaItemIndex.coerceAtLeast(0)
                                if (player.mediaItemCount > itemIndex) {
                                    val currentItem = player.getMediaItemAt(itemIndex)
                                    if (currentItem.mediaMetadata != metadata) {
                                        val updatedItem = currentItem.buildUpon()
                                            .setMediaMetadata(metadata)
                                            .build()
                                        player.replaceMediaItem(itemIndex, updatedItem)
                                    }
                                }
                            } catch (e: Exception) {
                                if (Utils.isDebug) {
                                    Log.w("METADATA_SYNC", "Player metadata update skipped: ${e.message}")
                                }
                            }
                        }
                    }

                    syncMediaSessionButtonPreferences()
                    val notifPlayState = when {
                        radioPlayer?.playState == PlayState.PrePlaying -> PlayState.PrePlaying
                        radioPlayer?.isPlaying() == true -> PlayState.Playing
                        else -> PlayState.Paused
                    }
                    updateNotification(notifPlayState, force = forceArtworkRefresh)

                    if (Utils.isDebug) {
                        Log.d("METADATA_SYNC", "Metadata synced. Station: ${station.Name}, Title: $liveTitle, CoverArt: ${currentCoverArtUrl != null}")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w("METADATA_SYNC", "updateMetadata failed: ${t.message}", t)
            }
        }
    }

    private suspend fun fetchStationBitmap(station: DataRadioStation): Bitmap? {
        val allowRemoteIcons = Utils.shouldLoadIcons(this)
        val iconFile = try {
            val iconDir = File(filesDir, "station_icons").apply { if (!exists()) mkdirs() }
            File(iconDir, "${station.StationUuid}.jpg")
        } catch (_: Throwable) {
            null
        }

        // 1. CHECK: If IconUrl is a local file, prioritize it (never requires network)
        if (station.IconUrl.startsWith("file:/")) {
            try {
                // Strip query parameters (?t=...) for File matching
                val cleanPath = Uri.parse(station.IconUrl).path ?: ""
                val localFile = File(cleanPath)
                if (localFile.exists()) {
                    val request = ImageRequest.Builder(this)
                        .data(localFile)
                        .size(320, 320)
                        .allowHardware(false)
                        .build()
                    val result = imageLoader.execute(request)
                    if (result is SuccessResult) {
                        val bitmap = (result.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
                            ?.takeUnless { it.isRecycled }
                        if (bitmap != null) return bitmap
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {}
        }

        if (allowRemoteIcons) {
            // 2. STRIKT: Im UUID-basierten Cache nachsehen (den die Liste befüllt)
            if (iconFile != null && iconFile.exists()) {
                try {
                    val request = ImageRequest.Builder(this)
                        .data(iconFile)
                        .size(320, 320)
                        .allowHardware(false)
                        .build()
                    val result = imageLoader.execute(request)
                    if (result is SuccessResult) {
                        val bitmap = (result.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
                            ?.takeUnless { it.isRecycled }
                        if (bitmap != null) return bitmap
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {}
            }

            // 3. STRIKT: Über URL laden (falls vorhanden)
            if (Utils.isRemoteIconUrl(station.IconUrl)) {
                try {
                    val request = ImageRequest.Builder(this)
                        .data(station.IconUrl)
                        .size(320, 320)
                        .allowHardware(false)
                        .build()
                    val result = imageLoader.execute(request)
                    if (result is SuccessResult) {
                        val bitmap = result.drawable.toBitmap(320, 320, Bitmap.Config.ARGB_8888)
                        if (!bitmap.isRecycled) {
                            if (iconFile != null) saveBitmapToFile(bitmap, iconFile)
                            return bitmap
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {}
            }
        }

        // 4. FALLBACK: Platzhalter generieren (und nur speichern, wenn Remote-Logos aktiv sind)
        return try {
            val placeholder = StationPlaceholderUtils.createPlaceholderBitmap(station.Name, station.StationUuid)
            if (allowRemoteIcons && iconFile != null) saveBitmapToFile(placeholder, iconFile)
            placeholder
        } catch (t: Throwable) {
            if (Utils.isDebug) Log.w(tag, "Placeholder bitmap creation failed", t)
            null
        }
    }

    private fun saveBitmapToFile(bitmap: Bitmap, file: File) {
        if (bitmap.isRecycled) return
        var whiteBitmap: Bitmap? = null
        try {
            whiteBitmap = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(whiteBitmap)
            canvas.drawColor(android.graphics.Color.WHITE)
            canvas.drawBitmap(bitmap, 0f, 0f, null)
            FileOutputStream(file).use { out ->
                whiteBitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
        } catch (t: Throwable) {
            if (Utils.isDebug) {
                Log.e(tag, "Save bitmap failed", t)
            }
        } finally {
            try { whiteBitmap?.recycle() } catch (_: Exception) {}
        }
    }

    private fun updateMetadata(forceArtworkRefresh: Boolean = false) {
        val station = itsCurrentStation ?: return
        // STRICT: Clear title on pause/stop. Show ONLY when active (Playing or Buffering).
        val currentTitle = if (radioPlayer?.isPlaying() == true || isTransitioning) liveInfo.title else ""
        updateMetadata(station, currentTitle, forceArtworkRefresh)
    }

    private fun getDisplaySubtitle(): String {
        // NO fallbacks (no tags, no country).
        return if (radioPlayer?.isPlaying() == true || isTransitioning) liveInfo.title else ""
    }

    private fun updateNotification(playState: PlayState, force: Boolean = false) {
        val station = itsCurrentStation
        val logicalState = if (pauseReason == PauseReason.USER) PlayState.Paused else playState
        
        val now = System.currentTimeMillis()
        val isTransition = logicalState == PlayState.PrePlaying || logicalState == PlayState.Idle || isTransitioning
        val currentStationUuid = station?.StationUuid
        val currentSubtitle = getDisplaySubtitle()
        val currentCoverUrl = if (radioPlayer?.isPlaying() == true || isTransitioning) currentCoverArtUrl else null
        
        // CRITICAL FIX: Always allow state, station, subtitle, or cover art changes to pass the throttle.
        // Only throttle frequent identical updates (like repeated buffering/playing ticks).
        val contentChanged =
            logicalState != lastNotifiedState ||
            currentStationUuid != lastNotifiedStationUuid ||
            currentSubtitle != lastNotifiedSubtitle ||
            currentCoverUrl != lastNotifiedCoverArtUrl
        if (!force && !contentChanged && !isTransition && logicalState != PlayState.Error && (now - lastNotificationUpdateTime < NOTIFICATION_THROTTLE_MS)) {
            return
        }
        lastNotificationUpdateTime = now
        lastNotifiedState = logicalState
        lastNotifiedStationUuid = currentStationUuid
        lastNotifiedSubtitle = currentSubtitle
        lastNotifiedCoverArtUrl = currentCoverUrl

        handler?.post {
            try {
                // Force a refresh of the MediaSession state for system UI (Lockscreen/Quick Settings)
                syncMediaSessionButtonPreferences()

                when (logicalState) {
                    PlayState.Idle -> {
                        // Only remove notification if logically stopped or user paused without activity.
                        // Keep it during station-to-station transitions.
                        if (pauseReason != PauseReason.USER && radioPlayer?.isPlaying() != true && !isTransitioning) {
                            NotificationManagerCompat.from(this).cancel(NOTIFY_ID)
                            notificationIsActive = false
                        }
                    }
                    PlayState.PrePlaying -> {
                        // Only show "Connecting" ticker, keep subtitle clean or show title if already parsed
                        val subtitle = getDisplaySubtitle()
                        sendMessage(station?.Name ?: "", subtitle, resources.getString(R.string.notify_pre_play), logicalState)
                    }
                    PlayState.Playing -> {
                        val subtitle = getDisplaySubtitle()
                        sendMessage(station?.Name ?: "", subtitle, subtitle, logicalState)
                    }
                    PlayState.Paused -> {
                        val subtitle = getDisplaySubtitle()
                        sendMessage(station?.Name ?: "", subtitle, station?.Name ?: "", logicalState)
                    }
                    PlayState.Error -> {
                        if (pauseReason != PauseReason.USER) {
                            val errorRes = if (lastErrorFromPlayer != -1) lastErrorFromPlayer else R.string.error_station_load
                            val errorText = try { resources.getString(errorRes) } catch (_: Throwable) { resources.getString(R.string.error_station_load) }
                            sendMessage(station?.Name ?: "", errorText, station?.Name ?: "", logicalState)
                        }
                    }
                }

                // Minimal Fix: Am Ende des MediaSession Updates die Notification löschen, wenn das Setting aktiv ist
                val removeOnStop = try {
                    sharedPref?.getBoolean("settings_remove_notification_on_stop", false) ?: false
                } catch (t: Throwable) {
                    Log.w(tag, "Failed to read settings_remove_notification_on_stop", t)
                    false
                }
                if (removeOnStop && logicalState != PlayState.PrePlaying && logicalState != PlayState.Playing && radioPlayer?.isPlaying() != true && !isTransitioning) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    NotificationManagerCompat.from(this@PlayerService).cancel(NOTIFY_ID)
                    notificationIsActive = false
                }
            } catch (t: Throwable) {
                Log.w(tag, "updateNotification UI dispatch failed", t)
            }
        }
    }

    private fun isAutoResumeAudioFocusEnabled(): Boolean {
        return try {
            val removeOnStop = sharedPref?.getBoolean("settings_remove_notification_on_stop", false) ?: false
            if (removeOnStop) return false
            sharedPref?.getBoolean("settings_auto_resume_audio_focus", true) ?: true
        } catch (t: Throwable) {
            Log.w(tag, "Failed to read audio focus auto-resume preferences", t)
            true
        }
    }

    fun warnAboutMeteredConnection(playerType: PlayerType) {
        try {
            stopMeteredConnectionListener()
            pause(PauseReason.METERED_CONNECTION)
            handler?.post {
                try {
                    toneGenerator = ToneGenerator(AudioManager.STREAM_MUSIC, 100)
                    toneGenerator?.startTone(ToneGenerator.TONE_SUP_RADIO_NOTAVAIL, AUDIO_WARNING_DURATION)
                } catch (t: Throwable) {
                    Log.e(tag, "Error playing metered connection warning tone", t)
                }
            }
            val runnable = Runnable {
                try {
                    toneGenerator?.stopTone()
                    toneGenerator?.release()
                } catch (t: Throwable) {
                    Log.w(tag, "Failed to stop/release warning ToneGenerator", t)
                }
                toneGenerator = null
                toneGeneratorStopRunnable = null
            }
            toneGeneratorStopRunnable = runnable
            handler?.postDelayed(runnable, AUDIO_WARNING_DURATION.toLong())
            val broadcast = Intent(PLAYER_SERVICE_METERED_CONNECTION).apply { putExtra(PLAYER_SERVICE_METERED_CONNECTION_PLAYER_TYPE, playerType as Parcelable) }
            AppEventManager.sendEvent(broadcast)
            updateNotification(PlayState.Paused)
        } catch (t: Throwable) {
            Log.e(tag, "Error in warnAboutMeteredConnection", t)
        }
    }

    private fun forceStopAudioWarning() {
        try {
            toneGeneratorStopRunnable?.let { runnable ->
                handler?.removeCallbacks(runnable)
                toneGeneratorStopRunnable = null
            }
            toneGenerator?.let { tg ->
                handler?.post {
                    try {
                        tg.stopTone()
                        tg.release()
                    } catch (t: Throwable) {
                        Log.w(tag, "Failed to force-stop warning ToneGenerator", t)
                    }
                }
                toneGenerator = null
            }
        } catch (t: Throwable) {
            Log.e(tag, "Error in forceStopAudioWarning", t)
        }
    }

    private fun startMeteredConnectionListener() {
        try {
            if (sharedPref?.getBoolean(METERED_CONNECTION_WARNING_KEY, false) == true) {
                connectivityChecker.startListening(this, connectivityCallback)
            }
        } catch (t: Throwable) {
            Log.w(tag, "Failed to start metered connection listener", t)
        }
    }

    private fun stopMeteredConnectionListener() { connectivityChecker.stopListening(this) }

    override fun onStationTransitionStarting() {
        isTransitioning = true
        // Force an immediate state update to "BUFFERING" for MediaSession
        handler?.post {
            if (mediaSession != null) {
                // This will trigger getPlaybackState override in ForwardingPlayer
                updateNotification(PlayState.PrePlaying)
            }
        }
    }

    private fun openAudioEffectControlSessionIfNeeded(audioSessionId: Int) {
        if (audioSessionId <= 0 || openedAudioEffectSessionId == audioSessionId) return
        if (openedAudioEffectSessionId > 0) {
            closeAudioEffectControlSession()
        }
        try {
            val i = Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, audioSessionId)
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    putExtra("android.intent.extra.ATTRIBUTION_TAG", "player_service")
                }
            }
            sendBroadcast(i)
            openedAudioEffectSessionId = audioSessionId
        } catch (t: Throwable) {
            Log.w(tag, "Failed to broadcast OPEN_AUDIO_EFFECT_CONTROL_SESSION", t)
        }
    }

    private fun closeAudioEffectControlSession() {
        val sessionId = openedAudioEffectSessionId
        if (sessionId <= 0) return
        openedAudioEffectSessionId = 0
        try {
            val i = Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    putExtra("android.intent.extra.ATTRIBUTION_TAG", "player_service")
                }
            }
            sendBroadcast(i)
        } catch (t: Throwable) {
            Log.w(tag, "Failed to broadcast CLOSE_AUDIO_EFFECT_CONTROL_SESSION", t)
        }
    }

    override fun onAudioSessionIdChanged(audioSessionId: Int) {
        if (audioSessionId > 0 && radioPlayer?.isLocal == true &&
            (isTransitioning || radioPlayer?.isPlaying() == true)
        ) {
            openAudioEffectControlSessionIfNeeded(audioSessionId)
            val app = applicationContext as? AMARadioApp
            try {
                app?.inAppEqualizerManager?.onPlaybackSessionActive(
                    audioSessionId,
                    itsCurrentStation?.StationUuid
                )
            } catch (t: Throwable) {
                Log.w(tag, "Failed to rebind EQ session on audioSessionId change", t)
            }
            try {
                app?.dynamicRangeCompressorManager?.onAudioSessionIdChanged(audioSessionId)
            } catch (t: Throwable) {
                Log.w(tag, "Failed to rebind DRC session on audioSessionId change", t)
            }
        }
    }

    override fun onStateChanged(status: PlayState, audioSessionId: Int) {
        try {
            if (status == PlayState.Playing || status == PlayState.Paused || status == PlayState.Error) {
                // Only end transition once we are truly in a stable state
                isTransitioning = false
            }

            // IMPORTANT: Sync system metadata. Force refresh on Playing so cached title/cover art
            // that arrived during PrePlaying/transition is guaranteed to reach MediaSession & Notification.
            updateMetadata(forceArtworkRefresh = (status == PlayState.Playing))

            if (status == PlayState.Idle && pauseReason == PauseReason.USER) {
                currentPlayStateForShake = PlayState.Paused
                handler?.post { updateBackgroundShakeDetector() }
                if (!isTransitioning) {
                    closeAudioEffectControlSession()
                    val app = applicationContext as? AMARadioApp
                    try {
                        app?.inAppEqualizerManager?.releaseSession()
                    } catch (t: Throwable) {
                        Log.w(tag, "Failed to release EQ session on user pause", t)
                    }
                    try {
                        app?.dynamicRangeCompressorManager?.releaseSession()
                    } catch (t: Throwable) {
                        Log.w(tag, "Failed to release DRC session on user pause", t)
                    }
                }
                // Keep the notification in Paused state even if engine stops
                updateNotification(PlayState.Paused)
                return
            }
            currentPlayStateForShake = status
            handler?.post { updateBackgroundShakeDetector() }
            if (Utils.isDebug) {
                Log.d(tag, "onStateChanged: state=$status, audioSessionId=$audioSessionId")
            }
            if (status != PlayState.Error) {
                lastErrorFromPlayer = -1
            }
            if (status != PlayState.PrePlaying) {
                lastWarningFromPlayer = -1
            }
            if (status == PlayState.Playing) {
                if (isAlarmWatchdogArmedForCurrentGeneration()) {
                    disarmAlarmWatchdog(stopTone = false)
                }
                if (lastPlayStartTime <= 0) {
                    lastPlayStartTime = android.os.SystemClock.elapsedRealtime()
                }
                if (audioSessionId > 0) {
                    openAudioEffectControlSessionIfNeeded(audioSessionId)
                    val app = applicationContext as? AMARadioApp
                    try {
                        app?.inAppEqualizerManager?.onPlaybackSessionActive(
                            audioSessionId,
                            itsCurrentStation?.StationUuid
                        )
                    } catch (t: Throwable) {
                        Log.w(tag, "Failed to activate EQ session", t)
                    }
                    try {
                        app?.dynamicRangeCompressorManager?.onPlaybackSessionActive(
                            audioSessionId,
                            itsCurrentStation?.StationUuid
                        )
                    } catch (t: Throwable) {
                        Log.w(tag, "Failed to activate DRC session", t)
                    }
                }
            } else if (status == PlayState.PrePlaying) {
                // Open the system AudioEffect session and arm EQ/DRC early while buffering so
                // DSPs/limiters attach BEFORE the first audio frame plays (prevents startup pops).
                if (audioSessionId > 0) {
                    openAudioEffectControlSessionIfNeeded(audioSessionId)
                    val app = applicationContext as? AMARadioApp
                    try {
                        app?.inAppEqualizerManager?.onPlaybackSessionActive(
                            audioSessionId,
                            itsCurrentStation?.StationUuid
                        )
                    } catch (t: Throwable) {
                        Log.w(tag, "Failed to arm EQ session during PrePlaying", t)
                    }
                    try {
                        app?.dynamicRangeCompressorManager?.onPlaybackSessionActive(
                            audioSessionId,
                            itsCurrentStation?.StationUuid
                        )
                    } catch (t: Throwable) {
                        Log.w(tag, "Failed to arm DRC session during PrePlaying", t)
                    }
                }
            } else if (!isTransitioning) {
                // Only close AudioEffect / EQ / DRC sessions on real pause/stop/error, NOT during
                // station transitions where ExoPlayer briefly enters Idle before the next stream.
                closeAudioEffectControlSession()
                if (status == PlayState.Paused || status == PlayState.Idle || status == PlayState.Error) {
                    val app = applicationContext as? AMARadioApp
                    try {
                        app?.inAppEqualizerManager?.releaseSession()
                    } catch (t: Throwable) {
                        Log.w(tag, "Failed to release EQ session", t)
                    }
                    try {
                        app?.dynamicRangeCompressorManager?.releaseSession()
                    } catch (t: Throwable) {
                        Log.w(tag, "Failed to release DRC session", t)
                    }
                }
            }
            if (status == PlayState.Error && isAlarmWatchdogArmedForCurrentGeneration()) {
                handler?.post {
                    if (isAlarmWatchdogArmedForCurrentGeneration()) {
                        triggerAlarmFallbackTone(reason = "state_error")
                    }
                }
            }
            if ((status != PlayState.Paused) && (status != PlayState.Idle)) startMeteredConnectionListener() else stopMeteredConnectionListener()
            updateNotification(status)
            val intent = Intent(PLAYER_SERVICE_STATE_CHANGE).apply { putExtra(PLAYER_SERVICE_STATE_EXTRA_KEY, status as Parcelable) }
            AppEventManager.sendEvent(intent)

            // Widget Update: Erkennt jetzt auch das Puffern (PrePlaying) als "Aktiv"
            val isWidgetPlaying = (status == PlayState.Playing || status == PlayState.PrePlaying)
            try {
                WidgetUpdateHelper.updateAllWidgets(this, itsCurrentStation, isWidgetPlaying, getCurrentTrackInfo())
            } catch (t: Throwable) {
                Log.w(tag, "Widget update failed in onStateChanged", t)
            }
        } catch (t: Throwable) {
            Log.e(tag, "onStateChanged($status) failed", t)
        }
    }

    override fun onPlayerWarning(messageId: Int) {
        lastWarningFromPlayer = messageId
        if (Utils.isDebug) {
            val warningText = try { resources.getString(messageId) } catch (_: Throwable) { "resId=$messageId" }
            Log.w(tag, "Player warning: $warningText")
        }
        handler?.post {
            try {
                val intent = Intent(PLAYER_SERVICE_STATE_CHANGE).apply {
                    putExtra(PLAYER_SERVICE_STATE_EXTRA_KEY, (radioPlayer?.playState ?: PlayState.PrePlaying) as Parcelable)
                }
                AppEventManager.sendEvent(intent)
            } catch (t: Throwable) {
                Log.w(tag, "Failed to dispatch onPlayerWarning event", t)
            }
        }
    }

    override fun onPlayerError(messageId: Int) {
        isTransitioning = false
        lastErrorFromPlayer = messageId
        lastWarningFromPlayer = -1
        handler?.post {
            try {
                toastOnUi(messageId)
                updateNotification(PlayState.Error)
                val intent = Intent(PLAYER_SERVICE_STATE_CHANGE).apply {
                    putExtra(PLAYER_SERVICE_STATE_EXTRA_KEY, PlayState.Error as Parcelable)
                }
                AppEventManager.sendEvent(intent)
                if (isAlarmWatchdogArmedForCurrentGeneration()) {
                    triggerAlarmFallbackTone(reason = "player_error:$messageId")
                }
            } catch (t: Throwable) {
                Log.w(tag, "Failed to dispatch onPlayerError update", t)
            }
        }
    }

    override fun onPlayerCreated(player: Player) {
        currentForwardingPlayer = object : ForwardingPlayer(player) {
            override fun play() { this@PlayerService.resume() }
            override fun pause() { this@PlayerService.pause(PauseReason.USER) }
            override fun stop() { this@PlayerService.stop() }
            override fun seekToNext() { this@PlayerService.next() }
            override fun seekToPrevious() { this@PlayerService.previous() }
            override fun seekToNextMediaItem() { this@PlayerService.next() }
            override fun seekToPreviousMediaItem() { this@PlayerService.previous() }
            override fun hasNextMediaItem(): Boolean = true
            override fun hasPreviousMediaItem(): Boolean = true
            override fun prepare() {
                // Block automated prepare from system if logically paused by user
                if (pauseReason != PauseReason.USER) {
                    this@PlayerService.resume()
                }
            }

            override fun setPlayWhenReady(playWhenReady: Boolean) {
                if (playWhenReady) {
                    // Force a full restart for Live Radio instead of simple resume
                    this@PlayerService.resume()
                } else {
                    this@PlayerService.pause(PauseReason.USER)
                }
            }

            override fun getPlaybackState(): Int {
                if (isTransitioning) return STATE_BUFFERING

                val baseState = super.getPlaybackState()
                // If we have a station loaded, we should appear as READY to the system 
                // so the Play/Pause buttons work reliably and don't disappear.
                if (itsCurrentStation != null && baseState != STATE_ENDED) {
                    return STATE_READY
                }
                return baseState
            }

            override fun getPlaylistMetadata(): MediaMetadata {
                return try {
                    val station = itsCurrentStation ?: return MediaMetadata.EMPTY
                    if (radioPlayer?.isLocal == false) {
                        val liveTitle = liveInfo.title.ifEmpty { station.Name }
                        return Media3Utils.buildMetadata(station, liveTitle, getActiveArtworkBitmap(), coverArtUri = getActiveCoverArtUri(), artworkData = getActiveArtworkBytes())
                    }
                    val realMetadata = super.getPlaylistMetadata()

                    // FORCE: If type is Radio Station (21) or title is missing, sanitize it to MUSIC (1).
                    if (realMetadata.title == null || realMetadata.mediaType == MediaMetadata.MEDIA_TYPE_RADIO_STATION) {
                        val liveTitle = liveInfo.title.ifEmpty { station.Name }
                        return Media3Utils.buildMetadata(station, liveTitle, getActiveArtworkBitmap(), coverArtUri = getActiveCoverArtUri(), artworkData = getActiveArtworkBytes())
                    }
                    realMetadata
                } catch (t: Throwable) {
                    Log.w(tag, "ForwardingPlayer.getPlaylistMetadata failed", t)
                    MediaMetadata.EMPTY
                }
            }

            override fun getMediaMetadata(): MediaMetadata {
                return try {
                    val station = itsCurrentStation ?: return MediaMetadata.EMPTY
                    val expectedSubtitle = getDisplaySubtitle()
                    if (radioPlayer?.isLocal == false) {
                        val liveTitle = expectedSubtitle.ifEmpty { station.Name }
                        return Media3Utils.buildMetadata(station, liveTitle, getActiveArtworkBitmap(), coverArtUri = getActiveCoverArtUri(), artworkData = getActiveArtworkBytes())
                    }
                    val realMetadata = super.getMediaMetadata()
                    val subtitleOutOfSync = expectedSubtitle.isNotEmpty() && realMetadata.artist?.toString() != expectedSubtitle
                    val artworkOutOfSync = (radioPlayer?.isPlaying() == true || isTransitioning) &&
                        currentCoverArtBitmap != null && realMetadata.artworkData == null

                    // FORCE: If transition is active or metadata is incomplete/out of sync, use our verified builder.
                    if (isTransitioning || subtitleOutOfSync || artworkOutOfSync || realMetadata.title == null || (realMetadata.artworkUri == null && realMetadata.artworkData == null) || realMetadata.mediaType == MediaMetadata.MEDIA_TYPE_RADIO_STATION) {
                        val liveTitle = expectedSubtitle.ifEmpty { station.Name }
                        return Media3Utils.buildMetadata(station, liveTitle, getActiveArtworkBitmap(), coverArtUri = getActiveCoverArtUri(), artworkData = getActiveArtworkBytes())
                    }
                    realMetadata
                } catch (t: Throwable) {
                    Log.w(tag, "ForwardingPlayer.getMediaMetadata failed", t)
                    MediaMetadata.EMPTY
                }
            }

            override fun getPlayWhenReady(): Boolean {
                // If we are logically paused, we MUST report false to show the Play button.
                if (pauseReason != PauseReason.NONE) return false
                return super.getPlayWhenReady()
            }

            override fun getCurrentMediaItem(): androidx.media3.common.MediaItem? {
                return try {
                    val station = itsCurrentStation
                    if (radioPlayer?.isLocal == false && station != null) {
                        val streamUrl = (if (!station.playableUrl.isNullOrEmpty()) station.playableUrl else station.StreamUrl) ?: ""
                        val liveTitle = getDisplaySubtitle().ifEmpty { station.Name }
                        val metadata = Media3Utils.buildMetadata(station, liveTitle, getActiveArtworkBitmap(), coverArtUri = getActiveCoverArtUri(), artworkData = getActiveArtworkBytes())
                        return Media3Utils.buildLiveMediaItem(
                            android.net.Uri.parse(streamUrl),
                            metadata,
                            station.StationUuid
                        )
                    }
                    val realItem = super.getCurrentMediaItem()
                    // Force a valid item during transitions or if the engine reports null
                    if ((realItem == null || isTransitioning) && station != null) {
                        val streamUrl = (if (!station.playableUrl.isNullOrEmpty()) station.playableUrl else station.StreamUrl) ?: ""

                        val liveTitle = getDisplaySubtitle().ifEmpty { station.Name }
                        val metadata = Media3Utils.buildMetadata(station, liveTitle, getActiveArtworkBitmap(), coverArtUri = getActiveCoverArtUri(), artworkData = getActiveArtworkBytes())

                        return Media3Utils.buildLiveMediaItem(
                            android.net.Uri.parse(streamUrl),
                            metadata,
                            station.StationUuid
                        )
                    }
                    realItem
                } catch (t: Throwable) {
                    Log.w(tag, "ForwardingPlayer.getCurrentMediaItem failed", t)
                    null
                }
            }

            override fun getApplicationLooper(): Looper {
                return Looper.getMainLooper()
            }

            override fun getCurrentPosition(): Long {
                // Return 0L for live streams so Media3 doesn't flood Bluetooth/System with redundant PlaybackState updates every 3 seconds
                return 0L
            }

            override fun isCurrentMediaItemLive(): Boolean = true
            override fun isCurrentMediaItemDynamic(): Boolean = true
            override fun getDuration(): Long = C.TIME_UNSET

            override fun getBufferedPosition(): Long {
                val pos = super.getBufferedPosition()
                return if (pos < 0) 0L else pos
            }

            override fun getAvailableCommands(): Player.Commands {
                return super.getAvailableCommands().buildUpon()
                    .add(Player.COMMAND_PLAY_PAUSE)
                    .add(Player.COMMAND_STOP)
                    .add(Player.COMMAND_SEEK_TO_NEXT)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                    .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .add(Player.COMMAND_GET_CURRENT_MEDIA_ITEM)
                    .add(Player.COMMAND_GET_TIMELINE)
                    .add(Player.COMMAND_PREPARE)
                    .build()
            }

            override fun isCommandAvailable(command: Int): Boolean {
                return when (command) {
                    Player.COMMAND_SEEK_TO_NEXT,
                    Player.COMMAND_SEEK_TO_PREVIOUS,
                    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                    Player.COMMAND_STOP,
                    Player.COMMAND_PLAY_PAUSE -> true
                    else -> super.isCommandAvailable(command)
                }
            }
        }

        // Notify the MediaSession about the player change (especially for CastPlayer)
        try {
            currentForwardingPlayer?.let { mediaSession?.setPlayer(it) }
        } catch (t: Throwable) {
            Log.e(tag, "Failed to update MediaSession player", t)
        }
    }

    override fun onBufferedTimeUpdate(bufferedMs: Long) {}
    override fun foundShoutcastStream(bitrate: ShoutcastInfo?, isHls: Boolean) {
        this.streamInfo = bitrate; this.isHls = isHls
        sendBroadCast(PLAYER_SERVICE_META_UPDATE)
    }
    override fun foundLiveStreamInfo(liveInfo: StreamLiveInfo) {
        try {
            val oldTitle = this.liveInfo.title
            val existingArtUrl = this.liveInfo.artUrl.ifEmpty { currentCoverArtUrl.orEmpty() }
            this.liveInfo = if (oldTitle == liveInfo.title && liveInfo.artUrl.isEmpty() && existingArtUrl.isNotEmpty()) {
                liveInfo.copy(artUrl = existingArtUrl)
            } else {
                liveInfo
            }

            if (oldTitle != this.liveInfo.title) {
                if (Utils.isDebug) {
                    Log.d(tag, "New metadata received: ${liveInfo.title}")
                }
                clearTrackCoverArt()
                sendBroadCast(PLAYER_SERVICE_META_UPDATE)
                updateMetadata()

                val currentTime = Calendar.getInstance().time
                val capturedLiveInfo = this.liveInfo
                val capturedStation = itsCurrentStation
                trackHistoryRepository?.getLastInsertedHistoryItem { entry, dao ->
                    try {
                        if ((entry != null) && (entry.title == capturedLiveInfo.title)) {
                            entry.endTime = Date(0)
                            dao.update(entry)
                        } else {
                            dao.setCurrentPlayingTrackEndTime(currentTime)
                            val newEntry = TrackHistoryEntry().apply {
                                stationUuid = capturedStation?.StationUuid ?: ""
                                stationName = capturedStation?.Name ?: ""
                                artist = capturedLiveInfo.artist
                                title = capturedLiveInfo.title
                                track = capturedLiveInfo.track
                                stationIconUrl = capturedStation?.IconUrl ?: ""
                                startTime = currentTime
                                endTime = Date(0)
                            }
                            trackHistoryRepository?.insert(newEntry)
                        }
                    } catch (t: Throwable) {
                        Log.w(tag, "Failed to update track history for live metadata", t)
                    }
                }
                capturedStation?.let { station ->
                    fetchTrackCoverArtIfEnabled(station, capturedLiveInfo)
                }
                // Widget Update bei Track-Wechsel
                try {
                    WidgetUpdateHelper.updateAllWidgets(this, capturedStation, radioPlayer?.isPlaying() ?: false, getCurrentTrackInfo())
                } catch (t: Throwable) {
                    Log.w(tag, "Widget update failed in foundLiveStreamInfo", t)
                }
            }
        } catch (t: Throwable) {
            Log.w(tag, "foundLiveStreamInfo failed", t)
        }
    }

    companion object {
        const val NOTIFY_ID = 1001
        private const val NOTIFICATION_CHANNEL_ID = "amaradio_player_channel"
        const val METERED_CONNECTION_WARNING_KEY = "warn_no_wifi"
        const val PLAYER_SERVICE_TIMER_UPDATE = "com.ounben.amaradio.timerupdate"
        const val PLAYER_SERVICE_META_UPDATE = "com.ounben.amaradio.metaupdate"
        const val PLAYER_SERVICE_STATE_CHANGE = "com.ounben.amaradio.statechange"
        const val PLAYER_SERVICE_STATE_EXTRA_KEY = "state"
        const val PLAYER_SERVICE_METERED_CONNECTION = "com.ounben.amaradio.metered_connection"
        const val PLAYER_SERVICE_METERED_CONNECTION_PLAYER_TYPE = "PLAYER_TYPE"
        const val PLAYER_SERVICE_BOUND = "com.ounben.amaradio.playerservicebound"
        const val ACTION_PAUSE = "pause"; const val ACTION_RESUME = "resume"
        const val ACTION_SKIP_TO_NEXT = "next"; const val ACTION_SKIP_TO_PREVIOUS = "previous"
        private const val SKIP_DEBOUNCE_MS = 300L
        const val ACTION_STOP = "stop"
        const val ACTION_TOGGLE_PLAY_PAUSE = "com.ounben.amaradio.toggle"
        const val ACTION_PLAY_STATION = "com.ounben.amaradio.play_station"
        const val ACTION_PLAY_ALARM = "com.ounben.amaradio.play_alarm"
        const val ACTION_PLAY_SCHEDULED_RECORDING = "com.ounben.amaradio.play_scheduled_recording"
        const val EXTRA_STATION_ID = "STATION_ID"
        const val EXTRA_PLAYLIST_ID = "PLAYLIST_ID"
        const val EXTRA_LIST_ID = "LIST_ID"
        const val EXTRA_ALARM_ID = "ALARM_ID"
        const val EXTRA_ALARM_STATION_NAME = "ALARM_STATION_NAME"
        const val EXTRA_SCHEDULE_ID = "SCHEDULE_ID"
        private const val FULL_VOLUME = 100f; private const val DUCK_VOLUME = 40f
        private const val METERED_CONNECTION_WARNING_COOLDOWN = 20 * 1000
        private const val AUDIO_WARNING_DURATION = 2000
        private const val ALARM_FALLBACK_TIMEOUT_MS = 25_000L
    }
}
