package com.ounben.amaradio.cast.fcast

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import com.ounben.amaradio.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed class FCastConnectionState {
    data object Disconnected : FCastConnectionState()
    data class Connecting(val device: FCastDevice) : FCastConnectionState()
    data class Connected(val device: FCastDevice) : FCastConnectionState()
    data class Error(val message: String) : FCastConnectionState()
}

class FCastManager private constructor(context: Context) {

    interface PlaybackCallback {
        fun onPlaybackStateChanged(state: FCastPlaybackState)
        fun onVolumeChanged(volume: Float)
        fun onPlaybackError(message: String)
    }

    private val appContext = context.applicationContext
    private val sharedPref = PreferenceManager.getDefaultSharedPreferences(appContext)
    private val discovery = FCastDiscovery(appContext)

    private val _isCasting = MutableStateFlow(false)
    val isCasting: StateFlow<Boolean> = _isCasting.asStateFlow()

    private val _connectedDevice = MutableStateFlow<FCastDevice?>(null)
    val connectedDevice: StateFlow<FCastDevice?> = _connectedDevice.asStateFlow()

    private val _connectionState = MutableStateFlow<FCastConnectionState>(FCastConnectionState.Disconnected)
    val connectionState: StateFlow<FCastConnectionState> = _connectionState.asStateFlow()

    private val _volume = MutableStateFlow(1.0f)
    val volume: StateFlow<Float> = _volume.asStateFlow()

    private val _playbackState = MutableStateFlow(FCastPlaybackState.IDLE)
    val playbackState: StateFlow<FCastPlaybackState> = _playbackState.asStateFlow()

    val discoveredDevices: StateFlow<List<FCastDevice>> = discovery.discoveredDevices
    val isScanning: StateFlow<Boolean> = discovery.isScanning

    @Volatile
    private var activeClient: FCastClient? = null

    @Volatile
    private var playbackCallback: PlaybackCallback? = null

    fun setPlaybackCallback(callback: PlaybackCallback?) {
        playbackCallback = callback
    }

    fun getLastManualHost(): String {
        return try {
            sharedPref.getString(PREF_LAST_MANUAL_HOST, "") ?: ""
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read last manual FCast host", e)
            ""
        }
    }

    fun startDiscovery() {
        try {
            discovery.startDiscovery()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start FCast discovery", e)
        }
    }

    fun stopDiscovery() {
        try {
            discovery.stopDiscovery()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to stop FCast discovery", e)
        }
    }

    fun clearError() {
        if (_connectionState.value is FCastConnectionState.Error) {
            _connectionState.value = FCastConnectionState.Disconnected
        }
    }

    fun connectManual(rawInput: String): Boolean {
        return try {
            val parsed = FCastProtocol.parseManualEndpoint(rawInput) ?: return false
            val (host, port) = parsed
            val trimmed = rawInput.trim()
            try {
                sharedPref.edit { putString(PREF_LAST_MANUAL_HOST, trimmed) }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to persist last manual FCast host", e)
            }
            val device = FCastDevice(
                id = "$host:$port",
                name = host,
                host = host,
                port = port,
                isManual = true
            )
            connect(device)
            true
        } catch (e: Exception) {
            Log.e(TAG, "connectManual failed for input='$rawInput'", e)
            false
        }
    }

    fun connect(device: FCastDevice) {
        synchronized(this) {
            try {
                try {
                    activeClient?.disconnect(sendStop = false)
                } catch (e: Exception) {
                    Log.w(TAG, "Error disconnecting previous FCast client", e)
                }
                activeClient = null
                _isCasting.value = false
                _connectedDevice.value = null
                _playbackState.value = FCastPlaybackState.IDLE
                _connectionState.value = FCastConnectionState.Connecting(device)

                val appVersion = try {
                    appContext.getString(R.string.version_name)
                } catch (_: Exception) {
                    "1.0"
                }

                lateinit var client: FCastClient
                client = FCastClient(
                    device = device,
                    appVersion = appVersion,
                    listener = object : FCastClient.Listener {
                        override fun onConnected(device: FCastDevice) {
                            if (activeClient !== client) return
                            Log.d(TAG, "Connected to FCast device: ${device.name} (${device.endpoint})")
                            _connectedDevice.value = device
                            _connectionState.value = FCastConnectionState.Connected(device)
                            _isCasting.value = true
                            try {
                                discovery.stopDiscovery()
                            } catch (e: Exception) {
                                Log.w(TAG, "Error stopping discovery on connect", e)
                            }
                        }

                        override fun onPlaybackUpdate(state: FCastPlaybackState) {
                            if (activeClient !== client) return
                            _playbackState.value = state
                            try {
                                playbackCallback?.onPlaybackStateChanged(state)
                            } catch (e: Exception) {
                                Log.e(TAG, "Error in playbackCallback.onPlaybackStateChanged", e)
                            }
                        }

                        override fun onVolumeUpdate(volume: Float) {
                            if (activeClient !== client) return
                            if (!volume.isFinite()) return
                            val clamped = volume.coerceIn(0f, 1f)
                            _volume.value = clamped
                            try {
                                playbackCallback?.onVolumeChanged(clamped)
                            } catch (e: Exception) {
                                Log.e(TAG, "Error in playbackCallback.onVolumeChanged", e)
                            }
                        }

                        override fun onPlaybackError(message: String) {
                            if (activeClient !== client) return
                            try {
                                playbackCallback?.onPlaybackError(message)
                            } catch (e: Exception) {
                                Log.e(TAG, "Error in playbackCallback.onPlaybackError", e)
                            }
                        }

                        override fun onDisconnected(errorMessage: String?) {
                            if (activeClient !== client) return
                            Log.d(TAG, "Disconnected from FCast device (error=$errorMessage)")
                            activeClient = null
                            _isCasting.value = false
                            _connectedDevice.value = null
                            _playbackState.value = FCastPlaybackState.IDLE
                            _connectionState.value = if (!errorMessage.isNullOrBlank()) {
                                FCastConnectionState.Error(errorMessage)
                            } else {
                                FCastConnectionState.Disconnected
                            }
                        }
                    }
                )
                activeClient = client
                client.connect()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to initiate FCast connection to ${device.endpoint}", e)
                activeClient = null
                _isCasting.value = false
                _connectedDevice.value = null
                _playbackState.value = FCastPlaybackState.IDLE
                _connectionState.value = FCastConnectionState.Error(e.message ?: "Connection failed")
            }
        }
    }

    fun disconnect(stopPlayback: Boolean = true) {
        synchronized(this) {
            val client = activeClient
            activeClient = null
            _isCasting.value = false
            _connectedDevice.value = null
            _playbackState.value = FCastPlaybackState.IDLE
            _connectionState.value = FCastConnectionState.Disconnected
            try {
                client?.disconnect(sendStop = stopPlayback)
            } catch (e: Exception) {
                Log.w(TAG, "Error during FCast disconnect", e)
            }
        }
    }

    fun play(
        url: String,
        container: String,
        title: String? = null,
        thumbnailUrl: String? = null
    ) {
        try {
            // Omit `volume` (null) on PLAY so the FCast receiver keeps its current volume
            // instead of being slammed to 100% before VOLUME_UPDATE arrives.
            // Explicit user volume changes are sent via setVolume().
            activeClient?.play(
                url = url,
                container = container,
                title = title,
                thumbnailUrl = thumbnailUrl,
                volume = null
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error sending FCast play", e)
        }
    }

    fun pause() {
        try {
            activeClient?.pause()
        } catch (e: Exception) {
            Log.w(TAG, "Error sending FCast pause", e)
        }
    }

    fun resume() {
        try {
            activeClient?.resume()
        } catch (e: Exception) {
            Log.w(TAG, "Error sending FCast resume", e)
        }
    }

    fun stop() {
        try {
            activeClient?.stop()
        } catch (e: Exception) {
            Log.w(TAG, "Error sending FCast stop", e)
        }
    }

    fun setVolume(volume: Float) {
        if (!volume.isFinite()) return
        try {
            val clamped = volume.coerceIn(0f, 1f)
            _volume.value = clamped
            activeClient?.setVolume(clamped.toDouble())
        } catch (e: Exception) {
            Log.w(TAG, "Error sending FCast setVolume", e)
        }
    }

    companion object {
        private const val TAG = "ama_fcast_manager"
        private const val PREF_LAST_MANUAL_HOST = "settings_fcast_last_host"

        @Volatile
        private var instance: FCastManager? = null

        fun getInstance(context: Context): FCastManager {
            return instance ?: synchronized(this) {
                instance ?: FCastManager(context).also { instance = it }
            }
        }
    }
}
