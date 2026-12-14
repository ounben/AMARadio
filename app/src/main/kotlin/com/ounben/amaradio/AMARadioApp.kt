package com.ounben.amaradio

import android.app.Application
import android.app.UiModeManager
import android.content.res.Configuration
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import androidx.appcompat.app.AppCompatDelegate
import androidx.preference.PreferenceManager
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.SvgDecoder
import com.ounben.amaradio.audio.DynamicRangeCompressorManager
import com.ounben.amaradio.audio.InAppEqualizerManager
import com.ounben.amaradio.audio.StationAudioManager
import com.ounben.amaradio.coverart.CoverArtLookupService
import com.ounben.amaradio.favorites.FavoriteListManager
import com.ounben.amaradio.history.TrackHistoryRepository
import com.ounben.amaradio.proxy.ProxySettings
import com.ounben.amaradio.utils.LocaleUtils
import com.ounben.amaradio.utils.TvChannelManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.launch
import okhttp3.ConnectionPool
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import androidx.work.Configuration as WorkConfiguration
import kotlin.time.Duration.Companion.seconds

class AMARadioApp : Application(), ImageLoaderFactory, WorkConfiguration.Provider {

    lateinit var historyManager: HistoryManager
        private set
    lateinit var favouriteManager: FavouriteManager
        private set
    lateinit var favoriteListManager: FavoriteListManager
        private set
    lateinit var customStationManager: CustomStationManager
        private set
    var userDbMigrationJob: kotlinx.coroutines.Job? = null
        private set
    lateinit var reviewManager: com.ounben.amaradio.utils.ReviewManager
        private set
    var tvChannelManager: TvChannelManager? = null
        private set

    lateinit var trackHistoryRepository: TrackHistoryRepository
        private set

    lateinit var stationAudioManager: StationAudioManager
        private set

    lateinit var inAppEqualizerManager: InAppEqualizerManager
        private set

    lateinit var dynamicRangeCompressorManager: DynamicRangeCompressorManager
        private set

    lateinit var coverArtLookupService: CoverArtLookupService
        private set

    fun getCoverArtLookupServiceOrNull(): CoverArtLookupService? {
        if (::coverArtLookupService.isInitialized) return coverArtLookupService
        return try {
            val created = CoverArtLookupService.create(this, newHttpClient().build())
            coverArtLookupService = created
            created
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to lazily initialize CoverArtLookupService", t)
            null
        }
    }

    lateinit var audioDispatcher: kotlinx.coroutines.CoroutineDispatcher
        private set
    
    lateinit var audioLooper: android.os.Looper
        private set

    private lateinit var connectionPool: ConnectionPool
    @Volatile
    private var _httpClient: OkHttpClient? = null
    val httpClient: OkHttpClient 
        get() = _httpClient ?: rebuildHttpClient()

    private var testsInterceptor: Interceptor? = null

    class UserAgentInterceptor(private val userAgent: String) : Interceptor {
        @Throws(IOException::class)
        override fun intercept(chain: Interceptor.Chain): Response {
            val originalRequest = chain.request()
            val requestWithUserAgent = try {
                originalRequest.newBuilder()
                    .header("User-Agent", userAgent)
                    .build()
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to attach User-Agent header, using original request", t)
                originalRequest
            }
            return chain.proceed(requestWithUserAgent)
        }
    }

    companion object {
        private const val TAG = "APP"

        lateinit var instance: AMARadioApp
            private set

        init {
            try {
                AppCompatDelegate.setCompatVectorFromResourcesEnabled(true)
            } catch (t: Throwable) {
                Log.w(TAG, "setCompatVectorFromResourcesEnabled failed", t)
            }
        }
    }

    override fun onCreate() {
        instance = this
        super.onCreate()
        Log.d(TAG, "onCreate started")

        try {
            Utils.init(this)
        } catch (t: Throwable) {
            Log.w(TAG, "Utils.init failed", t)
        }

        // Apply selected language on startup
        try {
            val sharedPref = PreferenceManager.getDefaultSharedPreferences(this)
            val selectedLang = sharedPref.getString("settings_language", "system") ?: "system"
            LocaleUtils.applyLocale(selectedLang)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to apply saved locale on startup", t)
        }

        try {
            connectionPool = ConnectionPool()
            rebuildHttpClient()
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to initialize HTTP client", t)
        }

        try {
            CountryCodeDictionary.instance.load(this)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to load CountryCodeDictionary", t)
        }

        // TRIGGER USER DB MIGRATION BEFORE INITIALIZING MANAGERS
        try {
            val migrationScope = CoroutineScope(
                Dispatchers.Main + SupervisorJob() + CoroutineExceptionHandler { _, throwable ->
                    Log.e(TAG, "Uncaught exception during user DB migration", throwable)
                }
            )
            userDbMigrationJob = migrationScope.launch {
                try {
                    com.ounben.amaradio.database.user.UserDatabaseMigration.migrateIfNeeded(this@AMARadioApp)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e(TAG, "User DB migration failed", t)
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to launch user DB migration", t)
        }

        try { historyManager = HistoryManager(this) } catch (t: Throwable) { Log.e(TAG, "HistoryManager init failed", t) }
        try { favouriteManager = FavouriteManager(this) } catch (t: Throwable) { Log.e(TAG, "FavouriteManager init failed", t) }
        try { favoriteListManager = FavoriteListManager(this) } catch (t: Throwable) { Log.e(TAG, "FavoriteListManager init failed", t) }
        try { customStationManager = CustomStationManager(this) } catch (t: Throwable) { Log.e(TAG, "CustomStationManager init failed", t) }
        try { reviewManager = com.ounben.amaradio.utils.ReviewManager(this) } catch (t: Throwable) { Log.e(TAG, "ReviewManager init failed", t) }

        try {
            val uiModeManager = getSystemService(UI_MODE_SERVICE) as? UiModeManager
            if (uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) {
                tvChannelManager = TvChannelManager(this)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "TvChannelManager init failed", t)
        }

        try { trackHistoryRepository = TrackHistoryRepository(this) } catch (t: Throwable) { Log.e(TAG, "TrackHistoryRepository init failed", t) }
        try { stationAudioManager = StationAudioManager(this) } catch (t: Throwable) { Log.e(TAG, "StationAudioManager init failed", t) }
        try {
            if (::stationAudioManager.isInitialized) {
                inAppEqualizerManager = InAppEqualizerManager(this, stationAudioManager)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "InAppEqualizerManager init failed", t)
        }
        try {
            if (::stationAudioManager.isInitialized) {
                dynamicRangeCompressorManager = DynamicRangeCompressorManager(this, stationAudioManager)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "DynamicRangeCompressorManager init failed", t)
        }

        // Build client without UserAgentInterceptor so CoverArtLookupService sends its
        // exact MusicBrainz-compliant User-Agent header.
        try {
            coverArtLookupService = CoverArtLookupService.create(this, newHttpClient().build())
        } catch (t: Throwable) {
            Log.w(TAG, "CoverArtLookupService init failed (will retry lazily)", t)
        }

        try {
            com.ounben.amaradio.service.SyncWorker.enqueue(this)
        } catch (t: Throwable) {
            Log.w(TAG, "SyncWorker.enqueue failed", t)
        }

        try {
            val audioThread = HandlerThread("AudioThread", android.os.Process.THREAD_PRIORITY_URGENT_AUDIO)
            audioThread.start()
            val looper = audioThread.looper
            audioLooper = looper
            audioDispatcher = Handler(looper).asCoroutineDispatcher("AudioThread")
        } catch (t: Throwable) {
            Log.e(TAG, "AudioThread init failed", t)
        }

        // Prime Widgets and start reactive SQL observation
        try {
            com.ounben.amaradio.widget.WidgetUpdateHelper.startDatabaseObservation(this)
            com.ounben.amaradio.widget.WidgetUpdateHelper.updateAllWidgets(this, null, false)
        } catch (t: Throwable) {
            Log.w(TAG, "WidgetUpdateHelper initialization failed", t)
        }

        // Re-verify any pending scheduled recordings on app start (only when recording feature is enabled)
        try {
            if (com.ounben.amaradio.recorder.schedule.isRecordingFeatureEnabled(this)) {
                com.ounben.amaradio.recorder.schedule.RecordingScheduleManager.getInstance(this).rescheduleAllPending()
            }
        } catch (t: Throwable) {
            Log.w(
                com.ounben.amaradio.recorder.schedule.RECORDING_SCHEDULE_TAG,
                "Rescheduling pending recordings on startup failed",
                t
            )
        }

        // Re-verify any enabled radio alarms on app start (available in both FOSS and Play flavors)
        try {
            com.ounben.amaradio.alarm.RadioAlarmManager.getInstance(this).rescheduleAllPending()
        } catch (t: Throwable) {
            Log.w(
                com.ounben.amaradio.alarm.RADIO_ALARM_TAG,
                "Rescheduling radio alarms on startup failed",
                t
            )
        }

        Log.d(TAG, "onCreate finished")
    }

    fun rebuildHttpClient(): OkHttpClient {
        val userAgent = try {
            Utils.getUserAgent(this)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to resolve User-Agent, using fallback", t)
            "AMARadio (Android)"
        }
        val client = try {
            newHttpClient()
                .connectTimeout(10.seconds)
                .writeTimeout(10.seconds)
                .readTimeout(30.seconds)
                .addInterceptor(UserAgentInterceptor(userAgent))
                .build()
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to build HTTP client with proxy, falling back without proxy", t)
            newHttpClientWithoutProxy()
                .connectTimeout(10.seconds)
                .writeTimeout(10.seconds)
                .readTimeout(30.seconds)
                .addInterceptor(UserAgentInterceptor(userAgent))
                .build()
        }
        _httpClient = client
        return client
    }

    fun newHttpClient(): OkHttpClient.Builder {
        val pool = if (this::connectionPool.isInitialized) connectionPool else ConnectionPool()
        val builder = OkHttpClient.Builder().connectionPool(pool)

        testsInterceptor?.let {
            builder.addInterceptor(it)
        }

        if (!setCurrentOkHttpProxy(builder)) {
            Log.w(TAG, "Proxy settings invalid")
        }
        return Utils.enableTls12OnPreLollipop(builder)
    }

    fun newHttpClientWithoutProxy(): OkHttpClient.Builder {
        val pool = if (this::connectionPool.isInitialized) connectionPool else ConnectionPool()
        val builder = OkHttpClient.Builder().connectionPool(pool)

        testsInterceptor?.let {
            builder.addInterceptor(it)
        }

        return Utils.enableTls12OnPreLollipop(builder)
    }

    fun setCurrentOkHttpProxy(builder: OkHttpClient.Builder): Boolean {
        return try {
            val sharedPref = PreferenceManager.getDefaultSharedPreferences(this)
            val proxySettings = ProxySettings.fromPreferences(sharedPref)
            if (proxySettings != null) {
                Utils.setOkHttpProxy(builder, proxySettings)
            } else {
                true
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to apply OkHttp proxy settings", t)
            false
        }
    }

    override val workManagerConfiguration: WorkConfiguration
        get() = WorkConfiguration.Builder()
            .setInitializationExceptionHandler { throwable ->
                Log.w(TAG, "WorkManager initialization skipped/failed (e.g. Direct Boot)", throwable)
            }
            .build()

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient { httpClient }
            .components {
                add(SvgDecoder.Factory())
            }
            .build()
    }
}
// Verhindert R8-Stripping
@Suppress("unused")
private val keepR8Resources = intArrayOf(
    R.raw.radio_browser_country_cache,
    R.raw.radio_browser_tag_cache,
    R.raw.radio_browser_language_cache
)
