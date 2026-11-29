package com.ounben.amaradio.sync

import android.content.Context
import android.util.Log
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.RadioBrowserServerManager
import com.ounben.amaradio.station.DataRadioStation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

class DatabaseLoader(context: Context) {

    companion object {
        private const val TAG = "DatabaseLoader"
    }

    private val appContext = context.applicationContext ?: context
    private val app = appContext as? AMARadioApp
    private val client: OkHttpClient? get() = app?.httpClient

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /**
     * Fetches total station count from /json/stats
     */
    suspend fun getTotalStationCount(): Int? {
        val endpoint = "json/stats"
        val responseBody = executeWithRetryAndFailover(endpoint) ?: return null
        return try {
            val jsonElement = json.parseToJsonElement(responseBody)
            jsonElement.jsonObject["stations"]?.jsonPrimitive?.content?.toIntOrNull()
        } catch (t: Throwable) {
            Log.e(TAG, "Error parsing stats JSON", t)
            null
        }
    }

    /**
     * Fetches paginated stations chunk using /json/stations?limit=100&offset={offset}
     */
    suspend fun getStationsChunk(offset: Int, limit: Int = 100): List<DataRadioStation>? {
        val endpoint = "json/stations?limit=$limit&offset=$offset&hidebroken=true"
        val responseBody = executeWithRetryAndFailover(endpoint) ?: return null
        return parseStationsJson(responseBody)
    }

    /**
     * Fetches incremental changes using /json/stations/lastchange?offset={offset}&limit={limit}
     */
    suspend fun getStationsLastChange(offset: Int, limit: Int = 100): List<DataRadioStation>? {
        val endpoint = "json/stations/lastchange?offset=$offset&limit=$limit&hidebroken=true"
        val responseBody = executeWithRetryAndFailover(endpoint) ?: return null
        return parseStationsJson(responseBody)
    }

    private fun parseStationsJson(jsonString: String): List<DataRadioStation>? {
        return try {
            DataRadioStation.DecodeJson(jsonString)?.toList()
        } catch (t: Throwable) {
            Log.e(TAG, "Error decoding stations JSON chunk", t)
            null
        }
    }

    /**
     * Executes HTTP GET with up to 3 retries (backoff 1s, 2s, 4s) on primary server,
     * and automatically switches mid-stream to backup server radiobrowser.ounben.com if primary fails.
     */
    private suspend fun executeWithRetryAndFailover(relativeEndpoint: String): String? {
        val httpClient = client
        if (httpClient == null) {
            Log.e(TAG, "HTTP client unavailable for endpoint: $relativeEndpoint")
            return null
        }

        val servers = mutableListOf<String>()

        // 1. Primary server
        val primary = try {
            RadioBrowserServerManager.getCurrentServer() ?: "de1.api.radio-browser.info"
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to resolve primary RadioBrowser server, using fallback", t)
            "de1.api.radio-browser.info"
        }
        servers.add(primary)

        // 2. Backup / Mirror server
        val mirror = try {
            RadioBrowserServerManager.getMirrorServer() // radiobrowser.ounben.com
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to resolve mirror RadioBrowser server", t)
            null
        }
        if (!mirror.isNullOrBlank() && !servers.contains(mirror)) {
            servers.add(mirror)
        }

        for (server in servers) {
            var backoffMs = 1000L
            for (attempt in 1..3) {
                try {
                    val url = RadioBrowserServerManager.constructEndpoint(server, relativeEndpoint)
                    val userAgent = com.ounben.amaradio.Utils.getUserAgent(appContext)
                    val request = Request.Builder()
                        .url(url)
                        .header("User-Agent", userAgent)
                        .build()

                    httpClient.newCall(request).execute().use { res ->
                        if (res.isSuccessful) {
                            val body = res.body?.string()
                            if (!body.isNullOrBlank()) {
                                return body
                            }
                            Log.w(TAG, "Server $server returned empty body for $relativeEndpoint (Attempt $attempt/3)")
                        } else {
                            Log.w(TAG, "Server $server returned HTTP ${res.code} for $relativeEndpoint (Attempt $attempt/3)")
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IOException) {
                    Log.w(TAG, "Network IOException for $server (Attempt $attempt/3): ${e.message}")
                } catch (t: Throwable) {
                    Log.e(TAG, "Unexpected error calling $server for $relativeEndpoint (Attempt $attempt/3)", t)
                }

                if (attempt < 3) {
                    delay(backoffMs)
                    backoffMs *= 2 // 1s, 2s, 4s
                }
            }
            Log.w(TAG, "Server $server failed for $relativeEndpoint. Switching to next server...")
        }

        Log.e(TAG, "All servers failed for endpoint: $relativeEndpoint")
        return null
    }
}
