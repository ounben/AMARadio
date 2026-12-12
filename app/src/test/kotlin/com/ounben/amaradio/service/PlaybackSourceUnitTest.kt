package com.ounben.amaradio.service

import com.ounben.amaradio.station.DataRadioStation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackSourceUnitTest {

    private fun station(uuid: String, name: String = "Station $uuid") = DataRadioStation(
        StationUuid = uuid,
        Name = name,
        StreamUrl = "https://example.com/$uuid.mp3"
    )

    @Test
    fun resolveRestoreDecision_returnsNullInClassicHistoryMode() {
        val fav = station("fav-1")
        val hist = station("fav-1")

        val result = PlaybackSource.resolveRestoreDecision(
            isSourceMode = false,
            lastUuid = "fav-1",
            lastSource = PlaybackSource.SOURCE_FAVORITES,
            lastPlaylistId = null,
            findFavorite = { fav },
            findHistory = { hist },
            findCustom = { null }
        )

        assertNull(result)
    }

    @Test
    fun resolveRestoreDecision_restoresRecordedFavoritesSourceOverHistory() {
        val fav = station("s1", "Fav Copy")
        val hist = station("s1", "History Copy")

        val result = PlaybackSource.resolveRestoreDecision(
            isSourceMode = true,
            lastUuid = "s1",
            lastSource = PlaybackSource.SOURCE_FAVORITES,
            lastPlaylistId = null,
            findFavorite = { if (it == "s1") fav else null },
            findHistory = { if (it == "s1") hist else null },
            findCustom = { null }
        )

        assertEquals(PlaybackSource.RestoreDecision.ManagedList(fav, PlaybackSource.SkipSource.FAVORITES), result)
    }

    @Test
    fun resolveRestoreDecision_restoresRecordedPlaylistWithPlaylistId() {
        val fav = station("s1")
        val hist = station("s1")

        val result = PlaybackSource.resolveRestoreDecision(
            isSourceMode = true,
            lastUuid = "s1",
            lastSource = PlaybackSource.SOURCE_PLAYLIST,
            lastPlaylistId = "pl-42",
            findFavorite = { if (it == "s1") fav else null },
            findHistory = { if (it == "s1") hist else null },
            findCustom = { null }
        )

        assertEquals(PlaybackSource.RestoreDecision.Playlist(fav, "pl-42"), result)
    }

    @Test
    fun resolveRestoreDecision_playlistStationRemovedFromFavoritesFallsBackToHistory() {
        val hist = station("s1")

        val result = PlaybackSource.resolveRestoreDecision(
            isSourceMode = true,
            lastUuid = "s1",
            lastSource = PlaybackSource.SOURCE_PLAYLIST,
            lastPlaylistId = "pl-42",
            findFavorite = { null },
            findHistory = { if (it == "s1") hist else null },
            findCustom = { null }
        )

        assertEquals(PlaybackSource.RestoreDecision.ManagedList(hist, PlaybackSource.SkipSource.HISTORY), result)
    }

    @Test
    fun resolveRestoreDecision_restoresCustomStationSource() {
        val custom = station("c1")
        val hist = station("c1")

        val result = PlaybackSource.resolveRestoreDecision(
            isSourceMode = true,
            lastUuid = "c1",
            lastSource = PlaybackSource.SOURCE_CUSTOM,
            lastPlaylistId = null,
            findFavorite = { null },
            findHistory = { if (it == "c1") hist else null },
            findCustom = { if (it == "c1") custom else null }
        )

        assertEquals(PlaybackSource.RestoreDecision.ManagedList(custom, PlaybackSource.SkipSource.CUSTOM), result)
    }

    @Test
    fun resolveRestoreDecision_otherSourcePrefersHistoryThenFavoritesThenCustom() {
        val fav = station("s1")
        val hist = station("s1")

        val fromHistory = PlaybackSource.resolveRestoreDecision(
            isSourceMode = true,
            lastUuid = "s1",
            lastSource = PlaybackSource.SOURCE_OTHER,
            lastPlaylistId = null,
            findFavorite = { fav },
            findHistory = { hist },
            findCustom = { null }
        )
        assertEquals(PlaybackSource.RestoreDecision.ManagedList(hist, PlaybackSource.SkipSource.HISTORY), fromHistory)

        val fromFavorites = PlaybackSource.resolveRestoreDecision(
            isSourceMode = true,
            lastUuid = "s1",
            lastSource = PlaybackSource.SOURCE_OTHER,
            lastPlaylistId = null,
            findFavorite = { fav },
            findHistory = { null },
            findCustom = { null }
        )
        assertEquals(PlaybackSource.RestoreDecision.ManagedList(fav, PlaybackSource.SkipSource.FAVORITES), fromFavorites)
    }

    @Test
    fun resolveRestoreDecision_returnsNullWhenUuidMissingOrStationDeletedEverywhere() {
        assertNull(
            PlaybackSource.resolveRestoreDecision(
                isSourceMode = true,
                lastUuid = "",
                lastSource = PlaybackSource.SOURCE_FAVORITES,
                lastPlaylistId = null,
                findFavorite = { station("x") },
                findHistory = { station("x") },
                findCustom = { station("x") }
            )
        )
        assertNull(
            PlaybackSource.resolveRestoreDecision(
                isSourceMode = true,
                lastUuid = "missing",
                lastSource = PlaybackSource.SOURCE_FAVORITES,
                lastPlaylistId = null,
                findFavorite = { null },
                findHistory = { null },
                findCustom = { null }
            )
        )
    }

    @Test
    fun resolveFallbackSkipSource_historyModeUsesClassicHistoryOrFavoritesFallback() {
        assertEquals(
            PlaybackSource.SkipSource.HISTORY,
            PlaybackSource.resolveFallbackSkipSource(
                isSourceMode = false,
                inFavorites = true,
                inHistory = false,
                inCustom = true,
                historyNotEmpty = true
            )
        )
        assertEquals(
            PlaybackSource.SkipSource.FAVORITES,
            PlaybackSource.resolveFallbackSkipSource(
                isSourceMode = false,
                inFavorites = false,
                inHistory = false,
                inCustom = true,
                historyNotEmpty = false
            )
        )
    }

    @Test
    fun resolveFallbackSkipSource_sourceModePrefersContainingListInOrder() {
        assertEquals(
            PlaybackSource.SkipSource.FAVORITES,
            PlaybackSource.resolveFallbackSkipSource(
                isSourceMode = true,
                inFavorites = true,
                inHistory = true,
                inCustom = true,
                historyNotEmpty = true
            )
        )
        assertEquals(
            PlaybackSource.SkipSource.HISTORY,
            PlaybackSource.resolveFallbackSkipSource(
                isSourceMode = true,
                inFavorites = false,
                inHistory = true,
                inCustom = true,
                historyNotEmpty = true
            )
        )
        assertEquals(
            PlaybackSource.SkipSource.CUSTOM,
            PlaybackSource.resolveFallbackSkipSource(
                isSourceMode = true,
                inFavorites = false,
                inHistory = false,
                inCustom = true,
                historyNotEmpty = true
            )
        )
        assertEquals(
            PlaybackSource.SkipSource.HISTORY,
            PlaybackSource.resolveFallbackSkipSource(
                isSourceMode = true,
                inFavorites = false,
                inHistory = false,
                inCustom = false,
                historyNotEmpty = true
            )
        )
        assertTrue(
            PlaybackSource.resolveFallbackSkipSource(
                isSourceMode = true,
                inFavorites = false,
                inHistory = false,
                inCustom = false,
                historyNotEmpty = false
            ) == PlaybackSource.SkipSource.FAVORITES
        )
    }

    @Test
    fun resolveRestoreDecision_restoresRecordedFilterListEvenWithoutHistoryOrFavorites() {
        val f1 = station("f1", "Alpha")
        val f2 = station("f2", "Beta")
        val filterList = listOf(f1, f2)

        val result = PlaybackSource.resolveRestoreDecision(
            isSourceMode = true,
            lastUuid = "f2",
            lastSource = PlaybackSource.SOURCE_FILTER,
            lastPlaylistId = null,
            findFavorite = { null },
            findHistory = { null },
            findCustom = { null },
            lastFilterId = "filter-tab-1",
            findFilterStations = { id -> if (id == "filter-tab-1") filterList else emptyList() }
        )

        assertEquals(PlaybackSource.RestoreDecision.Filter(f2, "filter-tab-1", filterList), result)
    }

    @Test
    fun resolveRestoreDecision_prefersFilterListOverHistoryWhenRecordedFromFilter() {
        val filterStation = station("s1", "Filter Copy")
        val histStation = station("s1", "History Copy")
        val filterList = listOf(filterStation, station("s2"))

        val result = PlaybackSource.resolveRestoreDecision(
            isSourceMode = true,
            lastUuid = "s1",
            lastSource = PlaybackSource.SOURCE_FILTER,
            lastPlaylistId = null,
            findFavorite = { null },
            findHistory = { if (it == "s1") histStation else null },
            findCustom = { null },
            lastFilterId = PlaybackSource.FILTER_ID_LOCAL,
            findFilterStations = { id -> if (id == PlaybackSource.FILTER_ID_LOCAL) filterList else emptyList() }
        )

        assertEquals(
            PlaybackSource.RestoreDecision.Filter(filterStation, PlaybackSource.FILTER_ID_LOCAL, filterList),
            result
        )
    }

    @Test
    fun resolveRestoreDecision_deletedOrChangedFilterFallsBackToHistory() {
        val histStation = station("s1")

        val deletedFilter = PlaybackSource.resolveRestoreDecision(
            isSourceMode = true,
            lastUuid = "s1",
            lastSource = PlaybackSource.SOURCE_FILTER,
            lastPlaylistId = null,
            findFavorite = { null },
            findHistory = { if (it == "s1") histStation else null },
            findCustom = { null },
            lastFilterId = "deleted-tab",
            findFilterStations = { emptyList() }
        )
        assertEquals(
            PlaybackSource.RestoreDecision.ManagedList(histStation, PlaybackSource.SkipSource.HISTORY),
            deletedFilter
        )

        val stationNoLongerMatches = PlaybackSource.resolveRestoreDecision(
            isSourceMode = true,
            lastUuid = "s1",
            lastSource = PlaybackSource.SOURCE_FILTER,
            lastPlaylistId = null,
            findFavorite = { null },
            findHistory = { if (it == "s1") histStation else null },
            findCustom = { null },
            lastFilterId = "tab-1",
            findFilterStations = { listOf(station("other")) }
        )
        assertEquals(
            PlaybackSource.RestoreDecision.ManagedList(histStation, PlaybackSource.SkipSource.HISTORY),
            stationNoLongerMatches
        )
    }

    @Test
    fun resolveRestoreDecision_filterSourceReturnsNullInClassicHistoryMode() {
        val f1 = station("f1")

        val result = PlaybackSource.resolveRestoreDecision(
            isSourceMode = false,
            lastUuid = "f1",
            lastSource = PlaybackSource.SOURCE_FILTER,
            lastPlaylistId = null,
            findFavorite = { null },
            findHistory = { f1 },
            findCustom = { null },
            lastFilterId = "tab-1",
            findFilterStations = { listOf(f1) }
        )

        assertNull(result)
    }

    @Test
    fun sortFilterStations_normalizesLegacySortKeysAndAppliesSecondarySort() {
        val a = station("a", "Bravo").apply { ClickCount = 10; Votes = 5 }
        val b = station("b", "alpha").apply { ClickCount = 50; Votes = 2 }
        val c = station("c", "Alpha").apply { ClickCount = 100; Votes = 2 }

        val byNameAsc = PlaybackSource.sortFilterStations(listOf(a, b, c), "name", reverse = false)
        assertEquals(listOf("c", "b", "a"), byNameAsc.map { it.StationUuid })

        val byVotesDesc = PlaybackSource.sortFilterStations(listOf(a, b, c), "votes", reverse = true)
        assertEquals(listOf("a", "b", "c"), byVotesDesc.map { it.StationUuid })
    }
}
