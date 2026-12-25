package com.ounben.amaradio.station

import android.content.Context
import android.content.pm.ShortcutInfo
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.os.Parcelable
import android.text.TextUtils
import android.util.Log
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.transform.RoundedCornersTransformation
import com.ounben.amaradio.CountryCodeDictionary
import com.ounben.amaradio.R
import com.ounben.amaradio.StationSaveManager
import com.ounben.amaradio.Utils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.parcelize.IgnoredOnParcel
import kotlinx.parcelize.Parcelize
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.decodeToSequence
import okhttp3.OkHttpClient

@Serializable
@Parcelize
data class DataRadioStation(
    @SerialName("name") var Name: String = "",
    @SerialName("stationuuid") var StationUuid: String = "",
    @SerialName("changeuuid") var ChangeUuid: String = "",
    @SerialName("url") var StreamUrl: String = "",
    @SerialName("homepage") var HomePageUrl: String = "",
    @SerialName("favicon") var IconUrl: String = "",
    @SerialName("country") var Country: String = "",
    @SerialName("countrycode") var CountryCode: String = "",
    @SerialName("state") var State: String = "",
    @SerialName("tags") var TagsAll: String = "",
    @SerialName("language") var Language: String = "",
    @SerialName("clickcount") var ClickCount: Int = 0,
    @SerialName("clicktrend") var ClickTrend: Int = 0,
    @SerialName("votes") var Votes: Int = 0,
    @SerialName("bitrate") var Bitrate: Int = 0,
    @SerialName("codec") var Codec: String = "",
    @SerialName("hls") var Hls: Int = 0,
    @SerialName("lastchangetime") var LastChangeTime: String = "",
    @SerialName("creation") var Creation: String = "",
    @SerialName("lastcheckok") var LastCheckOK: Int = 1,
    @SerialName("lastcheckoktime") var LastCheckOkTime: String = ""
) : Parcelable {

    @IgnoredOnParcel @Transient var RefreshRetryCount: Int = 0
    @IgnoredOnParcel @Transient var Working: Boolean = true
    @IgnoredOnParcel @Transient var playableUrl: String? = null

    @IgnoredOnParcel
    @Transient var queue: StationSaveManager? = null

    @IgnoredOnParcel
    @Transient private var shortDetailsCache: String? = null
    @IgnoredOnParcel
    @Transient private var longDetailsCache: String? = null

    fun getShortDetails(context: Context): String {
        shortDetailsCache?.let { return it }
        val list: MutableList<String?> = ArrayList()
        if (!TextUtils.isEmpty(Language)) {
            list.add(Language)
        }
        if (Bitrate > 0) {
            list.add("$Bitrate kbps")
        }
        if (!TextUtils.isEmpty(Codec)) {
            list.add(Codec)
        }
        if (ClickCount > 0) {
            try {
                list.add(context.getString(R.string.station_details_clicks, ClickCount))
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to format click count", t)
            }
        }
        if (Votes > 0) {
            try {
                list.add(context.getString(R.string.station_details_votes, Votes))
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to format vote count", t)
            }
        }
        val result = TextUtils.join(" | ", list)
        shortDetailsCache = result
        return result
    }

    fun getLongDetails(context: Context): String {
        longDetailsCache?.let { return it }
        val list: MutableList<String?> = ArrayList()
        if (!TextUtils.isEmpty(Language)) {
            list.add(Language)
        }
        if (Bitrate > 0) {
            list.add("$Bitrate kbps")
        }
        if (!TextUtils.isEmpty(Codec)) {
            list.add(Codec)
        }
        if (ClickCount > 0) {
            try {
                list.add(context.getString(R.string.station_details_clicks, ClickCount))
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to format click count", t)
            }
        }
        if (Votes > 0) {
            try {
                list.add(context.getString(R.string.station_details_votes, Votes))
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to format vote count", t)
            }
        }
        if (!TextUtils.isEmpty(CountryCode)) {
            val localizedCountry = try {
                CountryCodeDictionary.instance.getCountryByCode(CountryCode)
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to resolve country code '$CountryCode'", t)
                null
            }
            if (!localizedCountry.isNullOrEmpty()) {
                list.add(localizedCountry)
            } else if (!TextUtils.isEmpty(Country)) {
                list.add(Country)
            }
        } else if (!TextUtils.isEmpty(Country)) {
            list.add(Country)
        }
        if (!TextUtils.isEmpty(State)) {
            list.add(State)
        }
        val result = TextUtils.join(" | ", list)
        longDetailsCache = result
        return result
    }

    fun hasIcon(): Boolean {
        return !TextUtils.isEmpty(IconUrl)
    }

    suspend fun refresh(httpClient: OkHttpClient, context: Context): Boolean {
        if (StationUuid.isBlank()) return false
        RefreshRetryCount++
        return try {
            val result = Utils.getStationByUuid(httpClient, context, StationUuid)
            if (result != null) {
                copyPropertiesFrom(result)
                RefreshRetryCount = 0
                true
            } else {
                false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to refresh station $StationUuid", t)
            false
        }
    }

    fun hasValidUuid(): Boolean {
        return !TextUtils.isEmpty(StationUuid) && StationUuid != "null"
    }

    /**
     * Creates a lightweight copy of the station for IPC (Binder) transport.
     * Prevents TransactionTooLargeException with large metadata or Chinese characters.
     */
    fun getLightweightCopy(): DataRadioStation {
        val copy = DataRadioStation(
            Name = this.Name,
            StationUuid = this.StationUuid,
            StreamUrl = this.StreamUrl,
            IconUrl = this.IconUrl,
            CountryCode = this.CountryCode
        )
        copy.queue = this.queue
        return copy
    }

    fun copyPropertiesFrom(other: DataRadioStation) {
        Name = other.Name
        StationUuid = other.StationUuid
        ChangeUuid = other.ChangeUuid
        StreamUrl = other.StreamUrl
        HomePageUrl = other.HomePageUrl
        IconUrl = other.IconUrl
        Country = other.Country
        CountryCode = other.CountryCode
        State = other.State
        TagsAll = other.TagsAll
        Language = other.Language
        ClickCount = other.ClickCount
        ClickTrend = other.ClickTrend
        Votes = other.Votes
        Bitrate = other.Bitrate
        Codec = other.Codec
        LastChangeTime = other.LastChangeTime
        Creation = other.Creation
        LastCheckOkTime = other.LastCheckOkTime
    }

    fun interface ShortcutReadyListener {
        fun onShortcutReadyListener(shortcut: ShortcutInfo)
    }

    fun prepareShortcut(context: Context, cb: ShortcutReadyListener) {
        if (Name.isBlank() || StationUuid.isBlank()) return
        val appContext = context.applicationContext ?: context
        shortcutScope.launch {
            try {
                val effectiveIconUrl = Utils.resolveEffectiveStationIconUrl(appContext, IconUrl)
                val url = effectiveIconUrl
                    ?: Utils.resourceToUri(appContext.resources, R.mipmap.ic_elgato_launcher).toString()

                val request = ImageRequest.Builder(appContext)
                    .data(url)
                    .error(R.mipmap.ic_elgato_launcher)
                    .size(128, 128)
                    .transformations(RoundedCornersTransformation(12f))
                    .build()

                val imageResult = appContext.imageLoader.execute(request)
                if (imageResult is SuccessResult) {
                    val bitmap = (imageResult.drawable as? BitmapDrawable)?.bitmap
                        ?.takeUnless { it.isRecycled }
                    if (bitmap != null && Build.VERSION.SDK_INT >= 25) {
                        val shortcut = Utils.createShortcut(appContext, this@DataRadioStation, bitmap)
                        withContext(Dispatchers.Main) {
                            try {
                                cb.onShortcutReadyListener(shortcut)
                            } catch (t: Throwable) {
                                Log.w(TAG, "ShortcutReadyListener callback failed for '$Name'", t)
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to prepare shortcut for '$Name' ($StationUuid)", t)
            }
        }
    }

    companion object {
        private const val TAG = "DATAStation"
        const val MAX_REFRESH_RETRIES = 16
        const val RADIO_STATION_LOCAL_INFO_CHAGED = "com.ounben.amaradio.radiostation.changed"
        const val RADIO_STATION_UUID = "UUID"

        private val shortcutExceptionHandler = CoroutineExceptionHandler { _, throwable ->
            Log.e(TAG, "Unhandled coroutine error in DataRadioStation shortcutScope", throwable)
        }
        private val shortcutScope = CoroutineScope(Dispatchers.IO + SupervisorJob() + shortcutExceptionHandler)

        private val jsonConfig = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            encodeDefaults = true
        }

        @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
        @JvmStatic
        fun DecodeJsonSequence(stream: java.io.InputStream): Sequence<DataRadioStation> {
            return jsonConfig.decodeToSequence<DataRadioStation>(
                stream,
                kotlinx.serialization.json.DecodeSequenceMode.ARRAY_WRAPPED
            )
        }

        @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
        @JvmStatic
        fun DecodeJsonStream(stream: java.io.InputStream): List<DataRadioStation>? {
            return try {
                jsonConfig.decodeFromStream<List<DataRadioStation>>(stream)
            } catch (t: Throwable) {
                Log.e(TAG, "DecodeJsonStream exception: ", t)
                null
            }
        }

        @JvmStatic
        fun DecodeJson(json: String?): List<DataRadioStation>? {
            if (json == null) return null
            val trimmedJson = json.trim()
            if (!trimmedJson.startsWith("[")) {
                if (trimmedJson.startsWith("<!DOCTYPE", ignoreCase = true) || trimmedJson.startsWith("<html", ignoreCase = true)) {
                    Log.w(TAG, "DecodeJson: Received HTML instead of JSON.")
                } else {
                    Log.e(TAG, "DecodeJson: Invalid JSON format (not an array)")
                }
                return null
            }
            return try {
                jsonConfig.decodeFromString<List<DataRadioStation>>(trimmedJson)
            } catch (t: Throwable) {
                Log.e(TAG, "DecodeJson exception: ", t)
                null
            }
        }
    }
}
