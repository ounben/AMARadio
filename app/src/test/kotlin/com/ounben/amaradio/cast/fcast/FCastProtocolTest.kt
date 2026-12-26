package com.ounben.amaradio.cast.fcast

import com.ounben.amaradio.cast.CastBackend
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

class FCastProtocolTest {

    @Test
    fun `encode and read empty body packet uses little endian size 1`() {
        val bytes = FCastProtocol.encodePacket(FCastOpcode.PING)
        assertEquals(5, bytes.size)
        // Little-endian uint32(1) = [0x01, 0x00, 0x00, 0x00], opcode = 12
        assertEquals(1.toByte(), bytes[0])
        assertEquals(0.toByte(), bytes[1])
        assertEquals(0.toByte(), bytes[2])
        assertEquals(0.toByte(), bytes[3])
        assertEquals(FCastOpcode.PING.toByte(), bytes[4])

        val decoded = FCastProtocol.readPacket(ByteArrayInputStream(bytes))
        assertNotNull(decoded)
        assertEquals(FCastOpcode.PING, decoded!!.opcode)
        assertNull(decoded.body)
    }

    @Test
    fun `encode and read PlayMessage preserves v3 metadata and omits nulls`() {
        val msg = FCastPlayMessage(
            container = "audio/mpeg",
            url = "https://stream.example.com/live.mp3",
            volume = 0.75,
            speed = 1.0,
            metadata = FCastGenericMetadata(
                title = "Test Radio FM",
                thumbnailUrl = "https://example.com/logo.png"
            )
        )
        val encoded = FCastProtocol.encodeJsonPacket(FCastOpcode.PLAY, msg)
        val decoded = FCastProtocol.readPacket(ByteArrayInputStream(encoded))
        assertNotNull(decoded)
        assertEquals(FCastOpcode.PLAY, decoded!!.opcode)
        val body = decoded.body!!
        assertTrue(body.contains("\"container\":\"audio/mpeg\""))
        assertTrue(body.contains("\"type\":0"))
        assertTrue(!body.contains("\"content\":null"))

        val parsed = FCastProtocol.json.decodeFromString<FCastPlayMessage>(body)
        assertEquals("audio/mpeg", parsed.container)
        assertEquals("https://stream.example.com/live.mp3", parsed.url)
        assertEquals(0.75, parsed.volume)
        assertEquals("Test Radio FM", parsed.metadata?.title)
        assertEquals("https://example.com/logo.png", parsed.metadata?.thumbnailUrl)
        assertEquals(0, parsed.metadata?.type)
    }

    @Test
    fun `readPacket rejects zero and oversized packet lengths`() {
        val zeroHeader = ByteBuffer.allocate(5).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(0)
            .put(FCastOpcode.PING.toByte())
            .array()
        assertThrows(IOException::class.java) {
            FCastProtocol.readPacket(ByteArrayInputStream(zeroHeader))
        }

        val oversizedHeader = ByteBuffer.allocate(5).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(FCastProtocol.MAX_PACKET_SIZE + 1)
            .put(FCastOpcode.PLAY.toByte())
            .array()
        assertThrows(IOException::class.java) {
            FCastProtocol.readPacket(ByteArrayInputStream(oversizedHeader))
        }
    }

    @Test
    fun `readPacket returns null on clean EOF`() {
        assertNull(FCastProtocol.readPacket(ByteArrayInputStream(ByteArray(0))))
    }

    @Test
    fun `playback and volume updates decode with unknown fields ignored`() {
        val playbackJson = """{"generationTime":1700000000,"state":1,"time":12.5,"extraField":true}"""
        val playback = FCastProtocol.json.decodeFromString<FCastPlaybackUpdateMessage>(playbackJson)
        assertEquals(FCastPlaybackState.PLAYING, FCastPlaybackState.fromCode(playback.state))
        assertEquals(12.5, playback.time)

        val volumeJson = """{"generationTime":1700000000,"volume":0.42}"""
        val volume = FCastProtocol.json.decodeFromString<FCastVolumeUpdateMessage>(volumeJson)
        assertEquals(0.42, volume.volume, 0.001)
    }

    @Test
    fun `detectMimeType handles headers and url extensions`() {
        assertEquals(
            "application/vnd.apple.mpegurl",
            FCastProtocol.detectMimeType("https://example.com/live", "application/vnd.apple.mpegurl; charset=utf-8")
        )
        assertEquals(
            "audio/aac",
            FCastProtocol.detectMimeType("https://example.com/live", "audio/aacp")
        )
        assertEquals(
            "application/vnd.apple.mpegurl",
            FCastProtocol.detectMimeType("https://example.com/stream/playlist.m3u8?token=abc")
        )
        assertEquals(
            "audio/ogg",
            FCastProtocol.detectMimeType("https://example.com/radio.ogg")
        )
        assertEquals(
            "audio/mpeg",
            FCastProtocol.detectMimeType("https://example.com/stream")
        )
    }

    @Test
    fun `parseManualEndpoint supports host, host port, ipv6 and rejects invalid input`() {
        assertEquals("192.168.1.50" to 46899, FCastProtocol.parseManualEndpoint("192.168.1.50"))
        assertEquals("192.168.1.50" to 12345, FCastProtocol.parseManualEndpoint("192.168.1.50:12345"))
        assertEquals("tv.local" to 46899, FCastProtocol.parseManualEndpoint("fcast://tv.local"))
        assertEquals("::1" to 46899, FCastProtocol.parseManualEndpoint("[::1]"))
        assertEquals("::1" to 47000, FCastProtocol.parseManualEndpoint("[::1]:47000"))
        assertNull(FCastProtocol.parseManualEndpoint(""))
        assertNull(FCastProtocol.parseManualEndpoint("192.168.1.50:99999"))
        assertNull(FCastProtocol.parseManualEndpoint("bad host"))
    }

    @Test
    fun `CastBackend resolves defaults and availability per flavor`() {
        assertEquals(CastBackend.GOOGLE_CAST, CastBackend.resolve(null, googleCastSupported = true))
        assertEquals(CastBackend.FCAST, CastBackend.resolve("fcast", googleCastSupported = true))
        assertEquals(CastBackend.NONE, CastBackend.resolve("none", googleCastSupported = true))
        assertEquals(CastBackend.FCAST, CastBackend.resolve(null, googleCastSupported = false))
        assertEquals(CastBackend.NONE, CastBackend.resolve("none", googleCastSupported = false))
        assertEquals(CastBackend.FCAST, CastBackend.resolve("google_cast", googleCastSupported = false))
        assertEquals(CastBackend.FCAST, CastBackend.resolve("upnp", googleCastSupported = false))
        assertEquals(CastBackend.GOOGLE_CAST, CastBackend.resolve("upnp", googleCastSupported = true))
    }

    @Test
    fun `FCastClient completes v3 handshake, play, ping-pong, updates and stop over loopback TCP`() {
        val server = java.net.ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1"))
        val receivedOpcodes = java.util.Collections.synchronizedList(mutableListOf<Int>())
        val receivedPlayBody = java.util.concurrent.atomic.AtomicReference<String?>(null)
        val serverDone = java.util.concurrent.CountDownLatch(1)

        val serverThread = Thread {
            try {
                server.accept().use { sock ->
                    val input = sock.getInputStream()
                    val output = sock.getOutputStream()

                    // 1. Expect Version from sender, reply with Version(3)
                    val versionPkt = FCastProtocol.readPacket(input)!!
                    receivedOpcodes.add(versionPkt.opcode)
                    output.write(FCastProtocol.encodeJsonPacket(FCastOpcode.VERSION, FCastVersionMessage(3)))
                    output.flush()

                    // 2. Expect Initial from sender
                    val initialPkt = FCastProtocol.readPacket(input)!!
                    receivedOpcodes.add(initialPkt.opcode)

                    // 3. Send Ping to sender and expect Pong
                    output.write(FCastProtocol.encodePacket(FCastOpcode.PING))
                    output.flush()

                    // 4. Read packets until STOP arrives (Pong, Play, SetVolume, Stop)
                    while (true) {
                        val pkt = FCastProtocol.readPacket(input) ?: break
                        receivedOpcodes.add(pkt.opcode)
                        if (pkt.opcode == FCastOpcode.PLAY) {
                            receivedPlayBody.set(pkt.body)
                            // Send PlaybackUpdate(Playing) & VolumeUpdate(0.6)
                            output.write(
                                FCastProtocol.encodeJsonPacket(
                                    FCastOpcode.PLAYBACK_UPDATE,
                                    FCastPlaybackUpdateMessage(generationTime = 1L, state = FCastPlaybackState.PLAYING.code)
                                )
                            )
                            output.write(
                                FCastProtocol.encodeJsonPacket(
                                    FCastOpcode.VOLUME_UPDATE,
                                    FCastVolumeUpdateMessage(generationTime = 2L, volume = 0.6)
                                )
                            )
                            output.flush()
                        } else if (pkt.opcode == FCastOpcode.STOP) {
                            break
                        }
                    }
                }
            } finally {
                server.close()
                serverDone.countDown()
            }
        }
        serverThread.start()

        val connectedLatch = java.util.concurrent.CountDownLatch(1)
        val playingLatch = java.util.concurrent.CountDownLatch(1)
        val volumeLatch = java.util.concurrent.CountDownLatch(1)
        val observedVolume = java.util.concurrent.atomic.AtomicReference<Float>(0f)

        val device = FCastDevice(id = "loopback", name = "Loopback TV", host = "127.0.0.1", port = server.localPort)
        val client = FCastClient(
            device = device,
            appVersion = "1.58-test",
            listener = object : FCastClient.Listener {
                override fun onConnected(device: FCastDevice) { connectedLatch.countDown() }
                override fun onPlaybackUpdate(state: FCastPlaybackState) {
                    if (state == FCastPlaybackState.PLAYING) playingLatch.countDown()
                }
                override fun onVolumeUpdate(volume: Float) {
                    observedVolume.set(volume)
                    volumeLatch.countDown()
                }
                override fun onPlaybackError(message: String) {}
                override fun onDisconnected(errorMessage: String?) {}
            }
        )

        client.connect()
        assertTrue(connectedLatch.await(3, java.util.concurrent.TimeUnit.SECONDS))

        client.play(
            url = "https://stream.example.com/radio.mp3",
            container = "audio/mpeg",
            title = "Loopback FM"
        )
        assertTrue(playingLatch.await(3, java.util.concurrent.TimeUnit.SECONDS))
        assertTrue(volumeLatch.await(3, java.util.concurrent.TimeUnit.SECONDS))
        assertEquals(0.6f, observedVolume.get(), 0.01f)

        client.setVolume(0.45)
        client.disconnect(sendStop = true)

        assertTrue(serverDone.await(3, java.util.concurrent.TimeUnit.SECONDS))
        assertTrue(receivedOpcodes.contains(FCastOpcode.VERSION))
        assertTrue(receivedOpcodes.contains(FCastOpcode.INITIAL))
        assertTrue(receivedOpcodes.contains(FCastOpcode.PONG))
        assertTrue(receivedOpcodes.contains(FCastOpcode.PLAY))
        assertTrue(receivedOpcodes.contains(FCastOpcode.STOP))
        assertTrue(receivedPlayBody.get()?.contains("Loopback FM") == true)
    }
}
