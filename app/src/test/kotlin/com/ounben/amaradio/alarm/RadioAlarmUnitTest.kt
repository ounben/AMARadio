package com.ounben.amaradio.alarm

import com.ounben.amaradio.station.DataRadioStation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class RadioAlarmUnitTest {

    private val utc = TimeZone.getTimeZone("UTC")

    private fun utcMillis(year: Int, monthZeroBased: Int, day: Int, hour: Int = 0, minute: Int = 0): Long {
        return Calendar.getInstance(utc).apply {
            clear()
            set(year, monthZeroBased, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun oneShotTrigger_combinesDateAndLocalTime() {
        val dateUtc = utcMillis(2026, Calendar.DECEMBER, 10)
        val triggerMs = RadioAlarmTimeCalculator.computeOneShotTriggerMs(
            selectedDateUtcMillis = dateUtc,
            hour = 7,
            minute = 30,
            zone = utc
        )
        assertEquals(utcMillis(2026, Calendar.DECEMBER, 10, 7, 30), triggerMs)
        assertEquals(dateUtc, RadioAlarmTimeCalculator.dateUtcMillisFromLocalTimestamp(triggerMs, zone = utc))
    }

    @Test
    fun oneShotValidation_rejectsPastAndAcceptsFuture() {
        val now = utcMillis(2026, Calendar.DECEMBER, 10, 7, 0)
        val past = utcMillis(2026, Calendar.DECEMBER, 10, 6, 59)
        val future = utcMillis(2026, Calendar.DECEMBER, 10, 7, 15)

        assertEquals(
            AlarmValidationError.PAST_TIME,
            RadioAlarmTimeCalculator.validateTriggerTime(past, isRepeating = false, nowMs = now)
        )
        assertNull(
            RadioAlarmTimeCalculator.validateTriggerTime(future, isRepeating = false, nowMs = now)
        )
    }

    @Test
    fun nextOneShotOccurrence_picksTodayWhenFutureAndTomorrowWhenPast() {
        val now = utcMillis(2026, Calendar.DECEMBER, 10, 8, 0)

        val laterToday = RadioAlarmTimeCalculator.computeNextOneShotOccurrenceMs(9, 15, nowMs = now, zone = utc)
        assertEquals(utcMillis(2026, Calendar.DECEMBER, 10, 9, 15), laterToday)

        val tomorrow = RadioAlarmTimeCalculator.computeNextOneShotOccurrenceMs(7, 30, nowMs = now, zone = utc)
        assertEquals(utcMillis(2026, Calendar.DECEMBER, 11, 7, 30), tomorrow)
    }

    @Test
    fun repeatingTrigger_picksSameDayIfStillInFuture() {
        // 2026-12-08 is a Tuesday
        val now = utcMillis(2026, Calendar.DECEMBER, 8, 6, 0)
        val trigger = RadioAlarmTimeCalculator.computeNextRepeatingTriggerMs(
            hour = 7,
            minute = 0,
            repeatDays = setOf(Calendar.TUESDAY, Calendar.THURSDAY),
            nowMs = now,
            zone = utc
        )
        assertEquals(utcMillis(2026, Calendar.DECEMBER, 8, 7, 0), trigger)
    }

    @Test
    fun repeatingTrigger_skipsToNextSelectedDayWhenTodayAlreadyPassed() {
        // 2026-12-08 is a Tuesday
        val now = utcMillis(2026, Calendar.DECEMBER, 8, 7, 0)
        val trigger = RadioAlarmTimeCalculator.computeNextRepeatingTriggerMs(
            hour = 7,
            minute = 0,
            repeatDays = setOf(Calendar.TUESDAY, Calendar.THURSDAY),
            nowMs = now,
            zone = utc
        )
        assertEquals(utcMillis(2026, Calendar.DECEMBER, 10, 7, 0), trigger)
    }

    @Test
    fun repeatingTrigger_wrapsAroundWeekForSingleWeekday() {
        // 2026-12-08 is a Tuesday; next Tuesday is 2026-12-15
        val now = utcMillis(2026, Calendar.DECEMBER, 8, 7, 5)
        val trigger = RadioAlarmTimeCalculator.computeNextRepeatingTriggerMs(
            hour = 7,
            minute = 0,
            repeatDays = setOf(Calendar.TUESDAY),
            nowMs = now,
            zone = utc
        )
        assertEquals(utcMillis(2026, Calendar.DECEMBER, 15, 7, 0), trigger)
    }

    @Test
    fun orderedWeekdays_andWeekdaySummary_respectFirstDayOfWeek() {
        val labels = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
        val selected = setOf(Calendar.SUNDAY, Calendar.MONDAY, Calendar.FRIDAY)

        assertEquals(
            "Mon, Fri, Sun",
            RadioAlarmTimeCalculator.formatWeekdaySummary(selected, labels, Calendar.MONDAY)
        )
        assertEquals(
            "Sun, Mon, Fri",
            RadioAlarmTimeCalculator.formatWeekdaySummary(selected, labels, Calendar.SUNDAY)
        )
    }

    @Test
    fun accessibilityScheduleFormatting_usesFullWeekdayNamesForTalkBack() {
        val alarm = RadioAlarm(
            id = "a11y-1",
            stationUuid = "uuid-1",
            stationName = "Morning FM",
            streamUrl = "https://stream.example.org/morning.mp3",
            hour = 7,
            minute = 0,
            repeatDays = setOf(Calendar.MONDAY, Calendar.FRIDAY),
            nextTriggerTimeMs = utcMillis(2026, Calendar.DECEMBER, 14, 7, 0)
        )
        val spokenDe = RadioAlarmTimeCalculator.formatAlarmScheduleAccessibility(
            alarm = alarm,
            repeatPrefix = "Wiederholen",
            locale = java.util.Locale.GERMAN
        )
        assertEquals("Wiederholen: Montag, Freitag", spokenDe)
    }

    @Test
    fun alarmCodec_roundTripsAndFiltersInvalidEntries() {
        val station = DataRadioStation(
            StationUuid = "uuid-alarm-1",
            Name = "Morning FM",
            StreamUrl = "https://stream.example.org/morning.mp3",
            IconUrl = "https://stream.example.org/logo.png"
        )
        val enabledLaterAlarm = RadioAlarm.fromStation(
            station = station,
            hour = 9,
            minute = 15,
            repeatDays = setOf(Calendar.MONDAY, Calendar.WEDNESDAY),
            nextTriggerTimeMs = 1_900_000_000_000L,
            id = "alarm-late",
            enabled = true
        )
        val disabledEarlierAlarm = RadioAlarm.fromStation(
            station = station.copy(StationUuid = "uuid-alarm-2", Name = "Early FM"),
            hour = 6,
            minute = 30,
            repeatDays = emptySet(),
            nextTriggerTimeMs = 1_800_000_000_000L,
            id = "alarm-early",
            enabled = false
        )
        val invalidAlarm = RadioAlarm(
            id = "alarm-bad",
            stationUuid = "",
            stationName = "Broken",
            streamUrl = "",
            hour = 8,
            minute = 0,
            nextTriggerTimeMs = 1_900_000_000_000L
        )

        val decoded = RadioAlarmCodec.decode(
            RadioAlarmCodec.encode(listOf(enabledLaterAlarm, invalidAlarm, disabledEarlierAlarm))
        )
        assertEquals(2, decoded.size)
        // Sorted strictly by clock time (06:30 before 09:15), regardless of enabled state
        assertEquals("alarm-early", decoded[0].id)
        assertFalse(decoded[0].enabled)
        assertFalse(decoded[0].isRepeating)
        assertNotNull(decoded[0].toDataRadioStation())

        assertEquals("alarm-late", decoded[1].id)
        assertTrue(decoded[1].enabled)
        assertTrue(decoded[1].isRepeating)
        assertEquals(setOf(Calendar.MONDAY, Calendar.WEDNESDAY), decoded[1].repeatDays)
        assertEquals("https://stream.example.org/morning.mp3", decoded[1].toDataRadioStation().playableUrl)
    }
}
