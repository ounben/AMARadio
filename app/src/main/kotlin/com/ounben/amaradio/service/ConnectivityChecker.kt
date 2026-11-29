package com.ounben.amaradio.service

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log
import com.ounben.amaradio.Utils

class ConnectivityChecker {
    enum class ConnectionType {
        NOT_METERED,
        METERED
    }

    fun interface ConnectivityCallback {
        fun onConnectivityChanged(connected: Boolean, connectionType: ConnectionType)
    }

    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var connectivityCallback: ConnectivityCallback? = null
    private var lastConnectionType: ConnectionType? = null

    fun startListening(context: Context, connectivityCallback: ConnectivityCallback) {
        this.connectivityCallback = connectivityCallback
        if (networkCallback != null) {
            return
        }
        try {
            lastConnectionType = getCurrentConnectionType(context)
            val attributedContext = Utils.getAttributedContext(context)
            val cm = attributedContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            connectivityManager = cm
            if (cm != null) {
                val callback = object : ConnectivityManager.NetworkCallback() {
                    override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                        try {
                            val connected = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                            val metered = !networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                            onConnectivityChanged(connected, if (metered) ConnectionType.METERED else ConnectionType.NOT_METERED)
                        } catch (t: Throwable) {
                            Log.w(TAG, "Failed to process network capabilities change", t)
                        }
                    }
                }
                cm.registerNetworkCallback(NetworkRequest.Builder().build(), callback)
                networkCallback = callback
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to start connectivity listener", t)
            networkCallback = null
        }
    }

    fun stopListening(context: Context) {
        connectivityCallback = null
        val callback = networkCallback ?: return
        networkCallback = null
        try {
            val cm = connectivityManager
                ?: (context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager)
            cm?.unregisterNetworkCallback(callback)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to unregister network callback", t)
        }
    }

    private fun onConnectivityChanged(connected: Boolean, connectionType: ConnectionType) {
        if (lastConnectionType == connectionType) {
            return
        }
        lastConnectionType = connectionType
        try {
            connectivityCallback?.onConnectivityChanged(connected, connectionType)
        } catch (t: Throwable) {
            Log.w(TAG, "ConnectivityCallback failed", t)
        }
    }

    companion object {
        private const val TAG = "ConnectivityChecker"

        @JvmStatic
        fun getCurrentConnectionType(context: Context): ConnectionType {
            return try {
                val attributedContext = Utils.getAttributedContext(context)
                val cm = attributedContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                if (cm?.isActiveNetworkMetered == true) ConnectionType.METERED else ConnectionType.NOT_METERED
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to determine current connection type", t)
                ConnectionType.NOT_METERED
            }
        }
    }
}
