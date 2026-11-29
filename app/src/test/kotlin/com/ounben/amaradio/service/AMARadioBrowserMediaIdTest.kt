package com.ounben.amaradio.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AMARadioBrowserMediaIdTest {

    @Test
    fun `playlist station mediaId round-trips playlistId and stationUuid`() {
        val playlistId = "list_uuid_123"
        val stationUuid = "station-uuid-abc-456"

        val mediaId = AMARadioBrowser.buildPlaylistStationMediaId(playlistId, stationUuid)

        assertEquals(playlistId, AMARadioBrowser.playlistIdFromMediaId(mediaId))
        assertEquals(stationUuid, AMARadioBrowser.stationIdFromMediaId(mediaId))
    }

    @Test
    fun `stationIdFromMediaId preserves stationUuid containing underscores inside playlist mediaId`() {
        val playlistId = "my_playlist_1"
        val stationUuid = "custom_station_uuid_99"

        val mediaId = AMARadioBrowser.buildPlaylistStationMediaId(playlistId, stationUuid)

        assertEquals(playlistId, AMARadioBrowser.playlistIdFromMediaId(mediaId))
        assertEquals(stationUuid, AMARadioBrowser.stationIdFromMediaId(mediaId))
    }

    @Test
    fun `regular station mediaId returns null playlistId and valid stationUuid`() {
        val mediaId = AMARadioBrowser.LEAF_PREFIX + "960e57c5-0601-11e8-ae97-52543be04c81"

        assertNull(AMARadioBrowser.playlistIdFromMediaId(mediaId))
        assertEquals("960e57c5-0601-11e8-ae97-52543be04c81", AMARadioBrowser.stationIdFromMediaId(mediaId))
    }

    @Test
    fun `playlist folder mediaId returns null playlistId for leaf parser`() {
        val folderId = AMARadioBrowser.MEDIA_ID_PLAYLIST_PREFIX + "list-1"

        assertNull(AMARadioBrowser.playlistIdFromMediaId(folderId))
    }

    @Test
    fun `null or malformed mediaIds are handled safely`() {
        assertNull(AMARadioBrowser.playlistIdFromMediaId(null))
        assertNull(AMARadioBrowser.playlistIdFromMediaId(""))
        assertNull(AMARadioBrowser.playlistIdFromMediaId(AMARadioBrowser.PLAYLIST_LEAF_PREFIX + "no-separator"))
        assertNull(AMARadioBrowser.listIdFromMediaId(null))
        assertNull(AMARadioBrowser.listIdFromMediaId(""))
        assertNull(AMARadioBrowser.listIdFromMediaId(AMARadioBrowser.LIST_LEAF_PREFIX + "no-separator"))
        assertEquals("", AMARadioBrowser.stationIdFromMediaId(null))
    }

    @Test
    fun `list station mediaId round-trips local filter and stationUuid`() {
        val listId = AMARadioBrowser.MEDIA_ID_FILTER_PREFIX + "local"
        val stationUuid = "960e57c5-0601-11e8-ae97-52543be04c81"

        val mediaId = AMARadioBrowser.buildListStationMediaId(listId, stationUuid)

        assertEquals(listId, AMARadioBrowser.listIdFromMediaId(mediaId))
        assertEquals(stationUuid, AMARadioBrowser.stationIdFromMediaId(mediaId))
        assertNull(AMARadioBrowser.playlistIdFromMediaId(mediaId))
    }

    @Test
    fun `list station mediaId preserves underscores in filterId and stationUuid`() {
        val listId = AMARadioBrowser.MEDIA_ID_FILTER_PREFIX + "custom_filter_tab_1"
        val stationUuid = "custom_station_uuid_42"

        val mediaId = AMARadioBrowser.buildListStationMediaId(listId, stationUuid)

        assertEquals(listId, AMARadioBrowser.listIdFromMediaId(mediaId))
        assertEquals(stationUuid, AMARadioBrowser.stationIdFromMediaId(mediaId))
    }

    @Test
    fun `list station mediaId supports favorites history custom and search queries with separator`() {
        val cases = listOf(
            AMARadioBrowser.MEDIA_ID_MUSICS_FAVORITE to "fav-uuid-1",
            AMARadioBrowser.MEDIA_ID_MUSICS_HISTORY to "hist-uuid-2",
            AMARadioBrowser.MEDIA_ID_MUSICS_CUSTOM to "custom_uuid_3",
            (AMARadioBrowser.MEDIA_ID_SEARCH_PREFIX + "rock | jazz") to "search-uuid-4"
        )
        for ((listId, uuid) in cases) {
            val mediaId = AMARadioBrowser.buildListStationMediaId(listId, uuid)
            assertEquals(listId, AMARadioBrowser.listIdFromMediaId(mediaId))
            assertEquals(uuid, AMARadioBrowser.stationIdFromMediaId(mediaId))
        }
    }

    @Test
    fun `playlist mediaId returns null listId and folder mediaIds return null listId`() {
        val playlistMediaId = AMARadioBrowser.buildPlaylistStationMediaId("pl_1", "st_1")
        assertNull(AMARadioBrowser.listIdFromMediaId(playlistMediaId))
        assertNull(AMARadioBrowser.listIdFromMediaId(AMARadioBrowser.MEDIA_ID_FILTER_PREFIX + "local"))
        assertNull(AMARadioBrowser.listIdFromMediaId(AMARadioBrowser.LEAF_PREFIX + "st_1"))
    }

    @Test
    fun `resolvePlayableContentStyle defaults to list and switches to grid when configured`() {
        assertEquals(
            androidx.media3.session.MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
            AMARadioBrowser.resolvePlayableContentStyle(null)
        )
        assertEquals(
            androidx.media3.session.MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
            AMARadioBrowser.resolvePlayableContentStyle(AMARadioBrowser.ANDROID_AUTO_LAYOUT_LIST)
        )
        assertEquals(
            androidx.media3.session.MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
            AMARadioBrowser.resolvePlayableContentStyle("unknown")
        )
        assertEquals(
            androidx.media3.session.MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM,
            AMARadioBrowser.resolvePlayableContentStyle(AMARadioBrowser.ANDROID_AUTO_LAYOUT_GRID)
        )
    }
}
