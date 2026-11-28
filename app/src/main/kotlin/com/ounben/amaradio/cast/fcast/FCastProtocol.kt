package com.ounben.amaradio.cast.fcast

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

object FCastOpcode {
    const val NONE = 0
    const val PLAY = 1
    const val PAUSE = 2
    const val RESUME = 3
    const val STOP = 4
    const val SEEK = 5
    const val PLAYBACK_UPDATE = 6
    const val VOLUME_UPDATE = 7
    const val SET_VOLUME = 8
    const val PLAYBACK_ERROR = 9
    const val SET_SPEED = 10
    const val VERSION = 11
    const val PING = 12
    const val PONG = 13
    const val INITIAL = 14
    const val PLAY_UPDATE = 15
}

enum class FCastPlaybackState(val code: Int) {
    IDLE(0),
    PLAYING(1),
    PAUSED(2);

    companion object {
        fun fromCode(code: Int): FCastPlaybackState =
            entries.firstOrNull { it.code == code } ?: IDLE
    }
}

data class FCastPacket(
    val opcode: Int,
    val body: String? = null
)

@Serializable
data class FCastVersionMessage(
    val version: Int
)

@Serializable
data class FCastInitialSenderMessage(
    val displayName: String? = null,
    val appName: String? = null,
    val appVersion: String? = null
)

@Serializable
data class FCastGenericMetadata(
    val type: Int = 0,
    val title: String? = null,
    val thumbnailUrl: String? = null
)

@Serializable
data class FCastPlayMessage(
    val container: String,
    val url: String? = null,
    val content: String? = null,
    val time: Double? = null,
    val volume: Double? = null,
    val speed: Double? = null,
    val headers: Map<String, String>? = null,
    val metadata: FCastGenericMetadata? = null
)

@Serializable
data class FCastSetVolumeMessage(
    val volume: Double
)

@Serializable
data class FCastPlaybackUpdateMessage(
    val generationTime: Long = 0L,
    val state: Int = 0,
    val time: Double? = null,
    val duration: Double? = null,
    val speed: Double? = null,
    val itemIndex: Int? = null
)

@Serializable
data class FCastVolumeUpdateMessage(
    val generationTime: Long = 0L,
    val volume: Double = 1.0
)

@Serializable
data class FCastPlaybackErrorMessage(
    val message: String = ""
)

object FCastProtocol {
    const val DEFAULT_PORT = 46899
    const val MDNS_SERVICE_TYPE = "_fcast._tcp."
    const val PROTOCOL_VERSION = 3
    const val MAX_PACKET_SIZE = 32_000
    private const val HEADER_SIZE_BYTES = 5

    @OptIn(ExperimentalSerializationApi::class)
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    fun encodePacket(opcode: Int, body: String? = null): ByteArray {
        val bodyBytes = body?.toByteArray(Charsets.UTF_8) ?: ByteArray(0)
        val packetSize = 1 + bodyBytes.size
        require(packetSize in 1..MAX_PACKET_SIZE) {
            "FCast packet size $packetSize out of allowed range 1..$MAX_PACKET_SIZE"
        }
        val buffer = ByteBuffer.allocate(4 + packetSize).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(packetSize)
        buffer.put((opcode and 0xFF).toByte())
        if (bodyBytes.isNotEmpty()) {
            buffer.put(bodyBytes)
        }
        return buffer.array()
    }

    inline fun <reified T> encodeJsonPacket(opcode: Int, payload: T): ByteArray {
        return encodePacket(opcode, json.encodeToString(payload))
    }

    /**
     * Reads one FCast packet from [input].
     * Returns null on clean EOF before reading the header.
     * Throws [IOException] on truncated streams or invalid packet sizes.
     */
    @Throws(IOException::class)
    fun readPacket(input: InputStream): FCastPacket? {
        val header = ByteArray(HEADER_SIZE_BYTES)
        val firstByte = input.read()
        if (firstByte == -1) return null
        header[0] = firstByte.toByte()
        readFully(input, header, 1, HEADER_SIZE_BYTES - 1)

        val size = ByteBuffer.wrap(header, 0, 4).order(ByteOrder.LITTLE_ENDIAN).int
        val opcode = header[4].toInt() and 0xFF
        if (size < 1 || size > MAX_PACKET_SIZE) {
            throw IOException("Invalid FCast packet size: $size (opcode=$opcode)")
        }

        val bodyLength = size - 1
        if (bodyLength == 0) {
            return FCastPacket(opcode = opcode, body = null)
        }

        val bodyBytes = ByteArray(bodyLength)
        readFully(input, bodyBytes, 0, bodyLength)
        return FCastPacket(opcode = opcode, body = String(bodyBytes, Charsets.UTF_8))
    }

    @Throws(IOException::class)
    private fun readFully(input: InputStream, buffer: ByteArray, offset: Int, length: Int) {
        var bytesRead = 0
        while (bytesRead < length) {
            val read = input.read(buffer, offset + bytesRead, length - bytesRead)
            if (read == -1) {
                throw EOFException("Unexpected EOF while reading FCast packet ($bytesRead/$length bytes)")
            }
            bytesRead += read
        }
    }

    fun detectMimeType(url: String, contentTypeHeader: String? = null): String {
        val normalizedHeader = contentTypeHeader
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase()
            ?.takeIf { it.isNotEmpty() && it != "application/octet-stream" }

        if (normalizedHeader != null) {
            when {
                normalizedHeader.contains("mpegurl") -> return "application/vnd.apple.mpegurl"
                normalizedHeader == "audio/aacp" || normalizedHeader == "audio/aac" -> return "audio/aac"
                normalizedHeader.startsWith("audio/") -> return normalizedHeader
                normalizedHeader == "application/ogg" -> return "audio/ogg"
            }
        }

        val cleanPath = url.substringBefore('?').substringBefore('#').lowercase()
        return when {
            cleanPath.endsWith(".m3u8") -> "application/vnd.apple.mpegurl"
            cleanPath.endsWith(".aac") || cleanPath.endsWith(".aacp") -> "audio/aac"
            cleanPath.endsWith(".ogg") || cleanPath.endsWith(".oga") || cleanPath.endsWith(".opus") -> "audio/ogg"
            cleanPath.endsWith(".flac") -> "audio/flac"
            cleanPath.endsWith(".m4a") || cleanPath.endsWith(".mp4") -> "audio/mp4"
            cleanPath.endsWith(".wav") -> "audio/wav"
            else -> "audio/mpeg"
        }
    }

    /**
     * Parses a manual endpoint like "192.168.1.50", "192.168.1.50:46899",
     * "[::1]:46899", or "receiver.local". Returns null if invalid.
     */
    fun parseManualEndpoint(rawInput: String): Pair<String, Int>? {
        val trimmed = rawInput.trim()
            .removePrefix("fcast://")
            .removePrefix("tcp://")
            .removePrefix("http://")
            .removePrefix("https://")
            .substringBefore('/')
            .trim()
        if (trimmed.isEmpty()) return null

        // IPv6 bracketed notation: [::1] or [::1]:46899
        if (trimmed.startsWith("[")) {
            val closeIdx = trimmed.indexOf(']')
            if (closeIdx <= 1) return null
            val host = trimmed.substring(1, closeIdx).trim()
            if (host.isEmpty()) return null
            val rest = trimmed.substring(closeIdx + 1)
            val port = if (rest.startsWith(":")) {
                rest.substring(1).toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            } else if (rest.isEmpty()) {
                DEFAULT_PORT
            } else {
                return null
            }
            return host to port
        }

        val colonCount = trimmed.count { it == ':' }
        if (colonCount == 1) {
            val idx = trimmed.indexOf(':')
            val host = trimmed.substring(0, idx).trim()
            val port = trimmed.substring(idx + 1).trim().toIntOrNull()
            if (host.isEmpty() || port == null || port !in 1..65535) return null
            return host to port
        }

        if (colonCount > 1) {
            // Raw unbracketed IPv6 address
            return trimmed to DEFAULT_PORT
        }

        if (trimmed.any { it.isWhitespace() }) return null
        return trimmed to DEFAULT_PORT
    }
}
