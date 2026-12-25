package com.ounben.amaradio

import android.app.Activity
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.ShortcutInfo
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.Icon
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.preference.PreferenceManager
import com.ounben.amaradio.players.selector.PlayerType
import com.ounben.amaradio.proxy.ProxySettings
import com.ounben.amaradio.service.ConnectivityChecker
import com.ounben.amaradio.service.MediaSessionCallback
import com.ounben.amaradio.service.PlayerServiceUtil
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.ui.showAppToast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.regex.Pattern
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.time.Duration.Companion.milliseconds

object Utils {
    private const val TAG = "Utils"
    const val PREF_LOAD_ICONS = "load_icons"
    const val DEFAULT_LOAD_ICONS = true
    private val HLS_STREAM_PATTERN: Pattern = Pattern.compile(".*\\.m3u8([#?\\s].*)?$")

    private val _loadIconsFlow = MutableStateFlow(DEFAULT_LOAD_ICONS)
    private val loadIconsListenerRegistered = AtomicBoolean(false)
    private var loadIconsPrefListener: SharedPreferences.OnSharedPreferenceChangeListener? = null
    private val testing = AtomicBoolean(false)
    private val clickThrottleMap = ConcurrentHashMap<String, Long>()
    private const val CLICK_THROTTLE_MS = 5000L
    private const val MAX_CLICK_THROTTLE_ENTRIES = 500
    var isDebug = false
        private set

    @JvmStatic
    fun init(context: Context) {
        try {
            isDebug = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read ApplicationInfo flags", t)
            isDebug = false
        }
        initLoadIconsObserver(context)
    }

    @JvmStatic
    fun getUserAgent(context: Context): String {
        val versionName = try {
            context.getString(R.string.version_name)
        } catch (_: Throwable) { "unknown" }

        val versionCode = try {
            val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                packageInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                packageInfo.versionCode.toLong()
            }
        } catch (_: Throwable) { 0L }

        val flavor = try {
            context.getString(R.string.flavor_name)
        } catch (_: Throwable) { "" }

        val codeSuffix = if (versionCode > 0) " ($versionCode)" else ""
        val flavorSuffix = if (flavor.isNotEmpty()) "/$flavor" else ""
        return "AMARadio/$versionName$codeSuffix$flavorSuffix (Android; +https://github.com/ounben/AMARadio)"
    }

    @JvmStatic
    fun getAttributedContext(context: Context): Context {
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            try {
                context.createAttributionContext("player_service")
            } catch (_: Throwable) {
                context
            }
        } else {
            context
        }
    }

    @JvmStatic
    fun isTesting(): Boolean = testing.get()

    @JvmStatic
    fun getCountryCode(context: Context): String {
        // 0. Manual country preference lookup
        try {
            val sharedPref = PreferenceManager.getDefaultSharedPreferences(context)
            val manualCountry = sharedPref.getString("settings_manual_country_code", "SYSTEM")
            if (!manualCountry.isNullOrEmpty() && manualCountry != "SYSTEM") {
                return manualCountry.trim().uppercase(java.util.Locale.ROOT)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Manual country preference lookup skipped", t)
        }

        // 1. SIM Card & Cellular Network (TelephonyManager) - Physical location indicator
        try {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? android.telephony.TelephonyManager
            val simCountry = tm?.simCountryIso?.trim()?.uppercase(java.util.Locale.ROOT)
            if (!simCountry.isNullOrBlank() && simCountry.length == 2 && simCountry[0] in 'A'..'Z' && simCountry[1] in 'A'..'Z') {
                return simCountry
            }
            val netCountry = tm?.networkCountryIso?.trim()?.uppercase(java.util.Locale.ROOT)
            if (!netCountry.isNullOrBlank() && netCountry.length == 2 && netCountry[0] in 'A'..'Z' && netCountry[1] in 'A'..'Z') {
                return netCountry
            }
        } catch (t: Throwable) {
            Log.w(TAG, "TelephonyManager country lookup skipped", t)
        }

        // 2. System TimeZone (Xiaomi MIUI / HyperOS / standard Android)
        try {
            val tzRegion = android.icu.util.TimeZone.getRegion(java.util.TimeZone.getDefault().id)?.trim()?.uppercase(java.util.Locale.ROOT)
            if (!tzRegion.isNullOrBlank() && tzRegion.length == 2 && tzRegion != "ZZ" && tzRegion[0] in 'A'..'Z' && tzRegion[1] in 'A'..'Z') {
                return tzRegion
            }
        } catch (t: Throwable) {
            Log.w(TAG, "TimeZone region lookup skipped", t)
        }

        // 3. System Locales from Android framework (ignores app-level language override!)
        try {
            val systemLocales = Resources.getSystem().configuration.locales
            for (i in 0 until systemLocales.size()) {
                val country = systemLocales.get(i).country.trim().uppercase(java.util.Locale.ROOT)
                if (country.length == 2 && country[0] in 'A'..'Z' && country[1] in 'A'..'Z') {
                    return country
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "System locales country lookup skipped", t)
        }

        // 4. App Locale (Fallback only if no system locale, telephony or timezone had a country tag)
        val defaultLocale = java.util.Locale.getDefault()
        try {
            val defaultCountry = defaultLocale.country.trim().uppercase(java.util.Locale.ROOT)
            if (defaultCountry.length == 2 && defaultCountry[0] in 'A'..'Z' && defaultCountry[1] in 'A'..'Z') {
                return defaultCountry
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Default locale country lookup skipped", t)
        }

        // 5. Emergency Language Fallback
        return try {
            when (defaultLocale.language.trim().lowercase(java.util.Locale.ROOT)) {
                "de" -> "DE"
                "fr" -> "FR"
                "it" -> "IT"
                "es" -> "ES"
                "nl" -> "NL"
                else -> "US"
            }
        } catch (_: Throwable) {
            "US"
        }
    }

    @JvmStatic
    fun parseIntWithDefault(number: String?, defaultVal: Int): Int {
        return number?.toIntOrNull() ?: defaultVal
    }

    @JvmStatic
    suspend fun getCacheFile(ctx: Context, cacheKey: String): String? = withContext(Dispatchers.IO) {
        try {
            val fileName = "cache_" + MessageDigest.getInstance("SHA-256")
                .digest(cacheKey.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            val file = File(ctx.cacheDir, fileName)
            if (!file.exists()) return@withContext null
            
            val millis = System.currentTimeMillis() - file.lastModified()
            val hours = millis / (1000L * 60L * 60L)

            if (hours in 0 until 48) {
                val content = file.readText(Charsets.UTF_8)
                if (isDebug) Log.d("UTIL", "Used cache for: $cacheKey")
                return@withContext content
            } else {
                if (isDebug) Log.d("UTIL", "Cache too old for: $cacheKey")
                file.delete()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e("UTIL", "Error reading cache", t)
        }
        null
    }

    @JvmStatic
    suspend fun writeFileCache(ctx: Context, cacheKey: String, content: String) = withContext(Dispatchers.IO) {
        try {
            val fileName = "cache_" + MessageDigest.getInstance("SHA-256")
                .digest(cacheKey.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            val file = File(ctx.cacheDir, fileName)
            file.writeText(content, Charsets.UTF_8)
            if (isDebug) Log.d("UTIL", "Wrote cache file for: $cacheKey")
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e("UTIL", "Error writing cache", t)
        }
    }

    private suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
        enqueue(object : Callback {
            override fun onResponse(call: Call, response: Response) {
                if (continuation.isActive) {
                    continuation.resume(response)
                } else {
                    try {
                        response.close()
                    } catch (_: Throwable) {
                    }
                }
            }
            override fun onFailure(call: Call, e: IOException) {
                if (!continuation.isActive) return
                continuation.resumeWithException(e)
            }
        })
        continuation.invokeOnCancellation {
            try {
                cancel()
            } catch (_: Throwable) {
            }
        }
    }

    private suspend fun downloadFeed(httpClient: OkHttpClient, ctx: Context, theURI: String, dictParams: Map<String, String>?, timeoutMs: Long? = null): String? = withContext(Dispatchers.IO) {
        try {
            val urlBuilder = theURI.toHttpUrlOrNull()?.newBuilder() ?: return@withContext null
            dictParams?.forEach { (k, v) -> urlBuilder.addQueryParameter(k, v) }
            val url = urlBuilder.build()
            
            val client = if (timeoutMs != null) {
                httpClient.newBuilder()
                    .connectTimeout(timeoutMs.milliseconds)
                    .readTimeout(timeoutMs.milliseconds)
                    .build()
            } else {
                httpClient
            }

            val request = Request.Builder().url(url).get().build()
            client.newCall(request).await().use { response ->
                if (!response.isSuccessful) return@withContext null
                return@withContext response.body.string()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (isDebug) Log.d("DOWN", "Download failed for $theURI: ${t.message}")
        }
        null
    }

    @JvmStatic
    suspend fun downloadFeedRelative(
        httpClient: OkHttpClient,
        ctx: Context,
        theRelativeUri: String,
        forceUpdate: Boolean,
        dictParams: Map<String, String>?
    ): String? {
        if (theRelativeUri.isBlank()) return null

        val cacheKey = theRelativeUri + (dictParams?.toString() ?: "")
        
        if (!forceUpdate) {
            val cached = getCacheFile(ctx, cacheKey)
            if (cached != null) return cached
        }

        // Add Cache-Buster to params if forceUpdate is true
        val finalParams = if (forceUpdate) {
            val p = dictParams?.toMutableMap() ?: mutableMapOf()
            p["cb"] = System.currentTimeMillis().toString()
            p
        } else dictParams

        Log.i("DOWN", "Url=$theRelativeUri (forceUpdate=$forceUpdate)")

        // Try official servers
        val currentServer = try {
            RadioBrowserServerManager.getCurrentServer()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w("DOWN", "Failed to get current server", t)
            null
        }
        if (currentServer != null) {
            val endpoint = RadioBrowserServerManager.constructEndpoint(currentServer, theRelativeUri)
            val result = downloadFeed(httpClient, ctx, endpoint, finalParams, 10000L) // Increase to 10s
            if (result != null) {
                Log.d("SYNC_DEBUG", "Success from Official: $endpoint")
                writeFileCache(ctx, cacheKey, result)
                return result
            }
            
            // Rotation fallback
            val serverList = RadioBrowserServerManager.getServerList(false)
            for (newServer in serverList) {
                if (newServer == currentServer) continue
                val rotEndpoint = RadioBrowserServerManager.constructEndpoint(newServer, theRelativeUri)
                val rotResult = downloadFeed(httpClient, ctx, rotEndpoint, finalParams, 5000L)
                if (rotResult != null) {
                    Log.d("SYNC_DEBUG", "Success from Rotated: $rotEndpoint")
                    RadioBrowserServerManager.setCurrentServer(newServer)
                    writeFileCache(ctx, cacheKey, rotResult)
                    return rotResult
                }
            }
        }

        return null
    }

    @JvmStatic
    suspend fun getRealStationLink(httpClient: OkHttpClient, ctx: Context, stationId: String): String? {
        if (stationId.isBlank()) return null

        // 1. Try local databases first (Custom, Favorites, History, Catalog)
        try {
            val userDb = com.ounben.amaradio.database.user.AMARadioUserDatabase.getDatabase(ctx)
            
            val customUrl = userDb.customStationDao().getByUuid(stationId)?.Url
            if (!customUrl.isNullOrEmpty()) return customUrl

            val favUrl = userDb.favoriteDao().getByUuid(stationId)?.Url
            if (!favUrl.isNullOrEmpty()) return favUrl

            val histUrl = userDb.historyDao().getByUuid(stationId)?.Url
            if (!histUrl.isNullOrEmpty()) return histUrl

            val catalogDb = com.ounben.amaradio.database.AMARadioDatabase.getDatabase(ctx)
            val catalogUrl = catalogDb.stationDao().getStationByUuid(stationId)?.url
            if (!catalogUrl.isNullOrEmpty()) return catalogUrl
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "Error checking local DBs for $stationId", t)
        }

        // 2. Fallback to RadioBrowser online API if not found in any local database
        val result = downloadFeedRelative(httpClient, ctx, "json/url/$stationId", true, null)
        if (result != null) {
            return try {
                val jsonObj = withContext(Dispatchers.Default) {
                    Json.parseToJsonElement(result).jsonObject
                }
                jsonObj["url"]?.jsonPrimitive?.content
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to parse station link JSON for $stationId", t)
                null
            }
        }
        return null
    }

    @JvmStatic
    suspend fun getStationByUuid(httpClient: OkHttpClient, ctx: Context, stationUuid: String): DataRadioStation? {
        if (stationUuid.isBlank()) return null
        val result = downloadFeedRelative(httpClient, ctx, "json/stations/byuuid/$stationUuid", true, null)
        if (result != null) {
            try {
                val list = withContext(Dispatchers.Default) { DataRadioStation.DecodeJson(result) }
                if (list?.size == 1) return list[0]
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "Error decoding station by UUID: $stationUuid", t)
            }
        }
        return null
    }

    @JvmStatic
    suspend fun getStationsByUuid(httpClient: OkHttpClient, ctx: Context, listUUids: List<String>): List<DataRadioStation>? {
        if (listUUids.isEmpty()) return emptyList()
        val allResults = mutableListOf<DataRadioStation>()
        val chunks = listUUids.chunked(50)
        
        for (chunk in chunks) {
            val p = HashMap<String, String>()
            p["uuids"] = chunk.joinToString(",")
            val result = downloadFeedRelative(httpClient, ctx, "json/stations/byuuid", true, p)
            if (result != null) {
                try {
                    val decoded = withContext(Dispatchers.Default) { DataRadioStation.DecodeJson(result) }
                    if (decoded != null) allResults.addAll(decoded)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.w(TAG, "Error decoding stations by UUID batch", t)
                }
            }
        }
        return if (allResults.isEmpty() && listUUids.isNotEmpty()) null else allResults
    }

    @JvmStatic
    fun getCurrentOrLastStation(ctx: Context): DataRadioStation? {
        return try {
            var station = PlayerServiceUtil.getCurrentStation()
            if (station == null) {
                val app = ctx.applicationContext as? AMARadioApp
                station = app?.let { com.ounben.amaradio.service.PlaybackSource.getLastPlayedStation(it) }
                    ?: app?.historyManager?.first
            }
            station
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to get current or last station", t)
            null
        }
    }

    @JvmStatic
    fun playAndWarnIfMetered(context: Context, station: DataRadioStation, playerType: PlayerType, playFunc: Runnable) {
        playAndWarnIfMetered(context, station, playerType, playFunc, object : MeteredWarningCallback {
            override fun warn(station: DataRadioStation, playerType: PlayerType) {
                PlayerServiceUtil.setStation(station)
                PlayerServiceUtil.warnAboutMeteredConnection(playerType)
            }
        })
    }

    @JvmStatic
    fun urlIndicatesHlsStream(streamUrl: String): Boolean {
        return HLS_STREAM_PATTERN.matcher(streamUrl).matches()
    }

    interface MeteredWarningCallback {
        fun warn(station: DataRadioStation, playerType: PlayerType)
    }

    @JvmStatic
    fun playAndWarnIfMetered(context: Context, station: DataRadioStation, playerType: PlayerType,
                             playFunc: Runnable, warningCallback: MeteredWarningCallback) {
        val shouldWarn = try {
            val sharedPref = PreferenceManager.getDefaultSharedPreferences(context)
            sharedPref.getBoolean("warn_no_wifi", false) &&
                (ConnectivityChecker.getCurrentConnectionType(context) == ConnectivityChecker.ConnectionType.METERED)
        } catch (t: Throwable) {
            Log.w(TAG, "Metered connection check failed, proceeding with playback", t)
            false
        }
        if (shouldWarn) {
            warningCallback.warn(station, playerType)
        } else {
            playFunc.run()
        }
    }

    @JvmStatic
    fun play(station: DataRadioStation) {
        PlayerServiceUtil.play(station)
    }

    private tailrec fun findActivity(context: Context): Activity? = when (context) {
        is Activity -> context
        is android.content.ContextWrapper -> findActivity(context.baseContext)
        else -> null
    }

    /**
     * When the current Activity is running in multi-window / split-screen / desktop windowing mode,
     * attaches [Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT] + [Intent.FLAG_ACTIVITY_NEW_TASK] so external
     * apps (browser, Play Store, system settings) open side-by-side instead of covering AMARadio.
     */
    @JvmStatic
    fun applyAdjacentMultiWindowFlags(context: Context, intent: Intent) {
        val activity = findActivity(context)
        if (activity?.isInMultiWindowMode == true) {
            intent.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /**
     * Opens an external URL in the user's browser, launching adjacent when AMARadio is in
     * multi-window mode (Tier 1 Multitasking_Scenarios).
     */
    @JvmStatic
    fun openExternalUrl(context: Context, url: String, errorResId: Int = R.string.error_no_browser) {
        try {
            val trimmed = url.trim()
            if (trimmed.isEmpty()) return
            val intent = Intent(Intent.ACTION_VIEW, trimmed.toUri())
            applyAdjacentMultiWindowFlags(context, intent)
            safeStartActivity(context, intent, errorResId)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to open external URL: $url", t)
            showToast(context, errorResId)
        }
    }

    /**
     * Opens a second independent AMARadio window side-by-side (Tier 1 Multi-Instance).
     * Both ActivityMain instances safely observe the single shared PlayerService.
     */
    @JvmStatic
    fun openInNewWindow(context: Context) {
        try {
            val intent = Intent(context, ActivityMain::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
                        Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT
                )
                putExtra(ActivityMain.EXTRA_OPENED_IN_NEW_WINDOW, true)
            }
            context.startActivity(intent)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to open AMARadio in new window", t)
        }
    }

    /**
     * Safely starts an activity and catches ActivityNotFoundException.
     * Shows a toast to the user if no app can handle the intent.
     */
    @JvmStatic
    fun safeStartActivity(context: Context, intent: Intent, errorResId: Int = R.string.error_no_browser) {
        try {
            if (intent.action == Intent.ACTION_VIEW || intent.action == Intent.ACTION_WEB_SEARCH) {
                applyAdjacentMultiWindowFlags(context, intent)
            }
            if (findActivity(context) == null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to start activity for intent: ${intent.action}", t)
            showToast(context, errorResId)
        }
    }

    private fun initLoadIconsObserver(context: Context) {
        try {
            val appContext = context.applicationContext ?: context
            val prefs = PreferenceManager.getDefaultSharedPreferences(appContext)
            _loadIconsFlow.value = prefs.getBoolean(PREF_LOAD_ICONS, DEFAULT_LOAD_ICONS)
            if (loadIconsListenerRegistered.compareAndSet(false, true)) {
                val listener = SharedPreferences.OnSharedPreferenceChangeListener { sharedPrefs, key ->
                    if (key == PREF_LOAD_ICONS || key == null) {
                        try {
                            _loadIconsFlow.value = sharedPrefs.getBoolean(PREF_LOAD_ICONS, DEFAULT_LOAD_ICONS)
                        } catch (t: Throwable) {
                            Log.w(TAG, "Failed to refresh load_icons preference on change", t)
                        }
                    }
                }
                loadIconsPrefListener = listener
                prefs.registerOnSharedPreferenceChangeListener(listener)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to initialize load_icons observer", t)
        }
    }

    @JvmStatic
    fun shouldLoadIcons(context: Context): Boolean {
        return try {
            val appContext = context.applicationContext ?: context
            val result = PreferenceManager.getDefaultSharedPreferences(appContext)
                .getBoolean(PREF_LOAD_ICONS, DEFAULT_LOAD_ICONS)
            _loadIconsFlow.value = result
            result
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read load_icons preference", t)
            DEFAULT_LOAD_ICONS
        }
    }

    @JvmStatic
    fun isLoadIconsEnabledCached(): Boolean = _loadIconsFlow.value

    @JvmStatic
    fun observeLoadIcons(context: Context): StateFlow<Boolean> {
        initLoadIconsObserver(context)
        return _loadIconsFlow.asStateFlow()
    }

    @JvmStatic
    fun setLoadIcons(context: Context, enabled: Boolean) {
        _loadIconsFlow.value = enabled
        try {
            val appContext = context.applicationContext ?: context
            PreferenceManager.getDefaultSharedPreferences(appContext).edit {
                putBoolean(PREF_LOAD_ICONS, enabled)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to persist load_icons preference", t)
        }
    }

    @JvmStatic
    fun isLocalIconUrl(url: String?): Boolean {
        val trimmed = url?.trim() ?: return false
        return trimmed.startsWith("file:", ignoreCase = true) ||
            trimmed.startsWith("content:", ignoreCase = true) ||
            trimmed.startsWith("android.resource:", ignoreCase = true)
    }

    @JvmStatic
    fun isRemoteIconUrl(url: String?): Boolean {
        val trimmed = url?.trim() ?: return false
        return trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
    }

    @JvmStatic
    fun resolveEffectiveStationIconUrl(iconUrl: String?, loadRemoteIcons: Boolean): String? {
        val trimmed = iconUrl?.trim()
        if (trimmed.isNullOrEmpty() || trimmed.equals("null", ignoreCase = true)) return null
        if (!loadRemoteIcons && !isLocalIconUrl(trimmed)) return null
        return trimmed
    }

    @JvmStatic
    fun resolveEffectiveStationIconUrl(context: Context, iconUrl: String?): String? {
        return resolveEffectiveStationIconUrl(iconUrl, shouldLoadIcons(context))
    }

    @JvmStatic
    fun getTheme(context: Context): String {
        return try {
            val sharedPref = PreferenceManager.getDefaultSharedPreferences(context)
            sharedPref.getString("theme_name", "system") ?: "system"
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read theme_name preference", t)
            "system"
        }
    }

    @JvmStatic
    fun getThemeResId(context: Context): Int {
        val isDark = try {
            when (getTheme(context)) {
                "dark" -> true
                "light" -> false
                else -> (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to resolve theme resource ID", t)
            false
        }
        return if (isDark) R.style.MyMaterialTheme_Dark else R.style.MyMaterialTheme
    }

    @JvmStatic
    fun isDarkTheme(context: Context): Boolean = getThemeResId(context) == R.style.MyMaterialTheme_Dark

    @JvmStatic
    fun setOkHttpProxy(builder: OkHttpClient.Builder, proxySettings: ProxySettings): Boolean {
        return try {
            if (proxySettings.type == Proxy.Type.DIRECT) return true
            if (proxySettings.host.isEmpty() || proxySettings.port !in (1..65535)) return false
            val proxyAddress = InetSocketAddress.createUnresolved(proxySettings.host, proxySettings.port)
            builder.proxy(Proxy(proxySettings.type, proxyAddress))
            if (proxySettings.login.isNotEmpty()) {
                builder.authenticator { _, response ->
                    val credential = Credentials.basic(proxySettings.login, proxySettings.password)
                    response.request.newBuilder().header("Proxy-Authorization", credential).build()
                }
            }
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to configure OkHttp proxy", t)
            false
        }
    }

    @JvmStatic
    fun enableTls12OnPreLollipop(client: OkHttpClient.Builder): OkHttpClient.Builder = client

    @JvmStatic
    fun hasAnyConnection(context: Context): Boolean {
        return try {
            val attributedContext = getAttributedContext(context)
            val connManager = attributedContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val capabilities = connManager.getNetworkCapabilities(connManager.activeNetwork) ?: return false
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to check network connectivity", t)
            false
        }
    }

    @JvmStatic
    fun bottomNavigationEnabled(context: Context): Boolean = true

    @JvmStatic
    fun themeAttributeToColor(themeAttributeId: Int, context: Context, fallbackColorId: Int): Int {
        return try {
            val outValue = TypedValue()
            if (context.theme.resolveAttribute(themeAttributeId, outValue, true)) {
                if (outValue.resourceId == 0) outValue.data else ContextCompat.getColor(context, outValue.resourceId)
            } else {
                fallbackColorId
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to resolve theme attribute $themeAttributeId", t)
            fallbackColorId
        }
    }

    @JvmStatic
    fun getAccentColor(context: Context): Int = themeAttributeToColor(androidx.appcompat.R.attr.colorAccent, context, Color.LTGRAY)

    @JvmStatic
    fun showToast(context: Context, resId: Int) {
        showAppToast(context, resId)
    }

    @JvmStatic
    fun showToast(context: Context, message: String) {
        showAppToast(context, message)
    }

    @JvmStatic
    fun showModernToast(context: Context, resId: Int) {
        showToast(context, resId)
    }

    @JvmStatic
    fun showModernToast(context: Context, message: String) {
        showToast(context, message)
    }

    @JvmStatic
    fun openBatteryOrAppSettings(context: Context) {
        try {
            // 1. Primary Intent: Direct to App Details Settings Page
            val primaryIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(primaryIntent)
        } catch (t: Throwable) {
            Log.w(TAG, "Primary app details settings intent failed, trying fallback", t)
            try {
                // 2. First Fallback: General Settings
                val fallbackIntent = Intent(Settings.ACTION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallbackIntent)
            } catch (t2: Throwable) {
                Log.w(TAG, "General settings intent failed", t2)
                // 3. Second Fallback: Toast notification
                showToast(context, R.string.notify_open_link_failure)
            }
        }
    }

    @JvmStatic
    fun resourceToUri(resources: Resources, resID: Int): Uri {
        return try {
            (ContentResolver.SCHEME_ANDROID_RESOURCE + "://" +
                resources.getResourcePackageName(resID) + '/' +
                resources.getResourceTypeName(resID) + '/' +
                resources.getResourceEntryName(resID)).toUri()
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to convert resource $resID to URI", t)
            Uri.EMPTY
        }
    }

    @JvmStatic
    fun getMimeType(url: String, defaultMimeType: String?): String? {
        return try {
            val extension = MimeTypeMap.getFileExtensionFromUrl(url)
            if (extension != null) MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) else defaultMimeType
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to determine MIME type for url", t)
            defaultMimeType
        }
    }

    @JvmStatic
    fun createShortcut(ctx: Context, station: DataRadioStation, bitmap: Bitmap?): ShortcutInfo {
        val safeUuid = station.StationUuid.ifBlank { station.StreamUrl.hashCode().toString() }
        val safeLabel = station.Name.trim().ifEmpty { "Radio" }
        val playByUUIDintent = Intent(MediaSessionCallback.ACTION_PLAY_STATION_BY_UUID, null, ctx, ActivityMain::class.java)
            .putExtra(MediaSessionCallback.EXTRA_STATION_UUID, station.StationUuid)
        val builder = ShortcutInfo.Builder(ctx.applicationContext, ctx.packageName + "/" + safeUuid)
            .setShortLabel(safeLabel)
            .setIntent(playByUUIDintent)
        bitmap?.let {
            try {
                builder.setIcon(Icon.createWithBitmap(it))
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to attach shortcut icon for ${station.StationUuid}", t)
            }
        }
        return builder.build()
    }

    /**
     * Reports a click to the official radio-browser.info API to support their click count.
     * Fixed server: de1.api.radio-browser.info
     * Fire & Forget: No response needed, no stability impact on AMARadio.
     */
    @JvmStatic
    fun reportClickToOfficialApi(context: Context, httpClient: OkHttpClient, stationUuid: String) {
        if (stationUuid.isBlank() || stationUuid == "null") return

        try {
            val sharedPref = PreferenceManager.getDefaultSharedPreferences(context)
            val defaultEnabled = context.resources.getBoolean(R.bool.default_station_click_counter)
            if (!sharedPref.getBoolean("settings_station_click_counter", defaultEnabled)) {
                return
            }

            // Throttle check: Prevent duplicate reporting within the same window (e.g., rapid Play/Pause toggle)
            val now = System.currentTimeMillis()
            val lastReportTime = clickThrottleMap[stationUuid] ?: 0L
            if (now - lastReportTime < CLICK_THROTTLE_MS) {
                // Already reported this station recently, skip to avoid API spamming
                return
            }
            if (clickThrottleMap.size >= MAX_CLICK_THROTTLE_ENTRIES) {
                clickThrottleMap.entries.removeIf { now - it.value >= CLICK_THROTTLE_MS }
            }
            clickThrottleMap[stationUuid] = now

            val url = "https://de1.api.radio-browser.info/json/url/${Uri.encode(stationUuid)}"
            if (isDebug) Log.d("CLICK_REPORT", "Sending click to: $url")

            val request = Request.Builder()
                .url(url)
                .build()

            // Async enqueue (OkHttp internal thread pool)
            httpClient.newCall(request).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    // Ignore, fire and forget
                }
                override fun onResponse(call: Call, response: Response) {
                    // Important: Close response body to release resources
                    try {
                        response.close()
                    } catch (_: Throwable) {
                    }
                }
            })
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to report click for station $stationUuid", t)
        }
    }
}
