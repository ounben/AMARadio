package com.ounben.amaradio.favorites

import com.ounben.amaradio.station.DataRadioStation
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.StringReader
import java.io.StringWriter

class FavoritePlaylistM3UTest {

    private fun station(uuid: String, name: String, url: String): DataRadioStation =
        DataRadioStation(StationUuid = uuid, Name = name, StreamUrl = url)

    @Test
    fun `writeM3U and parseM3U roundtrip preserves AMARadio playlist id, name, and station order`() {
        val stations = listOf(
            station("uuid-1", "Radio Bob", "https://streams.radiobob.de/bob-live/mp3-192"),
            station("uuid-2", "SomaFM Groove Salad", "https://ice1.somafm.com/groovesalad-128-mp3")
        )
        val writer = StringWriter()

        FavoritePlaylistM3U.writeM3U(
            writer = writer,
            stations = stations,
            playlistId = "550e8400-e29b-41d4-a716-446655440000",
            playlistName = "Rock & Chill"
        )

        val output = writer.toString()
        assertTrue(output.startsWith("#EXTM3U\n"))
        assertTrue(output.contains("#PLAYLIST:Rock & Chill\n"))
        assertTrue(output.contains("#AMARADIO-PLAYLIST-ID:550e8400-e29b-41d4-a716-446655440000\n"))
        assertTrue(output.contains("#AMARADIO-PLAYLIST-NAME:Rock & Chill\n"))
        assertTrue(output.contains("#RADIOBROWSERUUID:uuid-1\n"))
        assertTrue(output.contains("#EXTINF:-1,Radio Bob\n"))

        val parsed = FavoritePlaylistM3U.parseM3U(StringReader(output))
        assertEquals("550e8400-e29b-41d4-a716-446655440000", parsed.amaradioPlaylistId)
        assertEquals("Rock & Chill", parsed.playlistName)
        assertEquals(2, parsed.entries.size)
        assertEquals("uuid-1", parsed.entries[0].uuid)
        assertEquals("Radio Bob", parsed.entries[0].title)
        assertEquals("https://streams.radiobob.de/bob-live/mp3-192", parsed.entries[0].streamUrl)
        assertEquals("uuid-2", parsed.entries[1].uuid)
        assertEquals("SomaFM Groove Salad", parsed.entries[1].title)
    }

    @Test
    fun `writeM3U without playlist metadata stays plain RadioDroid format`() {
        val stations = listOf(station("u1", "FIP", "https://icecast.radiofrance.fr/fip-midfi.mp3"))
        val writer = StringWriter()

        FavoritePlaylistM3U.writeM3U(writer = writer, stations = stations)

        val output = writer.toString()
        assertTrue(output.startsWith("#EXTM3U\n"))
        assertTrue(!output.contains("#PLAYLIST:"))
        assertTrue(!output.contains("#AMARADIO-PLAYLIST-ID:"))
        assertTrue(!output.contains("#AMARADIO-PLAYLIST-NAME:"))
        assertTrue(output.contains("#RADIOBROWSERUUID:u1\n"))
    }

    @Test
    fun `parseM3U reads RadioDroid and VLC playlists without AMARadio headers`() {
        val vlcM3u = "\uFEFF#EXTM3U\n#PLAYLIST:Jazz Favorites\n#EXTINF:-1,TSF Jazz\nhttps://tsfjazz.ice.infomaniak.ch/tsfjazz-high.mp3\n"
        val parsedVlc = FavoritePlaylistM3U.parseM3U(StringReader(vlcM3u))
        assertNull(parsedVlc.amaradioPlaylistId)
        assertEquals("Jazz Favorites", parsedVlc.playlistName)
        assertEquals(1, parsedVlc.entries.size)
        assertNull(parsedVlc.entries[0].uuid)
        assertEquals("TSF Jazz", parsedVlc.entries[0].title)
        assertEquals("https://tsfjazz.ice.infomaniak.ch/tsfjazz-high.mp3", parsedVlc.entries[0].streamUrl)

        val radioDroidM3u = "#EXTM3U\n#RADIOBROWSERUUID:rd-123\n#EXTINF:-1,Deutschlandfunk\nhttps://st01.sslstream.dlf.de/dlf/01/128/mp3/stream.mp3\n"
        val parsedRd = FavoritePlaylistM3U.parseM3U(StringReader(radioDroidM3u))
        assertNull(parsedRd.amaradioPlaylistId)
        assertNull(parsedRd.playlistName)
        assertEquals(1, parsedRd.entries.size)
        assertEquals("rd-123", parsedRd.entries[0].uuid)
        assertEquals("Deutschlandfunk", parsedRd.entries[0].title)
    }

    @Test
    fun `parseM3U rejects playlist id containing whitespace and sanitizes newlines on export`() {
        val writer = StringWriter()
        FavoritePlaylistM3U.writeM3U(
            writer = writer,
            stations = listOf(station("u1", "Line1\nLine2", "https://example.com/stream")),
            playlistId = "bad id with spaces",
            playlistName = "My\nList"
        )
        val output = writer.toString()
        assertTrue(!output.contains("#AMARADIO-PLAYLIST-ID:"))
        assertTrue(output.contains("#PLAYLIST:My List\n"))
        assertTrue(output.contains("#EXTINF:-1,Line1 Line2\n"))
    }

    @Test
    fun `filename helpers sanitize and extract playlist names cleanly`() {
        assertEquals("Rock_Classic_.m3u", FavoritePlaylistM3U.suggestExportFilename("Rock/Classic:"))
        assertEquals("playlist.m3u", FavoritePlaylistM3U.suggestExportFilename("   "))
        assertEquals("My Jazz", FavoritePlaylistM3U.extractPlaylistNameFromFilename("primary:Download/My Jazz.m3u"))
        assertEquals("My Jazz", FavoritePlaylistM3U.extractPlaylistNameFromFilename("primary:My Jazz.m3u"))
        assertEquals("My Jazz", FavoritePlaylistM3U.extractPlaylistNameFromFilename("My Jazz.M3U"))
        assertEquals("Chill", FavoritePlaylistM3U.extractPlaylistNameFromFilename("Chill.m3u8"))
        assertNull(FavoritePlaylistM3U.extractPlaylistNameFromFilename(".m3u"))
    }
}
