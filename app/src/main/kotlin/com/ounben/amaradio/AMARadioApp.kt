package com.ounben.amaradio

import android.app.Application
import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import androidx.appcompat.app.AppCompatDelegate
import androidx.preference.PreferenceManager
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.SvgDecoder
import com.ounben.amaradio.audio.InAppEqualizerManager
import com.ounben.amaradio.audio.StationAudioManager
import com.ounben.amaradio.coverart.CoverArtLookupService
import com.ounben.amaradio.favorites.FavoriteListManager
import com.ounben.amaradio.history.TrackHistoryRepository
import com.ounben.amaradio.proxy.ProxySettings
import com.ounben.amaradio.utils.LocaleUtils
import com.ounben.amaradio.utils.TvChannelManager
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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

    lateinit var coverArtLookupService: CoverArtLookupService
        private set

    fun getCoverArtLookupServiceOrNull(): CoverArtLookupService? {
        if (::coverArtLookupService.isInitialized) return coverArtLookupService
        return try {
            val created = CoverArtLookupService.create(this, newHttpClient().build())
            coverArtLookupService = created
            created
        } catch (t: Throwable) {
            Log.w("APP", "Failed to lazily initialize CoverArtLookupService", t)
            null
        }
    }

    lateinit var audioDispatcher: kotlinx.coroutines.CoroutineDispatcher
        private set
    
    lateinit var audioLooper: android.os.Looper
        private set

    private lateinit var connectionPool: ConnectionPool
    private var _httpClient: OkHttpClient? = null
    val httpClient: OkHttpClient 
        get() = _httpClient ?: rebuildHttpClient()

    private var testsInterceptor: Interceptor? = null

    class UserAgentInterceptor(private val userAgent: String) : Interceptor {
        @Throws(IOException::class)
        override fun intercept(chain: Interceptor.Chain): Response {
            val originalRequest = chain.request()
            val requestWithUserAgent = originalRequest.newBuilder()
                .header("User-Agent", userAgent)
                .build()
            return chain.proceed(requestWithUserAgent)
        }
    }

    companion object {
        lateinit var instance: AMARadioApp
            private set

        init {
            AppCompatDelegate.setCompatVectorFromResourcesEnabled(true)
        }
    }

    override fun onCreate() {
        instance = this
        super.onCreate()
        Log.d("APP", "onCreate started")
        try {
            Utils.init(this)

            // Apply selected language on startup
            val sharedPref = PreferenceManager.getDefaultSharedPreferences(this)
            val selectedLang = sharedPref.getString("settings_language", "system") ?: "system"
            LocaleUtils.applyLocale(selectedLang)

            connectionPool = ConnectionPool()

            rebuildHttpClient()

            CountryCodeDictionary.instance.load(this)

            // TRIGGER USER DB MIGRATION BEFORE INITIALIZING MANAGERS
            val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main + kotlinx.coroutines.SupervisorJob())
            userDbMigrationJob = scope.launch {
                com.ounben.amaradio.database.user.UserDatabaseMigration.migrateIfNeeded(this@AMARadioApp)
            }

            historyManager = HistoryManager(this)
            favouriteManager = FavouriteManager(this)
            favoriteListManager = FavoriteListManager(this)
            customStationManager = CustomStationManager(this)
            reviewManager = com.ounben.amaradio.utils.ReviewManager(this)

            val uiModeManager = getSystemService(UI_MODE_SERVICE) as? UiModeManager
            if (uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) {
                tvChannelManager = TvChannelManager(this)
            }

            trackHistoryRepository = TrackHistoryRepository(this)
            stationAudioManager = StationAudioManager(this)
            inAppEqualizerManager = InAppEqualizerManager(this, stationAudioManager)
            // Build client without UserAgentInterceptor so CoverArtLookupService sends its
            // exact MusicBrainz-compliant User-Agent header.
            coverArtLookupService = CoverArtLookupService.create(this, newHttpClient().build())

            com.ounben.amaradio.service.SyncWorker.enqueue(this)

            val audioThread = HandlerThread("AudioThread", android.os.Process.THREAD_PRIORITY_URGENT_AUDIO)
            audioThread.start()
            val looper = audioThread.looper
            audioLooper = looper
            audioDispatcher = Handler(looper).asCoroutineDispatcher("AudioThread")

            // Prime Widgets and start reactive SQL observation
            com.ounben.amaradio.widget.WidgetUpdateHelper.startDatabaseObservation(this)
            com.ounben.amaradio.widget.WidgetUpdateHelper.updateAllWidgets(this, null, false)

            Log.d("APP", "onCreate finished")
        } catch (e: Exception) {
            Log.e("APP", "onCreate failed", e)
        }
    }

    fun rebuildHttpClient(): OkHttpClient {
        val userAgent = Utils.getUserAgent(this)
        val builder = newHttpClient()
            .connectTimeout(10.seconds)
            .writeTimeout(10.seconds)
            .readTimeout(30.seconds)
            .addInterceptor(UserAgentInterceptor(userAgent))

        val client = builder.build()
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
            Log.w("APP", "Proxy settings invalid")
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
        val sharedPref = PreferenceManager.getDefaultSharedPreferences(this)
        val proxySettings = ProxySettings.fromPreferences(sharedPref)
        if (proxySettings != null) {
            if (!Utils.setOkHttpProxy(builder, proxySettings)) {
                return false
            }
        }
        return true
    }

    override val workManagerConfiguration: WorkConfiguration
        get() = WorkConfiguration.Builder()
            .setInitializationExceptionHandler { throwable ->
                Log.w("APP", "WorkManager initialization skipped/failed (e.g. Direct Boot)", throwable)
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
