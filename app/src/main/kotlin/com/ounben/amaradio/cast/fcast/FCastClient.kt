package com.ounben.amaradio.cast.fcast

import android.os.Build
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedInputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

class FCastClient(
    val device: FCastDevice,
    private val appVersion: String,
    private val listener: Listener
) {
    interface Listener {
        fun onConnected(device: FCastDevice)
        fun onPlaybackUpdate(state: FCastPlaybackState)
        fun onVolumeUpdate(volume: Float)
        fun onPlaybackError(message: String)
        fun onDisconnected(errorMessage: String?)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeMutex = Mutex()
    private val closed = AtomicBoolean(false)

    @Volatile
    private var socket: Socket? = null

    @Volatile
    private var outputStream: OutputStream? = null

    @Volatile
    private var negotiatedVersion: Int = FCastProtocol.PROTOCOL_VERSION

    @Volatile
    private var initialSent = false

    private val handshakeCompleted = CompletableDeferred<Unit>()
    private var readerJob: Job? = null
    private var keepAliveJob: Job? = null

    val isConnected: Boolean
        get() = !closed.get() && socket?.isConnected == true && socket?.isClosed == false

    fun connect() {
        scope.launch {
            try {
                Log.d(TAG, "Connecting to FCast receiver ${device.name} (${device.endpoint})")
                val sock = Socket()
                sock.connect(InetSocketAddress(device.host, device.port), CONNECT_TIMEOUT_MS)
                sock.tcpNoDelay = true
                socket = sock
                outputStream = sock.getOutputStream()

                if (closed.get()) {
                    closeSocketQuietly()
                    return@launch
                }

                // Send FCast protocol version handshake (v3 JSON; v4 receivers downgrade to v3)
                sendRaw(
                    FCastProtocol.encodeJsonPacket(
                        FCastOpcode.VERSION,
                        FCastVersionMessage(FCastProtocol.PROTOCOL_VERSION)
                    )
                )

                // Start reader loop so we receive the receiver's Version response and complete
                // the v3 Initial handshake BEFORE notifying onConnected (which may immediately send PLAY).
                startReaderLoop(sock)
                withTimeoutOrNull(HANDSHAKE_TIMEOUT_MS) {
                    handshakeCompleted.await()
                }
                if (closed.get()) return@launch

                listener.onConnected(device)
                startKeepAliveLoop()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to connect to ${device.endpoint}: ${e.message}", e)
                cleanupAndNotify(e.message ?: "Connection failed")
            }
        }
    }

    private fun startReaderLoop(sock: Socket) {
        readerJob = scope.launch {
            var disconnectReason: String? = null
            try {
                val input = BufferedInputStream(sock.getInputStream())
                while (isActive && !closed.get()) {
                    val packet = FCastProtocol.readPacket(input) ?: break
                    handleIncomingPacket(packet)
                }
            } catch (e: IOException) {
                if (!closed.get()) {
                    Log.w(TAG, "FCast read loop ended: ${e.message}")
                    disconnectReason = e.message
                }
            } catch (e: Exception) {
                if (!closed.get()) {
                    Log.e(TAG, "Unexpected error in FCast read loop", e)
                    disconnectReason = e.message
                }
            } finally {
                cleanupAndNotify(disconnectReason)
            }
        }
    }

    private fun startKeepAliveLoop() {
        keepAliveJob = scope.launch {
            while (isActive && !closed.get()) {
                delay(PING_INTERVAL_MS)
                if (!isConnected) break
                try {
                    sendRaw(FCastProtocol.encodePacket(FCastOpcode.PING))
                } catch (e: Exception) {
                    if (!closed.get()) {
                        Log.w(TAG, "FCast keepalive ping failed: ${e.message}")
                        cleanupAndNotify(e.message)
                    }
                    break
                }
            }
        }
    }

    private suspend fun handleIncomingPacket(packet: FCastPacket) {
        when (packet.opcode) {
            FCastOpcode.VERSION -> {
                val msg = packet.body?.let {
                    runCatching { FCastProtocol.json.decodeFromString<FCastVersionMessage>(it) }.getOrNull()
                }
                if (msg != null) {
                    negotiatedVersion = minOf(FCastProtocol.PROTOCOL_VERSION, msg.version)
                    Log.d(TAG, "FCast receiver version=${msg.version}, negotiated=$negotiatedVersion")
                    if (negotiatedVersion >= 3 && !initialSent) {
                        initialSent = true
                        sendRaw(
                            FCastProtocol.encodeJsonPacket(
                                FCastOpcode.INITIAL,
                                FCastInitialSenderMessage(
                                    displayName = Build.MODEL,
                                    appName = "AMARadio",
                                    appVersion = appVersion
                                )
                            )
                        )
                    }
                    handshakeCompleted.complete(Unit)
                }
            }

            FCastOpcode.PING -> {
                sendRaw(FCastProtocol.encodePacket(FCastOpcode.PONG))
            }

            FCastOpcode.PONG -> {
                // Keepalive acknowledged
            }

            FCastOpcode.PLAYBACK_UPDATE -> {
                val msg = packet.body?.let {
                    runCatching { FCastProtocol.json.decodeFromString<FCastPlaybackUpdateMessage>(it) }.getOrNull()
                }
                if (msg != null) {
                    val state = FCastPlaybackState.fromCode(msg.state)
                    Log.d(TAG, "FCast PlaybackUpdate: state=$state")
                    listener.onPlaybackUpdate(state)
                }
            }

            FCastOpcode.VOLUME_UPDATE -> {
                val msg = packet.body?.let {
                    runCatching { FCastProtocol.json.decodeFromString<FCastVolumeUpdateMessage>(it) }.getOrNull()
                }
                if (msg != null) {
                    val vol = msg.volume.toFloat().coerceIn(0f, 1f)
                    Log.d(TAG, "FCast VolumeUpdate: volume=$vol")
                    listener.onVolumeUpdate(vol)
                }
            }

            FCastOpcode.PLAYBACK_ERROR -> {
                val msg = packet.body?.let {
                    runCatching { FCastProtocol.json.decodeFromString<FCastPlaybackErrorMessage>(it) }.getOrNull()
                }
                val errorText = msg?.message.orEmpty()
                Log.e(TAG, "FCast PlaybackError: $errorText")
                listener.onPlaybackError(errorText)
            }

            FCastOpcode.INITIAL, FCastOpcode.PLAY_UPDATE -> {
                Log.d(TAG, "FCast received opcode=${packet.opcode}")
            }

            else -> {
                Log.d(TAG, "FCast ignoring unknown opcode=${packet.opcode}")
            }
        }
    }

    fun play(
        url: String,
        container: String,
        title: String? = null,
        thumbnailUrl: String? = null,
        volume: Double? = null
    ) {
        scope.launch {
            val resolvedThumbnail = thumbnailUrl?.trim()?.takeIf {
                it.startsWith("http://", ignoreCase = true) ||
                    it.startsWith("https://", ignoreCase = true)
            }
            val metadata = if (negotiatedVersion >= 3 && (!title.isNullOrBlank() || resolvedThumbnail != null)) {
                FCastGenericMetadata(
                    type = 0,
                    title = title?.takeIf { it.isNotBlank() },
                    thumbnailUrl = resolvedThumbnail
                )
            } else {
                null
            }
            val message = FCastPlayMessage(
                container = container,
                url = url,
                volume = if (negotiatedVersion >= 3) volume?.coerceIn(0.0, 1.0) else null,
                speed = if (negotiatedVersion >= 2) 1.0 else null,
                metadata = metadata
            )
            Log.d(TAG, "Sending FCast PLAY: url=$url, container=$container, title=$title, thumbnailUrl=$resolvedThumbnail")
            sendPacketSafe(FCastProtocol.encodeJsonPacket(FCastOpcode.PLAY, message))
        }
    }

    fun pause() {
        scope.launch {
            Log.d(TAG, "Sending FCast PAUSE")
            sendPacketSafe(FCastProtocol.encodePacket(FCastOpcode.PAUSE))
        }
    }

    fun resume() {
        scope.launch {
            Log.d(TAG, "Sending FCast RESUME")
            sendPacketSafe(FCastProtocol.encodePacket(FCastOpcode.RESUME))
        }
    }

    fun stop() {
        scope.launch {
            Log.d(TAG, "Sending FCast STOP")
            sendPacketSafe(FCastProtocol.encodePacket(FCastOpcode.STOP))
        }
    }

    fun setVolume(volume: Double) {
        scope.launch {
            val clamped = volume.coerceIn(0.0, 1.0)
            Log.d(TAG, "Sending FCast SET_VOLUME: $clamped")
            sendPacketSafe(
                FCastProtocol.encodeJsonPacket(
                    FCastOpcode.SET_VOLUME,
                    FCastSetVolumeMessage(clamped)
                )
            )
        }
    }

    fun disconnect(sendStop: Boolean = true) {
        if (!closed.compareAndSet(false, true)) return
        scope.launch {
            if (sendStop) {
                try {
                    sendRaw(FCastProtocol.encodePacket(FCastOpcode.STOP))
                } catch (_: Exception) {}
            }
            closeSocketQuietly()
            keepAliveJob?.cancel()
            readerJob?.cancel()
            listener.onDisconnected(null)
            scope.cancel()
        }
    }

    private suspend fun sendPacketSafe(bytes: ByteArray) {
        if (closed.get()) return
        try {
            sendRaw(bytes)
        } catch (e: Exception) {
            if (!closed.get()) {
                Log.e(TAG, "FCast send failed: ${e.message}", e)
                cleanupAndNotify(e.message)
            }
        }
    }

    private suspend fun sendRaw(bytes: ByteArray) {
        writeMutex.withLock {
            sendRawLocked(bytes)
        }
    }

    private fun sendRawLocked(bytes: ByteArray) {
        val out = outputStream ?: throw IOException("FCast socket output stream not open")
        out.write(bytes)
        out.flush()
    }

    private fun closeSocketQuietly() {
        try {
            outputStream?.close()
        } catch (_: Exception) {}
        outputStream = null
        try {
            socket?.close()
        } catch (_: Exception) {}
        socket = null
    }

    private fun cleanupAndNotify(errorMessage: String?) {
        if (!closed.compareAndSet(false, true)) return
        handshakeCompleted.complete(Unit)
        closeSocketQuietly()
        keepAliveJob?.cancel()
        listener.onDisconnected(errorMessage)
        scope.cancel()
    }

    companion object {
        private const val TAG = "ama_fcast_client"
        private const val CONNECT_TIMEOUT_MS = 5_000
        private const val HANDSHAKE_TIMEOUT_MS = 400L
        private const val PING_INTERVAL_MS = 15_000L
    }
}
