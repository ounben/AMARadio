package com.ounben.amaradio.recorder.schedule

import com.ounben.amaradio.database.user.FavoriteListEntity
import com.ounben.amaradio.database.user.FavoriteListItemEntity
import com.ounben.amaradio.recorder.RecordManager
import com.ounben.amaradio.station.DataRadioStation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class RecordingScheduleUnitTest {

    @Test
    fun computeWindow_sameDay_exactDateAndTime() {
        val tz = TimeZone.getTimeZone("Europe/Zurich")
        val dateUtc = RecordingScheduleTimeCalculator.localDateToUtcMidnightMillis(2026, Calendar.DECEMBER, 12)

        val window = RecordingScheduleTimeCalculator.computeWindow(
            selectedDateUtcMillis = dateUtc,
            startHour = 3,
            startMinute = 0,
            endHour = 4,
            endMinute = 0,
            timeZone = tz
        )

        assertFalse(window.crossesMidnight)
        assertEquals(60L * 60L * 1000L, window.durationMs)

        val startCal = Calendar.getInstance(tz).apply { timeInMillis = window.startTimeMs }
        assertEquals(2026, startCal.get(Calendar.YEAR))
        assertEquals(Calendar.DECEMBER, startCal.get(Calendar.MONTH))
        assertEquals(12, startCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(3, startCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, startCal.get(Calendar.MINUTE))

        val endCal = Calendar.getInstance(tz).apply { timeInMillis = window.endTimeMs }
        assertEquals(12, endCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(4, endCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, endCal.get(Calendar.MINUTE))

        assertEquals(
            dateUtc,
            RecordingScheduleTimeCalculator.dateUtcMillisFromLocalTimestamp(window.startTimeMs, timeZone = tz)
        )
        assertEquals(3 to 0, RecordingScheduleTimeCalculator.extractLocalHourMinute(window.startTimeMs, timeZone = tz))
        assertEquals(4 to 0, RecordingScheduleTimeCalculator.extractLocalHourMinute(window.endTimeMs, timeZone = tz))
    }

    @Test
    fun computeWindow_overnightRollover_rollsEndToNextDay() {
        val tz = TimeZone.getTimeZone("UTC")
        val dateUtc = RecordingScheduleTimeCalculator.localDateToUtcMidnightMillis(2026, Calendar.DECEMBER, 12)

        val window = RecordingScheduleTimeCalculator.computeWindow(
            selectedDateUtcMillis = dateUtc,
            startHour = 23,
            startMinute = 30,
            endHour = 1,
            endMinute = 0,
            timeZone = tz
        )

        assertTrue(window.crossesMidnight)
        assertEquals(90L * 60L * 1000L, window.durationMs)

        val endCal = Calendar.getInstance(tz).apply { timeInMillis = window.endTimeMs }
        assertEquals(13, endCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(1, endCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, endCal.get(Calendar.MINUTE))
    }

    @Test
    fun validateWindow_rejectsPastShortAndLongWindows() {
        val now = 1_700_000_000_000L

        assertEquals(
            ScheduleValidationError.PAST_START_TIME,
            RecordingScheduleTimeCalculator.validateWindow(
                ScheduleWindow(now - 1_000L, now + 3_600_000L, false),
                nowMs = now
            )
        )

        assertEquals(
            ScheduleValidationError.DURATION_TOO_SHORT,
            RecordingScheduleTimeCalculator.validateWindow(
                ScheduleWindow(now + 60_000L, now + 90_000L, false),
                nowMs = now
            )
        )

        assertEquals(
            ScheduleValidationError.DURATION_TOO_LONG,
            RecordingScheduleTimeCalculator.validateWindow(
                ScheduleWindow(now + 60_000L, now + 60_000L + RecordingScheduleTimeCalculator.MAX_DURATION_MS + 1_000L, true),
                nowMs = now
            )
        )

        assertNull(
            RecordingScheduleTimeCalculator.validateWindow(
                ScheduleWindow(now + 60_000L, now + 60_000L + 3_600_000L, false),
                nowMs = now
            )
        )
    }

    @Test
    fun recordingState_remainingMs_handlesFiniteAndUnlimitedSafely() {
        val now = 1_700_000_000_000L

        val unlimitedState = RecordManager.RecordingState(
            isRecording = true,
            stationName = "SRF 3",
            stationUuid = "uuid-srf3",
            startTimeMs = now - 60_000L,
            plannedDurationMs = 0L,
            plannedEndTimeMs = 0L
        )
        assertFalse(unlimitedState.hasPlannedEnd)
        assertNull(unlimitedState.remainingMs(now))

        val finiteState = RecordManager.RecordingState(
            isRecording = true,
            stationName = "SRF 3",
            stationUuid = "uuid-srf3",
            startTimeMs = now - 60_000L,
            plannedDurationMs = 3_600_000L,
            plannedEndTimeMs = now + 1_800_000L
        )
        assertTrue(finiteState.hasPlannedEnd)
        assertEquals(1_800_000L, finiteState.remainingMs(now))

        // Past planned end clamps safely to 0
        assertEquals(0L, finiteState.remainingMs(now + 5_000_000L))

        val inactiveState = finiteState.copy(isRecording = false)
        assertFalse(inactiveState.hasPlannedEnd)
        assertNull(inactiveState.remainingMs(now))
    }

    @Test
    fun formatRemainingCompact_handlesEdgeCases() {
        assertEquals("0m", RecordingScheduleTimeCalculator.formatRemainingCompact(-5000L))
        assertEquals("0m", RecordingScheduleTimeCalculator.formatRemainingCompact(0L))
        assertEquals("45s", RecordingScheduleTimeCalculator.formatRemainingCompact(45_000L))
        assertEquals("15m", RecordingScheduleTimeCalculator.formatRemainingCompact(15 * 60_000L))
        assertEquals("1h", RecordingScheduleTimeCalculator.formatRemainingCompact(60 * 60_000L))
        assertEquals("2h 30m", RecordingScheduleTimeCalculator.formatRemainingCompact(150 * 60_000L))
    }

    @Test
    fun scheduleCodec_roundTripPreservesFieldsAndSortsByClockTimeRegardlessOfEnabled() {
        val tz = TimeZone.getDefault()
        val stationA = DataRadioStation(
            Name = "SRF 3",
            StationUuid = "uuid-srf3",
            StreamUrl = "https://stream.srg-ssr.ch/m/drs3/mp3_128",
            Country = "Switzerland",
            Codec = "MP3",
            Bitrate = 128,
            Hls = 0
        )
        val stationB = DataRadioStation(
            Name = "SRF 1",
            StationUuid = "uuid-srf1",
            StreamUrl = "https://stream.srg-ssr.ch/m/drs1/mp3_128",
            Country = "Switzerland",
            Codec = "AAC",
            Bitrate = 96,
            Hls = 1
        )

        val dateUtc = RecordingScheduleTimeCalculator.localDateToUtcMidnightMillis(2026, Calendar.DECEMBER, 14)
        val morning = RecordingScheduleTimeCalculator.computeWindow(dateUtc, 7, 30, 8, 30, timeZone = tz)
        val evening = RecordingScheduleTimeCalculator.computeWindow(dateUtc, 20, 0, 21, 0, timeZone = tz)

        val laterEnabled = RecordingSchedule.fromStation(
            station = stationA,
            startTimeMs = evening.startTimeMs,
            endTimeMs = evening.endTimeMs,
            startHour = 20,
            startMinute = 0,
            endHour = 21,
            endMinute = 0,
            repeatDays = setOf(Calendar.MONDAY, Calendar.WEDNESDAY),
            enabled = true,
            id = "id-2"
        )
        val earlierDisabled = RecordingSchedule.fromStation(
            station = stationB,
            startTimeMs = morning.startTimeMs,
            endTimeMs = morning.endTimeMs,
            startHour = 7,
            startMinute = 30,
            endHour = 8,
            endMinute = 30,
            repeatDays = emptySet(),
            enabled = false,
            id = "id-1"
        )

        val encoded = RecordingScheduleCodec.encode(listOf(laterEnabled, earlierDisabled))
        val decoded = RecordingScheduleCodec.decode(encoded)

        assertEquals(2, decoded.size)
        // Sorted strictly by clock time (07:30 before 20:00) even though 07:30 is disabled
        assertEquals("id-1", decoded[0].id)
        assertEquals("SRF 1", decoded[0].stationName)
        assertEquals(1, decoded[0].hls)
        assertFalse(decoded[0].enabled)
        assertFalse(decoded[0].isRepeating)
        assertEquals("id-2", decoded[1].id)
        assertEquals("SRF 3", decoded[1].stationName)
        assertTrue(decoded[1].enabled)
        assertTrue(decoded[1].isRepeating)
        assertEquals(setOf(Calendar.MONDAY, Calendar.WEDNESDAY), decoded[1].repeatDays)
        assertEquals(stationA.StreamUrl, decoded[1].toDataRadioStation().StreamUrl)
    }

    @Test
    fun scheduleCodec_decodesLegacyJsonWithoutRepeatDaysOrEnabled() {
        val legacyJson = """
            [
              {
                "id": "legacy-1",
                "stationUuid": "uuid-legacy",
                "stationName": "SRF 2",
                "streamUrl": "https://example.com/srf2",
                "startTimeMs": 1900000000000,
                "endTimeMs": 1900003600000
              }
            ]
        """.trimIndent()

        val decoded = RecordingScheduleCodec.decode(legacyJson)
        assertEquals(1, decoded.size)
        assertEquals("legacy-1", decoded[0].id)
        assertTrue(decoded[0].enabled)
        assertFalse(decoded[0].isRepeating)
        assertTrue(decoded[0].repeatDays.isEmpty())
    }

    @Test
    fun computeNextRepeatingWindow_handlesSameDaySkipPastWeekWrapAndOvernight() {
        val tz = TimeZone.getTimeZone("Europe/Zurich")
        // Monday 2026-12-14 at 10:00
        val monday10 = Calendar.getInstance(tz).apply {
            clear()
            set(2026, Calendar.DECEMBER, 14, 10, 0, 0)
        }.timeInMillis

        // Same day future (Mon 14:00 - 15:30)
        val sameDay = RecordingScheduleTimeCalculator.computeNextRepeatingWindow(
            startHour = 14,
            startMinute = 0,
            endHour = 15,
            endMinute = 30,
            repeatDays = setOf(Calendar.MONDAY, Calendar.WEDNESDAY),
            nowMs = monday10,
            timeZone = tz
        )
        val sameDayCal = Calendar.getInstance(tz).apply { timeInMillis = sameDay.startTimeMs }
        assertEquals(Calendar.MONDAY, sameDayCal.get(Calendar.DAY_OF_WEEK))
        assertEquals(14, sameDayCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(90L * 60_000L, sameDay.durationMs)
        assertFalse(sameDay.crossesMidnight)

        // Past today (Mon 08:00) -> jumps to Wednesday 2026-12-16 08:00
        val nextDay = RecordingScheduleTimeCalculator.computeNextRepeatingWindow(
            startHour = 8,
            startMinute = 0,
            endHour = 9,
            endMinute = 0,
            repeatDays = setOf(Calendar.MONDAY, Calendar.WEDNESDAY),
            nowMs = monday10,
            timeZone = tz
        )
        val nextDayCal = Calendar.getInstance(tz).apply { timeInMillis = nextDay.startTimeMs }
        assertEquals(Calendar.WEDNESDAY, nextDayCal.get(Calendar.DAY_OF_WEEK))
        assertEquals(16, nextDayCal.get(Calendar.DAY_OF_MONTH))

        // Single weekday already passed (Mon 08:00) -> wraps to next Monday 2026-12-21
        val nextWeek = RecordingScheduleTimeCalculator.computeNextRepeatingWindow(
            startHour = 8,
            startMinute = 0,
            endHour = 9,
            endMinute = 0,
            repeatDays = setOf(Calendar.MONDAY),
            nowMs = monday10,
            timeZone = tz
        )
        val nextWeekCal = Calendar.getInstance(tz).apply { timeInMillis = nextWeek.startTimeMs }
        assertEquals(Calendar.MONDAY, nextWeekCal.get(Calendar.DAY_OF_WEEK))
        assertEquals(21, nextWeekCal.get(Calendar.DAY_OF_MONTH))

        // Overnight repeating window (Fri 23:30 - 01:00 -> crosses into Sat 01:00)
        val overnight = RecordingScheduleTimeCalculator.computeNextRepeatingWindow(
            startHour = 23,
            startMinute = 30,
            endHour = 1,
            endMinute = 0,
            repeatDays = setOf(Calendar.FRIDAY),
            nowMs = monday10,
            timeZone = tz
        )
        assertTrue(overnight.crossesMidnight)
        assertEquals(90L * 60_000L, overnight.durationMs)
        val overnightStart = Calendar.getInstance(tz).apply { timeInMillis = overnight.startTimeMs }
        val overnightEnd = Calendar.getInstance(tz).apply { timeInMillis = overnight.endTimeMs }
        assertEquals(Calendar.FRIDAY, overnightStart.get(Calendar.DAY_OF_WEEK))
        assertEquals(Calendar.SATURDAY, overnightEnd.get(Calendar.DAY_OF_WEEK))
        assertEquals(1, overnightEnd.get(Calendar.HOUR_OF_DAY))
    }

    @Test
    fun computeNextOneShotWindow_picksTodayIfFutureElseTomorrow() {
        val tz = TimeZone.getTimeZone("Europe/Zurich")
        val now = Calendar.getInstance(tz).apply {
            clear()
            set(2026, Calendar.DECEMBER, 14, 10, 0, 0)
        }.timeInMillis

        val laterToday = RecordingScheduleTimeCalculator.computeNextOneShotWindow(
            startHour = 12,
            startMinute = 0,
            endHour = 13,
            endMinute = 0,
            nowMs = now,
            timeZone = tz
        )
        val laterCal = Calendar.getInstance(tz).apply { timeInMillis = laterToday.startTimeMs }
        assertEquals(14, laterCal.get(Calendar.DAY_OF_MONTH))

        val tomorrow = RecordingScheduleTimeCalculator.computeNextOneShotWindow(
            startHour = 8,
            startMinute = 0,
            endHour = 9,
            endMinute = 0,
            nowMs = now,
            timeZone = tz
        )
        val tomorrowCal = Calendar.getInstance(tz).apply { timeInMillis = tomorrow.startTimeMs }
        assertEquals(15, tomorrowCal.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun validateWindow_repeatingSkipsPastStartCheckButStillValidatesDuration() {
        val now = 1_700_000_000_000L
        assertNull(
            RecordingScheduleTimeCalculator.validateWindow(
                window = ScheduleWindow(now - 1_000L, now + 3_599_000L, false),
                nowMs = now,
                isRepeating = true
            )
        )
        assertEquals(
            ScheduleValidationError.DURATION_TOO_SHORT,
            RecordingScheduleTimeCalculator.validateWindow(
                window = ScheduleWindow(now + 60_000L, now + 90_000L, false),
                nowMs = now,
                isRepeating = true
            )
        )
    }

    @Test
    fun formatEndTimeDisplay_midnightRollover_showsTomorrowBeforeMidnightAndClockAfterMidnight() {
        val tz = TimeZone.getTimeZone("Europe/Zurich")
        val locale = java.util.Locale.US
        val dateUtc = RecordingScheduleTimeCalculator.localDateToUtcMidnightMillis(2026, Calendar.DECEMBER, 12)
        val window = RecordingScheduleTimeCalculator.computeWindow(
            selectedDateUtcMillis = dateUtc,
            startHour = 23,
            startMinute = 30,
            endHour = 1,
            endMinute = 0,
            timeZone = tz
        )

        // At 23:30 on Dec 12: end is on Dec 13 (TOMORROW)
        assertEquals(
            RelativeDayRelation.TOMORROW,
            RecordingScheduleTimeCalculator.relativeDayRelation(window.startTimeMs, window.endTimeMs, tz)
        )
        val compactBeforeMidnight = RecordingScheduleTimeCalculator.formatEndTimeDisplay(
            endTimeMs = window.endTimeMs,
            nowMs = window.startTimeMs,
            is24Hour = true,
            tomorrowTemplate = "Tomorrow, %1\$s",
            tomorrowWithDateTemplate = "Tomorrow (%1\$s), %2\$s",
            otherDateTemplate = "%1\$s, %2\$s",
            includeDateForTomorrow = false,
            locale = locale,
            timeZone = tz
        )
        assertEquals("Tomorrow, 01:00", compactBeforeMidnight)

        val detailedBeforeMidnight = RecordingScheduleTimeCalculator.formatEndTimeDisplay(
            endTimeMs = window.endTimeMs,
            nowMs = window.startTimeMs,
            is24Hour = true,
            tomorrowTemplate = "Tomorrow, %1\$s",
            tomorrowWithDateTemplate = "Tomorrow (%1\$s), %2\$s",
            otherDateTemplate = "%1\$s, %2\$s",
            includeDateForTomorrow = true,
            locale = locale,
            timeZone = tz
        )
        assertTrue(detailedBeforeMidnight.startsWith("Tomorrow ("))
        assertTrue(detailedBeforeMidnight.endsWith("), 01:00"))

        // At 00:05 on Dec 13 (35 min after start): now SAME_DAY, no stale "Tomorrow"
        val afterMidnightNow = window.startTimeMs + 35L * 60_000L
        assertEquals(
            RelativeDayRelation.SAME_DAY,
            RecordingScheduleTimeCalculator.relativeDayRelation(afterMidnightNow, window.endTimeMs, tz)
        )
        assertTrue(
            RecordingScheduleTimeCalculator.localDayKey(window.startTimeMs, tz) !=
                RecordingScheduleTimeCalculator.localDayKey(afterMidnightNow, tz)
        )
        val afterMidnightDisplay = RecordingScheduleTimeCalculator.formatEndTimeDisplay(
            endTimeMs = window.endTimeMs,
            nowMs = afterMidnightNow,
            is24Hour = true,
            tomorrowTemplate = "Tomorrow, %1\$s",
            tomorrowWithDateTemplate = "Tomorrow (%1\$s), %2\$s",
            otherDateTemplate = "%1\$s, %2\$s",
            includeDateForTomorrow = true,
            locale = locale,
            timeZone = tz
        )
        assertEquals("01:00", afterMidnightDisplay)
    }

    @Test
    fun recordingState_tracksUniqueSessionAndScheduleIds() {
        val state = RecordManager.RecordingState(
            isRecording = true,
            sessionId = 42L,
            scheduleId = "sched-abc",
            stationName = "SRF 3",
            stationUuid = "uuid-srf3",
            isScheduled = true
        )
        assertEquals(42L, state.sessionId)
        assertEquals("sched-abc", state.scheduleId)
    }

    @Test
    fun stationPickerHelper_buildsOrderedSourcesWithPlaylistsAndSkipsEmptyPlaylists() {
        val srf3 = DataRadioStation(Name = "SRF 3", StationUuid = "u-srf3", StreamUrl = "https://example.com/3")
        val srf1 = DataRadioStation(Name = "SRF 1", StationUuid = "u-srf1", StreamUrl = "https://example.com/1")
        val jazz = DataRadioStation(Name = "Radio Swiss Jazz", StationUuid = "u-jazz", StreamUrl = "https://example.com/j")
        val custom = DataRadioStation(Name = "My Custom", StationUuid = "u-custom", StreamUrl = "https://example.com/c")

        val listB = FavoriteListEntity(id = "list-b", name = "Jazz", displayOrder = 1, createdAt = 200L)
        val listA = FavoriteListEntity(id = "list-a", name = "Swiss", displayOrder = 0, createdAt = 100L)
        val listEmpty = FavoriteListEntity(id = "list-empty", name = "Empty", displayOrder = 2, createdAt = 300L)

        val items = listOf(
            FavoriteListItemEntity(listId = "list-a", stationUuid = "u-srf1", displayOrder = 1, addedAt = 10L),
            FavoriteListItemEntity(listId = "list-a", stationUuid = "u-srf3", displayOrder = 0, addedAt = 20L),
            FavoriteListItemEntity(listId = "list-b", stationUuid = "u-jazz", displayOrder = 0, addedAt = 30L),
            FavoriteListItemEntity(listId = "list-empty", stationUuid = "u-missing", displayOrder = 0, addedAt = 40L)
        )

        val sources = ScheduleStationPickerHelper.buildSources(
            currentStation = srf3,
            favorites = listOf(srf3, srf1, jazz),
            favoriteLists = listOf(listB, listA, listEmpty),
            favoriteListItems = items,
            history = listOf(srf3, srf1),
            customStations = listOf(custom)
        )

        assertEquals(
            listOf(
                ScheduleStationSourceType.CURRENT,
                ScheduleStationSourceType.FAVORITES,
                ScheduleStationSourceType.PLAYLIST,
                ScheduleStationSourceType.PLAYLIST,
                ScheduleStationSourceType.RECENT,
                ScheduleStationSourceType.CUSTOM
            ),
            sources.map { it.type }
        )

        // Playlists sorted by displayOrder, items sorted by displayOrder, empty playlist skipped
        val playlistSources = sources.filter { it.type == ScheduleStationSourceType.PLAYLIST }
        assertEquals(listOf("Swiss", "Jazz"), playlistSources.map { it.playlistName })
        assertEquals(listOf("u-srf3", "u-srf1"), playlistSources[0].stations.map { it.StationUuid })
        assertEquals(listOf("u-jazz"), playlistSources[1].stations.map { it.StationUuid })

        // SRF 3 remains visible in Current, Favorites, Playlist "Swiss", and Recent
        assertEquals(listOf("u-srf3"), sources[0].stations.map { it.StationUuid })
        assertTrue(sources[1].stations.any { it.StationUuid == "u-srf3" })
        assertTrue(playlistSources[0].stations.any { it.StationUuid == "u-srf3" })
        assertTrue(sources[4].stations.any { it.StationUuid == "u-srf3" })

        // Default prefers Favorites when available
        assertEquals(ScheduleStationPickerHelper.KEY_FAVORITES, ScheduleStationPickerHelper.defaultSourceKey(sources))
    }

    @Test
    fun stationPickerHelper_defaultSourceFallsBackWhenNoFavorites() {
        val srf3 = DataRadioStation(Name = "SRF 3", StationUuid = "u-srf3", StreamUrl = "https://example.com/3")
        val sources = ScheduleStationPickerHelper.buildSources(
            currentStation = srf3,
            favorites = emptyList(),
            favoriteLists = emptyList(),
            favoriteListItems = emptyList(),
            history = emptyList(),
            customStations = emptyList()
        )
        assertEquals(1, sources.size)
        assertEquals(ScheduleStationPickerHelper.KEY_CURRENT, ScheduleStationPickerHelper.defaultSourceKey(sources))
        assertNull(ScheduleStationPickerHelper.defaultSourceKey(emptyList()))
    }

    @Test
    fun failureCodec_roundTripSortsNewestFirstAndCapsAtMaxHistory() {
        val entries = (1..30).map { idx ->
            RecordingScheduleFailure(
                id = "fail-$idx",
                scheduleId = "sched-$idx",
                stationUuid = "uuid-$idx",
                stationName = "Station $idx",
                iconUrl = "https://example.com/icon/$idx.png",
                scheduledStartTimeMs = 1_900_000_000_000L + idx * 60_000L,
                scheduledEndTimeMs = 1_900_003_600_000L + idx * 60_000L,
                failedAtMs = 1_900_000_000_000L + idx * 1000L,
                reason = RecordingScheduleFailureReason.NETWORK_OR_STREAM_ERROR,
                detail = "HTTP 503"
            )
        }
        val invalidBlankName = RecordingScheduleFailure(
            id = "fail-invalid",
            scheduleId = "sched-invalid",
            stationUuid = "uuid-invalid",
            stationName = "",
            failedAtMs = Long.MAX_VALUE,
            reason = RecordingScheduleFailureReason.EMPTY_RECORDING
        )

        val encoded = RecordingScheduleFailureCodec.encode(entries + invalidBlankName)
        val decoded = RecordingScheduleFailureCodec.decode(encoded)

        assertEquals(RecordingScheduleFailureCodec.MAX_FAILURE_HISTORY, decoded.size)
        assertEquals("fail-30", decoded.first().id)
        assertEquals("Station 30", decoded.first().stationName)
        assertEquals("https://example.com/icon/30.png", decoded.first().iconUrl)
        assertEquals(RecordingScheduleFailureReason.NETWORK_OR_STREAM_ERROR, decoded.first().reason)
        assertEquals("HTTP 503", decoded.first().detail)
        assertEquals("fail-6", decoded.last().id)
        assertTrue(decoded.none { it.id == "fail-invalid" })
    }

    @Test
    fun failureReason_everyReasonMapsToNonZeroStringResource() {
        RecordingScheduleFailureReason.entries.forEach { reason ->
            assertTrue("Missing string resource for $reason", reason.messageResId() != 0)
        }
    }

    @Test
    fun computeEndHourMinute_handlesSameDayOvernightAndFullDay() {
        assertEquals(14 to 30, RecordingScheduleTimeCalculator.computeEndHourMinute(14, 0, 30))
        assertEquals(15 to 0, RecordingScheduleTimeCalculator.computeEndHourMinute(14, 0, 60))
        assertEquals(0 to 30, RecordingScheduleTimeCalculator.computeEndHourMinute(23, 30, 60))
        // 24 hours wraps back to the same clock time so computeWindow rolls to +24h
        assertEquals(14 to 15, RecordingScheduleTimeCalculator.computeEndHourMinute(14, 15, 24 * 60))
        // Clamped to minimum 1 minute
        assertEquals(14 to 16, RecordingScheduleTimeCalculator.computeEndHourMinute(14, 15, 0))
    }

    @Test
    fun durationMinutesOf_derivesClampedMinutes() {
        val base = 1_900_000_000_000L
        val station = DataRadioStation(Name = "Test", StationUuid = "u1", StreamUrl = "https://example.com/stream")

        val thirtyMin = RecordingSchedule.fromStation(
            id = "s-30",
            station = station,
            startTimeMs = base,
            endTimeMs = base + 30L * 60_000L
        )
        assertEquals(30, RecordingScheduleTimeCalculator.durationMinutesOf(thirtyMin))

        val ninetyMin = RecordingSchedule.fromStation(
            id = "s-90",
            station = station,
            startTimeMs = base,
            endTimeMs = base + 90L * 60_000L
        )
        assertEquals(90, RecordingScheduleTimeCalculator.durationMinutesOf(ninetyMin))

        val fullDay = RecordingSchedule.fromStation(
            id = "s-24h",
            station = station,
            startTimeMs = base,
            endTimeMs = base + 24L * 60L * 60_000L
        )
        assertEquals(24 * 60, RecordingScheduleTimeCalculator.durationMinutesOf(fullDay))
    }

    @Test
    fun isStartInPast_blocksPastDatesAndPastTimesTodayAllowsFuture() {
        val tz = TimeZone.getTimeZone("Europe/Zurich")
        val nowCal = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 12, 14, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMs = nowCal.timeInMillis
        val yesterdayUtc = RecordingScheduleTimeCalculator.localDateToUtcMidnightMillis(2026, Calendar.DECEMBER, 11)
        val todayUtc = RecordingScheduleTimeCalculator.todayUtcMidnightMillis(nowMs, tz)
        val tomorrowUtc = RecordingScheduleTimeCalculator.localDateToUtcMidnightMillis(2026, Calendar.DECEMBER, 13)

        assertTrue(RecordingScheduleTimeCalculator.isStartInPast(yesterdayUtc, 23, 59, nowMs, tz))
        assertTrue(RecordingScheduleTimeCalculator.isStartInPast(todayUtc, 14, 29, nowMs, tz))
        assertTrue(RecordingScheduleTimeCalculator.isStartInPast(todayUtc, 14, 30, nowMs, tz))
        assertFalse(RecordingScheduleTimeCalculator.isStartInPast(todayUtc, 14, 31, nowMs, tz))
        assertFalse(RecordingScheduleTimeCalculator.isStartInPast(tomorrowUtc, 0, 0, nowMs, tz))
    }

    @Test
    fun formatAccessibleDate_includesWeekdayAndDate() {
        val tz = TimeZone.getTimeZone("UTC")
        val dateUtc = RecordingScheduleTimeCalculator.localDateToUtcMidnightMillis(2026, Calendar.DECEMBER, 12)

        val accessibleUtc = RecordingScheduleTimeCalculator.formatAccessibleDateUtc(dateUtc, Locale.US)
        assertTrue("Expected weekday in '$accessibleUtc'", accessibleUtc.contains("Saturday"))
        assertTrue("Expected month in '$accessibleUtc'", accessibleUtc.contains("December"))
        assertTrue("Expected year in '$accessibleUtc'", accessibleUtc.contains("2026"))

        val accessibleLocal = RecordingScheduleTimeCalculator.formatAccessibleLocalDate(dateUtc, Locale.US, tz)
        assertTrue("Expected weekday in '$accessibleLocal'", accessibleLocal.contains("Saturday"))
    }

    @Test
    fun isElapsedDisabledOneShot_matchesOnlyElapsedDisabledOneShots() {
        val now = 1_900_000_000_000L
        val station = DataRadioStation(Name = "SRF 1", StationUuid = "u1", StreamUrl = "https://example.com/srf1")

        val elapsedDisabledOneShot = RecordingSchedule.fromStation(
            id = "s-elapsed-disabled",
            station = station,
            startTimeMs = now - 60_000L,
            endTimeMs = now + 3_540_000L,
            repeatDays = emptySet(),
            enabled = false
        )
        assertTrue(RecordingScheduleTimeCalculator.isElapsedDisabledOneShot(elapsedDisabledOneShot, now))

        val exactBoundaryDisabledOneShot = elapsedDisabledOneShot.copy(
            id = "s-boundary-disabled",
            startTimeMs = now,
            endTimeMs = now + 3_600_000L
        )
        assertTrue(RecordingScheduleTimeCalculator.isElapsedDisabledOneShot(exactBoundaryDisabledOneShot, now))

        val futureDisabledOneShot = elapsedDisabledOneShot.copy(
            id = "s-future-disabled",
            startTimeMs = now + 60_000L,
            endTimeMs = now + 3_660_000L
        )
        assertFalse(RecordingScheduleTimeCalculator.isElapsedDisabledOneShot(futureDisabledOneShot, now))

        val elapsedEnabledOneShot = elapsedDisabledOneShot.copy(
            id = "s-elapsed-enabled",
            enabled = true
        )
        assertFalse(RecordingScheduleTimeCalculator.isElapsedDisabledOneShot(elapsedEnabledOneShot, now))

        val elapsedDisabledRepeating = elapsedDisabledOneShot.copy(
            id = "s-elapsed-repeating",
            repeatDays = setOf(Calendar.MONDAY)
        )
        assertFalse(RecordingScheduleTimeCalculator.isElapsedDisabledOneShot(elapsedDisabledRepeating, now))
    }

    @Test
    fun scheduleCodec_preservesPlayAudioFlagAndDefaultsLegacyToFalse() {
        val station = DataRadioStation(Name = "SRF 1", StationUuid = "u1", StreamUrl = "https://example.com/srf1")
        val withAudio = RecordingSchedule.fromStation(
            id = "with-audio",
            station = station,
            startTimeMs = 1_900_000_000_000L,
            endTimeMs = 1_900_003_600_000L,
            playAudio = true
        )
        val silent = RecordingSchedule.fromStation(
            id = "silent",
            station = station,
            startTimeMs = 1_900_007_200_000L,
            endTimeMs = 1_900_010_800_000L
        )

        val decoded = RecordingScheduleCodec.decode(RecordingScheduleCodec.encode(listOf(withAudio, silent)))
        assertEquals(2, decoded.size)
        assertTrue(decoded.first { it.id == "with-audio" }.playAudio)
        assertFalse(decoded.first { it.id == "silent" }.playAudio)

        val legacyJson = """
            [
              {
                "id": "legacy-no-audio",
                "stationUuid": "u1",
                "stationName": "SRF 1",
                "streamUrl": "https://example.com/srf1",
                "startTimeMs": 1900000000000,
                "endTimeMs": 1900003600000
              }
            ]
        """.trimIndent()
        val decodedLegacy = RecordingScheduleCodec.decode(legacyJson)
        assertEquals(1, decodedLegacy.size)
        assertFalse(decodedLegacy[0].playAudio)
    }

    @Test
    fun durationField_selectAllPreparesImmediateReplaceAndDelete() {
        val initial = selectAllDurationFieldValue("60")
        assertEquals("60", initial.text)
        assertEquals(androidx.compose.ui.text.TextRange(0, 2), initial.selection)

        val empty = selectAllDurationFieldValue("")
        assertEquals("", empty.text)
        assertEquals(androidx.compose.ui.text.TextRange(0, 0), empty.selection)
    }

    @Test
    fun durationField_sanitizePreservesValidTypingAndBackspaceAndClampsInvalidInput() {
        // Typing "5" over selected "60" produces TextFieldValue("5", TextRange(1))
        val typed = androidx.compose.ui.text.input.TextFieldValue(
            text = "5",
            selection = androidx.compose.ui.text.TextRange(1)
        )
        assertEquals(typed, sanitizeDurationFieldValue(typed))

        // Deleting selected "60" produces empty string with cursor at 0
        val deleted = androidx.compose.ui.text.input.TextFieldValue(
            text = "",
            selection = androidx.compose.ui.text.TextRange(0)
        )
        assertEquals(deleted, sanitizeDurationFieldValue(deleted))

        // Stripping non-digits keeps cursor aligned to remaining digits
        val pasted = androidx.compose.ui.text.input.TextFieldValue(
            text = "45 min",
            selection = androidx.compose.ui.text.TextRange(6)
        )
        val sanitizedPasted = sanitizeDurationFieldValue(pasted)
        assertEquals("45", sanitizedPasted.text)
        assertEquals(androidx.compose.ui.text.TextRange(2), sanitizedPasted.selection)

        // Truncating beyond 4 digits clamps cursor safely within bounds
        val tooLong = androidx.compose.ui.text.input.TextFieldValue(
            text = "12345",
            selection = androidx.compose.ui.text.TextRange(5)
        )
        val sanitizedLong = sanitizeDurationFieldValue(tooLong)
        assertEquals("1234", sanitizedLong.text)
        assertEquals(androidx.compose.ui.text.TextRange(4), sanitizedLong.selection)
    }

    @Test
    fun scheduleCodec_preservesTimeZoneIdAndDefaultsLegacyToNull() {
        val station = DataRadioStation(Name = "WNYC", StationUuid = "wnyc-1", StreamUrl = "https://example.com/wnyc")
        val withTz = RecordingSchedule.fromStation(
            id = "with-tz",
            station = station,
            startTimeMs = 1_900_000_000_000L,
            endTimeMs = 1_900_003_600_000L,
            timeZoneId = "America/New_York"
        )
        val withoutTz = RecordingSchedule.fromStation(
            id = "without-tz",
            station = station,
            startTimeMs = 1_900_007_200_000L,
            endTimeMs = 1_900_010_800_000L
        )

        val decoded = RecordingScheduleCodec.decode(RecordingScheduleCodec.encode(listOf(withTz, withoutTz)))
        assertEquals(2, decoded.size)
        val decodedWithTz = decoded.first { it.id == "with-tz" }
        assertEquals("America/New_York", decodedWithTz.timeZoneId)
        assertTrue(decodedWithTz.hasCustomTimeZone)
        assertEquals("America/New_York", decodedWithTz.effectiveTimeZone(TimeZone.getTimeZone("Europe/Berlin")).id)

        val decodedWithoutTz = decoded.first { it.id == "without-tz" }
        assertNull(decodedWithoutTz.timeZoneId)
        assertFalse(decodedWithoutTz.hasCustomTimeZone)

        val legacyJson = """
            [
              {
                "id": "legacy-no-tz",
                "stationUuid": "wnyc-1",
                "stationName": "WNYC",
                "streamUrl": "https://example.com/wnyc",
                "startTimeMs": 1900000000000,
                "endTimeMs": 1900003600000
              }
            ]
        """.trimIndent()
        val decodedLegacy = RecordingScheduleCodec.decode(legacyJson)
        assertEquals(1, decodedLegacy.size)
        assertNull(decodedLegacy[0].timeZoneId)
        assertFalse(decodedLegacy[0].hasCustomTimeZone)
        assertEquals("Europe/Berlin", decodedLegacy[0].effectiveTimeZone(TimeZone.getTimeZone("Europe/Berlin")).id)
    }

    @Test
    fun timeZoneHelper_normalizeAndResolve_handlesValidAndInvalidIds() {
        val fallback = TimeZone.getTimeZone("Europe/Berlin")

        assertEquals("America/New_York", RecordingScheduleTimeZoneHelper.normalizeTimeZoneId(" America/New_York "))
        assertEquals("UTC", RecordingScheduleTimeZoneHelper.normalizeTimeZoneId("UTC"))
        assertNull(RecordingScheduleTimeZoneHelper.normalizeTimeZoneId(null))
        assertNull(RecordingScheduleTimeZoneHelper.normalizeTimeZoneId("   "))
        assertNull(RecordingScheduleTimeZoneHelper.normalizeTimeZoneId("Invalid/Nowhere"))

        assertEquals("Asia/Tokyo", RecordingScheduleTimeZoneHelper.resolveTimeZone("Asia/Tokyo", fallback).id)
        assertEquals("Europe/Berlin", RecordingScheduleTimeZoneHelper.resolveTimeZone("Invalid/Nowhere", fallback).id)
        assertEquals("Europe/Berlin", RecordingScheduleTimeZoneHelper.resolveTimeZone(null, fallback).id)
    }

    @Test
    fun timeZoneHelper_suggestStationTimeZones_matchesCountryAndState() {
        val bbc = DataRadioStation(Name = "BBC Radio 4", CountryCode = "GB", State = "London")
        val bbcSuggestion = RecordingScheduleTimeZoneHelper.suggestStationTimeZones(bbc)
        assertEquals("Europe/London", bbcSuggestion.recommendedZoneId)
        assertEquals(listOf("Europe/London"), bbcSuggestion.candidateZoneIds)

        val nhk = DataRadioStation(Name = "NHK", CountryCode = "JP")
        val nhkSuggestion = RecordingScheduleTimeZoneHelper.suggestStationTimeZones(nhk)
        assertEquals("Asia/Tokyo", nhkSuggestion.recommendedZoneId)

        // Germany with simulated ICU sub-zone Europe/Busingen deduplicates to Europe/Berlin
        val dlf = DataRadioStation(Name = "DLF", CountryCode = "DE")
        val dlfSuggestion = RecordingScheduleTimeZoneHelper.suggestStationTimeZones(
            station = dlf,
            countryZoneProvider = { listOf("Europe/Busingen", "Europe/Berlin") }
        )
        assertEquals("Europe/Berlin", dlfSuggestion.recommendedZoneId)
        assertEquals(listOf("Europe/Berlin"), dlfSuggestion.candidateZoneIds)

        // Multi-zone US station with state resolves specifically
        val kqed = DataRadioStation(Name = "KQED", CountryCode = "US", State = "California")
        val kqedSuggestion = RecordingScheduleTimeZoneHelper.suggestStationTimeZones(kqed)
        assertEquals("America/Los_Angeles", kqedSuggestion.recommendedZoneId)
        assertEquals("America/Los_Angeles", kqedSuggestion.candidateZoneIds.first())

        val wnyc = DataRadioStation(Name = "WNYC", CountryCode = "US", State = "New York")
        assertEquals("America/New_York", RecordingScheduleTimeZoneHelper.suggestStationTimeZones(wnyc).recommendedZoneId)

        // Multi-zone US station without state offers candidates without guessing one
        val genericUs = DataRadioStation(Name = "NPR", CountryCode = "US", State = "")
        val genericUsSuggestion = RecordingScheduleTimeZoneHelper.suggestStationTimeZones(genericUs)
        assertNull(genericUsSuggestion.recommendedZoneId)
        assertTrue(genericUsSuggestion.candidateZoneIds.size >= 4)

        // Australia state matching (Queensland does not observe DST)
        val abcBrisbane = DataRadioStation(Name = "ABC Brisbane", CountryCode = "AU", State = "Queensland")
        assertEquals("Australia/Brisbane", RecordingScheduleTimeZoneHelper.suggestStationTimeZones(abcBrisbane).recommendedZoneId)

        // Spain mainland vs Canary Islands
        val rneMadrid = DataRadioStation(Name = "RNE", CountryCode = "ES", State = "")
        assertEquals("Europe/Madrid", RecordingScheduleTimeZoneHelper.suggestStationTimeZones(rneMadrid).recommendedZoneId)
        val canarias = DataRadioStation(Name = "Canarias Radio", CountryCode = "ES", State = "Canary Islands")
        assertEquals("Atlantic/Canary", RecordingScheduleTimeZoneHelper.suggestStationTimeZones(canarias).recommendedZoneId)

        // Custom station without country code
        val custom = DataRadioStation(Name = "My Stream", CountryCode = "")
        val customSuggestion = RecordingScheduleTimeZoneHelper.suggestStationTimeZones(custom)
        assertNull(customSuggestion.recommendedZoneId)
        assertTrue(customSuggestion.candidateZoneIds.isEmpty())
    }

    @Test
    fun repeatingSchedule_dstTransitionInCustomTimeZone_keepsStationWallClockTime() {
        // US springs forward on Sunday, March 8, 2026 (2:00 -> 3:00), while Europe/Berlin is still in CET (UTC+1)
        val nyTz = TimeZone.getTimeZone("America/New_York")
        val berlinTz = TimeZone.getTimeZone("Europe/Berlin")

        // Before US DST: Monday, March 2, 2026 12:00 UTC
        val beforeDstNow = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2026, Calendar.MARCH, 2, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val beforeDstWindow = RecordingScheduleTimeCalculator.computeNextRepeatingWindow(
            repeatDays = setOf(Calendar.MONDAY),
            startHour = 20,
            startMinute = 0,
            endHour = 21,
            endMinute = 0,
            nowMs = beforeDstNow,
            timeZone = nyTz
        )

        // In New York: Monday 20:00 EST (UTC-5) => Tuesday 02:00 CET in Berlin (UTC+1)
        assertEquals(20 to 0, RecordingScheduleTimeCalculator.extractLocalHourMinute(beforeDstWindow.startTimeMs, nyTz))
        assertEquals(2 to 0, RecordingScheduleTimeCalculator.extractLocalHourMinute(beforeDstWindow.startTimeMs, berlinTz))

        // After US DST (before EU DST): Monday, March 9, 2026 12:00 UTC
        val afterUsDstNow = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2026, Calendar.MARCH, 9, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val afterUsDstWindow = RecordingScheduleTimeCalculator.computeNextRepeatingWindow(
            repeatDays = setOf(Calendar.MONDAY),
            startHour = 20,
            startMinute = 0,
            endHour = 21,
            endMinute = 0,
            nowMs = afterUsDstNow,
            timeZone = nyTz
        )

        // Still Monday 20:00 in New York (EDT, UTC-4) => now Tuesday 01:00 CET in Berlin (shifted by 1 hour!)
        assertEquals(20 to 0, RecordingScheduleTimeCalculator.extractLocalHourMinute(afterUsDstWindow.startTimeMs, nyTz))
        assertEquals(1 to 0, RecordingScheduleTimeCalculator.extractLocalHourMinute(afterUsDstWindow.startTimeMs, berlinTz))
        assertEquals(60L * 60L * 1000L, afterUsDstWindow.durationMs)
    }

    @Test
    fun timeZoneHelper_formatDeviceLocalWindow_handlesSameOffsetSameDayAndDayShift() {
        val berlinTz = TimeZone.getTimeZone("Europe/Berlin")
        val parisTz = TimeZone.getTimeZone("Europe/Paris")
        val londonTz = TimeZone.getTimeZone("Europe/London")
        val laTz = TimeZone.getTimeZone("America/Los_Angeles")

        val weekdayShort = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
        val weekdayFull = arrayOf("", "Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")

        // Same UTC offset (Paris vs Berlin) returns null
        val parisDate = RecordingScheduleTimeCalculator.localDateToUtcMidnightMillis(2026, Calendar.JANUARY, 15)
        val parisWindow = RecordingScheduleTimeCalculator.computeWindow(parisDate, 20, 0, 21, 0, parisTz)
        assertNull(
            RecordingScheduleTimeZoneHelper.formatDeviceLocalWindow(
                startTimeMs = parisWindow.startTimeMs,
                endTimeMs = parisWindow.endTimeMs,
                isRepeating = false,
                scheduleTimeZone = parisTz,
                is24Hour = true,
                locale = Locale.US,
                deviceTimeZone = berlinTz
            )
        )

        // Different offset, same day (London 20:00-21:00 -> Berlin 21:00-22:00)
        val londonWindow = RecordingScheduleTimeCalculator.computeWindow(parisDate, 20, 0, 21, 0, londonTz)
        val londonPreview = RecordingScheduleTimeZoneHelper.formatDeviceLocalWindow(
            startTimeMs = londonWindow.startTimeMs,
            endTimeMs = londonWindow.endTimeMs,
            isRepeating = false,
            scheduleTimeZone = londonTz,
            is24Hour = true,
            locale = Locale.US,
            deviceTimeZone = berlinTz
        )
        assertEquals("21:00 – 22:00", londonPreview?.visualText)
        assertEquals("21:00 – 22:00", londonPreview?.accessibleText)

        // Repeating multi-day schedule with day shift:
        // Los Angeles (UTC-8 in Jan) Sunday + Wednesday 21:00-22:00 -> Berlin (UTC+1) Monday + Thursday 06:00-07:00
        val sundayJan18 = RecordingScheduleTimeCalculator.localDateToUtcMidnightMillis(2026, Calendar.JANUARY, 18)
        val laWindow = RecordingScheduleTimeCalculator.computeWindow(sundayJan18, 21, 0, 22, 0, laTz)
        val laRepeatingPreview = RecordingScheduleTimeZoneHelper.formatDeviceLocalWindow(
            startTimeMs = laWindow.startTimeMs,
            endTimeMs = laWindow.endTimeMs,
            isRepeating = true,
            scheduleTimeZone = laTz,
            is24Hour = true,
            locale = Locale.GERMANY, // Monday-first ordering
            repeatDays = setOf(Calendar.SUNDAY, Calendar.WEDNESDAY),
            weekdayShortLabels = weekdayShort,
            weekdayFullNames = weekdayFull,
            deviceTimeZone = berlinTz
        )
        assertEquals("Mon, Thu, 06:00 – 07:00", laRepeatingPreview?.visualText)
        assertEquals("Monday, Thursday, 06:00 – 07:00", laRepeatingPreview?.accessibleText)

        // One-shot schedule with day shift includes local date
        val laOneShotPreview = RecordingScheduleTimeZoneHelper.formatDeviceLocalWindow(
            startTimeMs = laWindow.startTimeMs,
            endTimeMs = laWindow.endTimeMs,
            isRepeating = false,
            scheduleTimeZone = laTz,
            is24Hour = true,
            locale = Locale.US,
            deviceTimeZone = berlinTz
        )
        assertTrue(laOneShotPreview!!.visualText.contains("06:00 – 07:00"))
        assertTrue(laOneShotPreview.visualText.contains("19")) // Jan 19 in Berlin
        assertTrue(laOneShotPreview.accessibleText.contains("06:00 – 07:00"))
    }

    @Test
    fun timeZoneHelper_formatUtcOffsetAndAccessibleLabel_avoidsRawSlashesAndUnderscores() {
        assertEquals("UTC+0", RecordingScheduleTimeZoneHelper.formatUtcOffset(0))
        assertEquals("UTC-5", RecordingScheduleTimeZoneHelper.formatUtcOffset(-5 * 3_600_000))
        assertEquals("UTC+5:30", RecordingScheduleTimeZoneHelper.formatUtcOffset(5 * 3_600_000 + 30 * 60_000))
        assertEquals("UTC-3:30", RecordingScheduleTimeZoneHelper.formatUtcOffset(-(3 * 3_600_000 + 30 * 60_000)))

        val jan2026 = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2026, Calendar.JANUARY, 15, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val nyLabel = RecordingScheduleTimeZoneHelper.formatAccessibleLabel(
            timeZoneId = "America/New_York",
            atMillis = jan2026,
            locale = Locale.US
        )
        assertTrue(nyLabel.contains("New York"))
        assertTrue(nyLabel.contains("UTC-5"))
        assertFalse(nyLabel.contains("/"))
        assertFalse(nyLabel.contains("_"))

        val kolkataShort = RecordingScheduleTimeZoneHelper.formatShortLabel(
            timeZoneId = "Asia/Kolkata",
            atMillis = jan2026
        )
        assertEquals("Kolkata (UTC+5:30)", kolkataShort)
    }
}
