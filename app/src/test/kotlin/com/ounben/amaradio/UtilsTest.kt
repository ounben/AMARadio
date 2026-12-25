package com.ounben.amaradio

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class UtilsTest {
    @Test
    fun testUrlIndicatesHlsStream() {
        assert(Utils.urlIndicatesHlsStream("http://www.example.org/playlist.m3u8"))
        assert(Utils.urlIndicatesHlsStream("http://www.example.org/playlist.m3u8 # cool"))
        assert(Utils.urlIndicatesHlsStream("http://www.example.org/playlist.m3u8\n"))
        assert(Utils.urlIndicatesHlsStream("https://stream.revma.ihrhls.com/zc5260/hls.m3u8?streamid=5260"))
        assert(Utils.urlIndicatesHlsStream("http://www.example.org/playlist.m3u8?bitrate=256&z=43"))
        assert(Utils.urlIndicatesHlsStream("http://www.example.org/playlist.m3u8#0100"))
        assert(Utils.urlIndicatesHlsStream("http://www.example.org/playlist.m3u8#START"))
        assert(Utils.urlIndicatesHlsStream("http://www.example.org/m3u8playlist.m3u8"))

        assertFalse(Utils.urlIndicatesHlsStream("http://www.example.org/no.m3u8.m3u"))
        assertFalse(Utils.urlIndicatesHlsStream("http://www.example.org/playlist.m3u85"))
        assertFalse(Utils.urlIndicatesHlsStream("http://www.example.org/playlist.m3united"))
    }

    @Test
    fun testDefaultLoadIconsIsEnabled() {
        assertTrue(Utils.DEFAULT_LOAD_ICONS)
    }

    @Test
    fun testIsLocalAndRemoteIconUrl() {
        assertTrue(Utils.isLocalIconUrl("file:///data/user/0/app/files/station_icons/abc.jpg?t=1"))
        assertTrue(Utils.isLocalIconUrl("file:/data/station.jpg"))
        assertTrue(Utils.isLocalIconUrl("content://com.ounben.amaradio.stationicons/abc"))
        assertTrue(Utils.isLocalIconUrl("android.resource://com.ounben.amaradio/mipmap/ic_elgato_launcher"))
        assertFalse(Utils.isLocalIconUrl("https://example.org/logo.png"))
        assertFalse(Utils.isLocalIconUrl("http://example.org/logo.png"))
        assertFalse(Utils.isLocalIconUrl(""))
        assertFalse(Utils.isLocalIconUrl(null))

        assertTrue(Utils.isRemoteIconUrl("https://example.org/logo.png"))
        assertTrue(Utils.isRemoteIconUrl("HTTP://example.org/logo.png"))
        assertTrue(Utils.isRemoteIconUrl("  https://example.org/logo.png  "))
        assertFalse(Utils.isRemoteIconUrl("file:///data/logo.jpg"))
        assertFalse(Utils.isRemoteIconUrl("content://provider/logo"))
        assertFalse(Utils.isRemoteIconUrl(""))
        assertFalse(Utils.isRemoteIconUrl(null))
    }

    @Test
    fun testResolveEffectiveStationIconUrl_whenEnabled() {
        assertEquals(
            "https://example.org/logo.png",
            Utils.resolveEffectiveStationIconUrl("  https://example.org/logo.png  ", loadRemoteIcons = true)
        )
        assertEquals(
            "http://example.org/logo.png",
            Utils.resolveEffectiveStationIconUrl("http://example.org/logo.png", loadRemoteIcons = true)
        )
        assertEquals(
            "file:///data/station_icons/custom.jpg",
            Utils.resolveEffectiveStationIconUrl("file:///data/station_icons/custom.jpg", loadRemoteIcons = true)
        )
        assertNull(Utils.resolveEffectiveStationIconUrl(null, loadRemoteIcons = true))
        assertNull(Utils.resolveEffectiveStationIconUrl("   ", loadRemoteIcons = true))
        assertNull(Utils.resolveEffectiveStationIconUrl("null", loadRemoteIcons = true))
        assertNull(Utils.resolveEffectiveStationIconUrl("NULL", loadRemoteIcons = true))
    }

    @Test
    fun testResolveEffectiveStationIconUrl_whenDisabledBlocksRemoteButKeepsLocal() {
        assertNull(Utils.resolveEffectiveStationIconUrl("https://example.org/logo.png", loadRemoteIcons = false))
        assertNull(Utils.resolveEffectiveStationIconUrl("http://example.org/logo.png", loadRemoteIcons = false))
        assertNull(Utils.resolveEffectiveStationIconUrl("HTTPS://example.org/logo.png", loadRemoteIcons = false))
        assertNull(Utils.resolveEffectiveStationIconUrl("//example.org/logo.png", loadRemoteIcons = false))
        assertNull(Utils.resolveEffectiveStationIconUrl("ftp://example.org/logo.png", loadRemoteIcons = false))

        assertEquals(
            "file:///data/station_icons/custom.jpg?t=123",
            Utils.resolveEffectiveStationIconUrl("file:///data/station_icons/custom.jpg?t=123", loadRemoteIcons = false)
        )
        assertEquals(
            "content://com.android.providers.media/123",
            Utils.resolveEffectiveStationIconUrl("content://com.android.providers.media/123", loadRemoteIcons = false)
        )
        assertEquals(
            "android.resource://com.ounben.amaradio/mipmap/ic_elgato_launcher",
            Utils.resolveEffectiveStationIconUrl(
                "android.resource://com.ounben.amaradio/mipmap/ic_elgato_launcher",
                loadRemoteIcons = false
            )
        )
    }
}
