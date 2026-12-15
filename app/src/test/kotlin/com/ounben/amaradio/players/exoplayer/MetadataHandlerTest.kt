package com.ounben.amaradio.players.exoplayer

import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.icy.IcyHeaders
import androidx.media3.extractor.metadata.icy.IcyInfo
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import com.ounben.amaradio.station.live.ShoutcastInfo
import com.ounben.amaradio.station.live.StreamLiveInfo
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@UnstableApi
internal class MetadataHandlerTest {

    @Test
    fun handleMetadata_extractsHlsId3Tit1AndTextJsonFrames() {
        val jsonPayload =
            """{"songInfo":{"show":{"prg_title":"Electric Ladyland"},"present":{"class":"Music","mus_art_name":"Lenny Kravitz","mus_sng_title":"Thinking of You","mus_sng_itunesalbumname":"5","mus_sng_itunescoverbig":"https://cloud.rtl.it/Song/600x600/lenny-kravitz-thinking-of-you-ujwvx.jpg"},"future":{"class":"Music","mus_art_name":"Kings of Leon","mus_sng_title":"Beautiful War"}}}"""

        val metadata = Metadata(
            TextInformationFrame("TIT1", null, listOf("LENNY KRAVITZ - THINKING OF YOU")),
            TextInformationFrame("TEXT", null, listOf(jsonPayload))
        )

        val emittedLive = mutableListOf<StreamLiveInfo>()
        val emittedShoutcast = mutableListOf<ShoutcastInfo>()

        MetadataHandler.handleMetadata(
            metadata = metadata,
            stationName = "Radiofreccia",
            onStreamLiveInfo = { emittedLive.add(it) },
            onShoutcastInfo = { emittedShoutcast.add(it) }
        )

        assertEquals(1, emittedLive.size)
        assertTrue(emittedShoutcast.isEmpty())
        val info = emittedLive.single()
        assertEquals("Lenny Kravitz", info.artist)
        assertEquals("Thinking of You", info.track)
        assertEquals("Lenny Kravitz - Thinking of You", info.title)
        assertEquals("5", info.album)
        assertEquals(
            "https://cloud.rtl.it/Song/600x600/lenny-kravitz-thinking-of-you-ujwvx.jpg",
            info.streamArtUrl
        )
    }

    @Test
    fun handleMetadata_extractsTit1AloneAndStandardTit2Tpe1() {
        val tit1Only = Metadata(
            TextInformationFrame("TIT1", null, listOf("THE DOORS - RIDERS ON THE STORM"))
        )
        val emittedTit1 = mutableListOf<StreamLiveInfo>()
        MetadataHandler.handleMetadata(
            metadata = tit1Only,
            stationName = "Classic FM",
            onStreamLiveInfo = { emittedTit1.add(it) },
            onShoutcastInfo = {}
        )
        assertEquals(1, emittedTit1.size)
        assertEquals("THE DOORS", emittedTit1[0].artist)
        assertEquals("RIDERS ON THE STORM", emittedTit1[0].track)

        val standardId3 = Metadata(
            TextInformationFrame("TPE1", null, listOf("Fleetwood Mac")),
            TextInformationFrame("TIT2", null, listOf("Dreams")),
            TextInformationFrame("TALB", null, listOf("Rumours"))
        )
        val emittedStd = mutableListOf<StreamLiveInfo>()
        MetadataHandler.handleMetadata(
            metadata = standardId3,
            stationName = "Classic FM",
            onStreamLiveInfo = { emittedStd.add(it) },
            onShoutcastInfo = {}
        )
        assertEquals(1, emittedStd.size)
        assertEquals("Fleetwood Mac", emittedStd[0].artist)
        assertEquals("Dreams", emittedStd[0].track)
        assertEquals("Rumours", emittedStd[0].album)
    }

    @Test
    fun handleMetadata_extractsTxxxJsonAndVorbisAndIgnoresIcyInfo() {
        val txxxMetadata = Metadata(
            TextInformationFrame(
                "TXXX",
                "nowPlaying",
                listOf("""{"artist":"Massive Attack","title":"Teardrop","album":"Mezzanine"}""")
            )
        )
        val emittedTxxx = mutableListOf<StreamLiveInfo>()
        MetadataHandler.handleMetadata(
            metadata = txxxMetadata,
            stationName = "TripHop FM",
            onStreamLiveInfo = { emittedTxxx.add(it) },
            onShoutcastInfo = {}
        )
        assertEquals(1, emittedTxxx.size)
        assertEquals("Massive Attack", emittedTxxx[0].artist)
        assertEquals("Teardrop", emittedTxxx[0].track)
        assertEquals("Mezzanine", emittedTxxx[0].album)

        val vorbisAndIcy = Metadata(
            IcyInfo(ByteArray(0), "Should Be Ignored - By Handler", null),
            IcyHeaders(128000, "Rock", "Station Name", null, true, 16000),
            VorbisComment("artist", "Radiohead"),
            VorbisComment("title", "Paranoid Android"),
            VorbisComment("album", "OK Computer")
        )
        val emittedVorbis = mutableListOf<StreamLiveInfo>()
        val emittedShoutcast = mutableListOf<ShoutcastInfo>()
        MetadataHandler.handleMetadata(
            metadata = vorbisAndIcy,
            stationName = "Station Name",
            onStreamLiveInfo = { emittedVorbis.add(it) },
            onShoutcastInfo = { emittedShoutcast.add(it) }
        )
        assertEquals(1, emittedVorbis.size)
        assertEquals("Radiohead", emittedVorbis[0].artist)
        assertEquals("Paranoid Android", emittedVorbis[0].track)
        assertEquals("OK Computer", emittedVorbis[0].album)
        assertEquals(1, emittedShoutcast.size)
        assertEquals(128, emittedShoutcast[0].bitrate)

        // Pure IcyInfo must NOT trigger onStreamLiveInfo
        val icyOnly = Metadata(IcyInfo(ByteArray(0), "Artist - Track", null))
        val emittedIcyOnly = mutableListOf<StreamLiveInfo>()
        val res = MetadataHandler.handleMetadata(
            metadata = icyOnly,
            stationName = "Test",
            onStreamLiveInfo = { emittedIcyOnly.add(it) },
            onShoutcastInfo = {}
        )
        assertNull(res)
        assertTrue(emittedIcyOnly.isEmpty())
    }

    @Test
    fun handleMediaMetadata_filtersStationNameAndSupportsWriterJsonFallback() {
        val stationEcho = MediaMetadata.Builder()
            .setTitle("Radiofreccia")
            .build()
        val emittedEcho = mutableListOf<StreamLiveInfo>()
        assertNull(
            MetadataHandler.handleMediaMetadata(stationEcho, "Radiofreccia") { emittedEcho.add(it) }
        )
        assertTrue(emittedEcho.isEmpty())

        val writerFallback = MediaMetadata.Builder()
            .setWriter("""{"songInfo":{"present":{"mus_art_name":"Nirvana","mus_sng_title":"Come As You Are"}}}""")
            .build()
        val emittedWriter = mutableListOf<StreamLiveInfo>()
        MetadataHandler.handleMediaMetadata(writerFallback, "Radiofreccia") { emittedWriter.add(it) }
        assertEquals(1, emittedWriter.size)
        assertEquals("Nirvana", emittedWriter[0].artist)
        assertEquals("Come As You Are", emittedWriter[0].track)
    }

    @Test
    fun handleMetadata_isolatesPerEntryErrorsAndStillExtractsSiblingFrames() {
        val metadata = Metadata(
            IcyHeaders(128000, "Rock", "Station Name", null, true, 16000),
            TextInformationFrame("TIT1", null, listOf("PEARL JAM - ALIVE"))
        )
        val emittedLive = mutableListOf<StreamLiveInfo>()

        MetadataHandler.handleMetadata(
            metadata = metadata,
            stationName = "Rock FM",
            onStreamLiveInfo = { emittedLive.add(it) },
            onShoutcastInfo = { throw RuntimeException("Simulated shoutcast failure") }
        )

        assertEquals(1, emittedLive.size)
        assertEquals("PEARL JAM", emittedLive[0].artist)
        assertEquals("ALIVE", emittedLive[0].track)
    }
}
