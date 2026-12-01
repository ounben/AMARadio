package com.ounben.amaradio

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.random.Random

object RadioBrowserServerManager {
    private const val TAG = "SRV"

    @Volatile
    private var currentServer: String? = null
    private val defaultServers = arrayOf(
        "de1.api.radio-browser.info",
        "de2.api.radio-browser.info"
    )

    /**
     * Non-blocking: Select a server if none is selected.
     */
    @JvmStatic
    suspend fun getCurrentServer(): String? = withContext(Dispatchers.Default) {
        if (currentServer.isNullOrBlank() && defaultServers.isNotEmpty()) {
            currentServer = defaultServers[0]
            Log.d(TAG, "Selected initial server: $currentServer")
        }
        currentServer
    }

    /**
     * Returns the list of hardcoded reliable servers.
     */
    @JvmStatic
    fun getServerList(forceRefresh: Boolean): Array<String> {
        return defaultServers.copyOf()
    }

    @JvmStatic
    fun setCurrentServer(newServer: String?) {
        currentServer = newServer?.trim()?.ifEmpty { null }
    }

    /**
     * Rotate to a different server from the list.
     */
    @JvmStatic
    fun rotateServer() {
        val oldServer = currentServer
        val list = defaultServers
        if (list.size > 1) {
            var nextServer = list[Random.nextInt(list.size)]
            var attempts = 0
            while (nextServer == oldServer && attempts < 10) {
                nextServer = list[Random.nextInt(list.size)]
                attempts++
            }
            currentServer = nextServer
            Log.d(TAG, "Rotated from $oldServer to $currentServer")
        }
    }

    @JvmStatic
    fun getMirrorServer(): String = "radiobrowser.ounben.com"

    @JvmStatic
    fun constructEndpoint(server: String, path: String): String {
        val cleanServer = server.trim().trimEnd('/')
        val cleanPath = path.trimStart('/')
        return "https://$cleanServer/$cleanPath"
    }
}
