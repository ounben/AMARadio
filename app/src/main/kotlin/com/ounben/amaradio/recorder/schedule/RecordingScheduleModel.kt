package com.ounben.amaradio.recorder.schedule

import android.content.Context
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.text.format.DateFormat
import android.util.Log
import com.ounben.amaradio.R
import com.ounben.amaradio.database.user.FavoriteListEntity
import com.ounben.amaradio.database.user.FavoriteListItemEntity
import com.ounben.amaradio.station.DataRadioStation
import kotlinx.serialization.Serializable
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

const val RECORDING_SCHEDULE_TAG = "RecordingSchedule"

/**
 * Checks whether the recording & scheduled-recording feature is enabled for the active build flavor
 * (`true` in `foss`, `false` in `play` until enabled after the FOSS test phase).
 */
fun isRecordingFeatureEnabled(context: Context): Boolean {
    return try {
        context.applicationContext.resources.getBoolean(R.bool.show_recorder_button)
    } catch (t: Throwable) {
        Log.w(RECORDING_SCHEDULE_TAG, "Failed reading show_recorder_button feature flag", t)
        false
    }
}

@Serializable
data class RecordingSchedule(
    val id: String,
    val stationUuid: String,
    val stationName: String,
    val streamUrl: String,
    val homePageUrl: String = "",
    val iconUrl: String = "",
    val country: String = "",
    val countryCode: String = "",
    val state: String = "",
    val tagsAll: String = "",
    val language: String = "",
    val codec: String = "",
    val bitrate: Int = 0,
    val hls: Int = 0,
    val startTimeMs: Long,
    val endTimeMs: Long,
    /**
     * Local clock times (0..23 / 0..59). Defaults to -1 for legacy persisted schedules;
     * use [effectiveStartHourMinute] and [effectiveEndHourMinute] for safe access.
     */
    val startHour: Int = -1,
    val startMinute: Int = -1,
    val endHour: Int = -1,
    val endMinute: Int = -1,
    /**
     * Set of [Calendar.SUNDAY] (1) .. [Calendar.SATURDAY] (7).
     * Empty means a one-shot scheduled recording for a specific date.
     */
    val repeatDays: Set<Int> = emptySet(),
    val playAudio: Boolean = false,
    val enabled: Boolean = true,
    val createdAtMs: Long = System.currentTimeMillis(),
    /**
     * Optional IANA time zone ID (e.g. "America/New_York", "Europe/London") in which
     * [startHour]:[startMinute], [endHour]:[endMinute], and [repeatDays] are evaluated.
     * `null` means the device's current local time zone ([TimeZone.getDefault]).
     */
    val timeZoneId: String? = null
) {
    val isRepeating: Boolean
        get() = repeatDays.isNotEmpty()

    val hasCustomTimeZone: Boolean
        get() = !timeZoneId.isNullOrBlank()

    val durationMs: Long
        get() = (endTimeMs - startTimeMs).coerceAtLeast(0L)

    fun effectiveTimeZone(defaultTimeZone: TimeZone = TimeZone.getDefault()): TimeZone =
        RecordingScheduleTimeZoneHelper.resolveTimeZone(timeZoneId, defaultTimeZone)

    fun effectiveStartHourMinute(timeZone: TimeZone = effectiveTimeZone()): Pair<Int, Int> {
        return if (startHour in 0..23 && startMinute in 0..59) {
            startHour to startMinute
        } else {
            RecordingScheduleTimeCalculator.extractLocalHourMinute(startTimeMs, timeZone)
        }
    }

    fun effectiveEndHourMinute(timeZone: TimeZone = effectiveTimeZone()): Pair<Int, Int> {
        return if (endHour in 0..23 && endMinute in 0..59) {
            endHour to endMinute
        } else {
            RecordingScheduleTimeCalculator.extractLocalHourMinute(endTimeMs, timeZone)
        }
    }

    fun toDataRadioStation(): DataRadioStation {
        return DataRadioStation(
            Name = stationName,
            StationUuid = stationUuid,
            StreamUrl = streamUrl,
            HomePageUrl = homePageUrl,
            IconUrl = iconUrl,
            Country = country,
            CountryCode = countryCode,
            State = state,
            TagsAll = tagsAll,
            Language = language,
            Codec = codec,
            Bitrate = bitrate,
            Hls = hls
        )
    }

    companion object {
        fun fromStation(
            station: DataRadioStation,
            startTimeMs: Long,
            endTimeMs: Long,
            startHour: Int = -1,
            startMinute: Int = -1,
            endHour: Int = -1,
            endMinute: Int = -1,
            repeatDays: Set<Int> = emptySet(),
            playAudio: Boolean = false,
            enabled: Boolean = true,
            id: String = UUID.randomUUID().toString(),
            createdAtMs: Long = System.currentTimeMillis(),
            timeZoneId: String? = null
        ): RecordingSchedule {
            val normalizedTzId = RecordingScheduleTimeZoneHelper.normalizeTimeZoneId(timeZoneId)
            val scheduleTz = RecordingScheduleTimeZoneHelper.resolveTimeZone(normalizedTzId)
            val resolvedStart = if (startHour in 0..23 && startMinute in 0..59) {
                startHour to startMinute
            } else {
                RecordingScheduleTimeCalculator.extractLocalHourMinute(startTimeMs, scheduleTz)
            }
            val resolvedEnd = if (endHour in 0..23 && endMinute in 0..59) {
                endHour to endMinute
            } else {
                RecordingScheduleTimeCalculator.extractLocalHourMinute(endTimeMs, scheduleTz)
            }
            return RecordingSchedule(
                id = id,
                stationUuid = station.StationUuid,
                stationName = station.Name,
                streamUrl = station.StreamUrl,
                homePageUrl = station.HomePageUrl,
                iconUrl = station.IconUrl,
                country = station.Country,
                countryCode = station.CountryCode,
                state = station.State,
                tagsAll = station.TagsAll,
                language = station.Language,
                codec = station.Codec,
                bitrate = station.Bitrate,
                hls = station.Hls,
                startTimeMs = startTimeMs,
                endTimeMs = endTimeMs,
                startHour = resolvedStart.first,
                startMinute = resolvedStart.second,
                endHour = resolvedEnd.first,
                endMinute = resolvedEnd.second,
                repeatDays = repeatDays.filter { it in Calendar.SUNDAY..Calendar.SATURDAY }.toSet(),
                playAudio = playAudio,
                enabled = enabled,
                createdAtMs = createdAtMs,
                timeZoneId = normalizedTzId
            )
        }
    }
}

data class ScheduleWindow(
    val startTimeMs: Long,
    val endTimeMs: Long,
    val crossesMidnight: Boolean
) {
    val durationMs: Long
        get() = (endTimeMs - startTimeMs).coerceAtLeast(0L)
}

enum class ScheduleValidationError {
    PAST_START_TIME,
    DURATION_TOO_SHORT,
    DURATION_TOO_LONG
}

data class DefaultScheduleSelection(
    val dateUtcMillis: Long,
    val startHour: Int,
    val startMinute: Int,
    val endHour: Int,
    val endMinute: Int
)

enum class RelativeDayRelation {
    SAME_DAY,
    TOMORROW,
    OTHER_DAY
}

object RecordingScheduleTimeCalculator {

    const val MIN_LEAD_TIME_MS: Long = 5_000L
    const val MIN_DURATION_MS: Long = 60_000L
    const val MAX_DURATION_MS: Long = 24L * 60L * 60L * 1000L
    const val MIN_DURATION_MINUTES: Int = 1
    const val MAX_DURATION_MINUTES: Int = 24 * 60
    const val DEFAULT_DURATION_MINUTES: Int = 60
    val DURATION_PRESET_MINUTES: List<Int> = listOf(30, 60, 120)

    private fun computeWindowForLocalDate(
        year: Int,
        monthZeroBased: Int,
        dayOfMonth: Int,
        startHour: Int,
        startMinute: Int,
        endHour: Int,
        endMinute: Int,
        timeZone: TimeZone
    ): ScheduleWindow {
        val startCal = Calendar.getInstance(timeZone).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, dayOfMonth)
            set(Calendar.HOUR_OF_DAY, startHour.coerceIn(0, 23))
            set(Calendar.MINUTE, startMinute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val endCal = Calendar.getInstance(timeZone).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, dayOfMonth)
            set(Calendar.HOUR_OF_DAY, endHour.coerceIn(0, 23))
            set(Calendar.MINUTE, endMinute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        var crossesMidnight = false
        if (endCal.timeInMillis <= startCal.timeInMillis) {
            endCal.add(Calendar.DAY_OF_MONTH, 1)
            crossesMidnight = true
        }

        return ScheduleWindow(
            startTimeMs = startCal.timeInMillis,
            endTimeMs = endCal.timeInMillis,
            crossesMidnight = crossesMidnight
        )
    }

    /**
     * Converts a UTC midnight date timestamp (as produced by Material 3 DatePicker) plus local
     * start/end clock times into epoch timestamps in [timeZone]. If the end clock time is equal
     * to or earlier than the start clock time, the end rolls over to the next calendar day.
     */
    fun computeWindow(
        selectedDateUtcMillis: Long,
        startHour: Int,
        startMinute: Int,
        endHour: Int,
        endMinute: Int,
        timeZone: TimeZone = TimeZone.getDefault()
    ): ScheduleWindow {
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = selectedDateUtcMillis
        }
        return computeWindowForLocalDate(
            year = utcCal.get(Calendar.YEAR),
            monthZeroBased = utcCal.get(Calendar.MONTH),
            dayOfMonth = utcCal.get(Calendar.DAY_OF_MONTH),
            startHour = startHour,
            startMinute = startMinute,
            endHour = endHour,
            endMinute = endMinute,
            timeZone = timeZone
        )
    }

    /**
     * Computes the next one-shot recording window (today if start is still in the future, else tomorrow).
     * Used when re-enabling a one-shot schedule whose previous date has already passed.
     */
    fun computeNextOneShotWindow(
        startHour: Int,
        startMinute: Int,
        endHour: Int,
        endMinute: Int,
        nowMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): ScheduleWindow {
        val today = Calendar.getInstance(timeZone).apply { timeInMillis = nowMs }
        val todayWindow = computeWindowForLocalDate(
            year = today.get(Calendar.YEAR),
            monthZeroBased = today.get(Calendar.MONTH),
            dayOfMonth = today.get(Calendar.DAY_OF_MONTH),
            startHour = startHour,
            startMinute = startMinute,
            endHour = endHour,
            endMinute = endMinute,
            timeZone = timeZone
        )
        if (todayWindow.startTimeMs > nowMs + MIN_LEAD_TIME_MS) {
            return todayWindow
        }
        today.add(Calendar.DAY_OF_YEAR, 1)
        return computeWindowForLocalDate(
            year = today.get(Calendar.YEAR),
            monthZeroBased = today.get(Calendar.MONTH),
            dayOfMonth = today.get(Calendar.DAY_OF_MONTH),
            startHour = startHour,
            startMinute = startMinute,
            endHour = endHour,
            endMinute = endMinute,
            timeZone = timeZone
        )
    }

    /**
     * Computes the earliest future recording window starting at [startHour]:[startMinute]
     * on any weekday in [repeatDays], rolling [endHour]:[endMinute] past midnight if needed.
     */
    fun computeNextRepeatingWindow(
        startHour: Int,
        startMinute: Int,
        endHour: Int,
        endMinute: Int,
        repeatDays: Set<Int>,
        nowMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): ScheduleWindow {
        val validDays = repeatDays.filter { it in Calendar.SUNDAY..Calendar.SATURDAY }.toSet()
        if (validDays.isEmpty()) {
            return computeNextOneShotWindow(startHour, startMinute, endHour, endMinute, nowMs, timeZone)
        }
        for (dayOffset in 0..7) {
            val candidate = Calendar.getInstance(timeZone).apply {
                timeInMillis = nowMs
                add(Calendar.DAY_OF_YEAR, dayOffset)
            }
            if (candidate.get(Calendar.DAY_OF_WEEK) in validDays) {
                val window = computeWindowForLocalDate(
                    year = candidate.get(Calendar.YEAR),
                    monthZeroBased = candidate.get(Calendar.MONTH),
                    dayOfMonth = candidate.get(Calendar.DAY_OF_MONTH),
                    startHour = startHour,
                    startMinute = startMinute,
                    endHour = endHour,
                    endMinute = endMinute,
                    timeZone = timeZone
                )
                if (window.startTimeMs > nowMs + 1_000L) {
                    return window
                }
            }
        }
        return computeNextOneShotWindow(startHour, startMinute, endHour, endMinute, nowMs, timeZone)
    }

    fun computeScheduleWindow(
        selectedDateUtcMillis: Long,
        startHour: Int,
        startMinute: Int,
        endHour: Int,
        endMinute: Int,
        repeatDays: Set<Int>,
        nowMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): ScheduleWindow {
        val validDays = repeatDays.filter { it in Calendar.SUNDAY..Calendar.SATURDAY }.toSet()
        return if (validDays.isEmpty()) {
            computeWindow(selectedDateUtcMillis, startHour, startMinute, endHour, endMinute, timeZone)
        } else {
            computeNextRepeatingWindow(startHour, startMinute, endHour, endMinute, validDays, nowMs, timeZone)
        }
    }

    fun validateWindow(
        window: ScheduleWindow,
        nowMs: Long = System.currentTimeMillis(),
        isRepeating: Boolean = false
    ): ScheduleValidationError? {
        if (!isRepeating && window.startTimeMs <= nowMs) {
            return ScheduleValidationError.PAST_START_TIME
        }
        val duration = window.endTimeMs - window.startTimeMs
        if (duration < MIN_DURATION_MS) {
            return ScheduleValidationError.DURATION_TOO_SHORT
        }
        if (duration > MAX_DURATION_MS) {
            return ScheduleValidationError.DURATION_TOO_LONG
        }
        return null
    }

    fun localDateToUtcMidnightMillis(year: Int, monthZeroBased: Int, dayOfMonth: Int): Long {
        return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, dayOfMonth)
        }.timeInMillis
    }

    fun dateUtcMillisFromLocalTimestamp(
        timestampMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        val local = Calendar.getInstance(timeZone).apply {
            timeInMillis = timestampMs
        }
        return localDateToUtcMidnightMillis(
            year = local.get(Calendar.YEAR),
            monthZeroBased = local.get(Calendar.MONTH),
            dayOfMonth = local.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun todayUtcMidnightMillis(
        nowMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long = dateUtcMillisFromLocalTimestamp(nowMs, timeZone)

    /**
     * Computes the end clock (hour, minute) resulting from starting at [startHour]:[startMinute]
     * and recording for [durationMinutes] (clamped to 1..1440 minutes).
     */
    fun computeEndHourMinute(
        startHour: Int,
        startMinute: Int,
        durationMinutes: Int
    ): Pair<Int, Int> {
        val clampedStartMinutes = startHour.coerceIn(0, 23) * 60 + startMinute.coerceIn(0, 59)
        val clampedDuration = durationMinutes.coerceIn(MIN_DURATION_MINUTES, MAX_DURATION_MINUTES)
        val endTotalMinutes = (clampedStartMinutes + clampedDuration) % (24 * 60)
        return (endTotalMinutes / 60) to (endTotalMinutes % 60)
    }

    /**
     * Derives the duration in whole minutes from an existing [RecordingSchedule], clamped to the
     * supported range [MIN_DURATION_MINUTES]..[MAX_DURATION_MINUTES].
     */
    fun durationMinutesOf(schedule: RecordingSchedule): Int {
        return ((schedule.durationMs + 30_000L) / 60_000L)
            .toInt()
            .coerceIn(MIN_DURATION_MINUTES, MAX_DURATION_MINUTES)
    }

    /**
     * Returns true if the local date/time combination ([selectedDateUtcMillis], [startHour],
     * [startMinute]) is already at or before [nowMs] in [timeZone].
     */
    fun isStartInPast(
        selectedDateUtcMillis: Long,
        startHour: Int,
        startMinute: Int,
        nowMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Boolean {
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = selectedDateUtcMillis
        }
        val startCal = Calendar.getInstance(timeZone).apply {
            set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
            set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
            set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
            set(Calendar.HOUR_OF_DAY, startHour.coerceIn(0, 23))
            set(Calendar.MINUTE, startMinute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return startCal.timeInMillis <= nowMs
    }

    /**
     * Returns true if a disabled one-shot schedule's start time has passed and it should be
     * pruned from the scheduled recordings overview.
     */
    fun isElapsedDisabledOneShot(
        schedule: RecordingSchedule,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean = !schedule.isRepeating && !schedule.enabled && schedule.startTimeMs <= nowMs

    fun extractLocalHourMinute(
        timestampMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Pair<Int, Int> {
        val local = Calendar.getInstance(timeZone).apply {
            timeInMillis = timestampMs
        }
        return local.get(Calendar.HOUR_OF_DAY) to local.get(Calendar.MINUTE)
    }

    fun defaultSelection(
        nowMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): DefaultScheduleSelection {
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMs
            add(Calendar.MINUTE, 5)
            val minute = get(Calendar.MINUTE)
            val remainder = minute % 5
            if (remainder != 0) {
                add(Calendar.MINUTE, 5 - remainder)
            }
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val dateUtcMillis = localDateToUtcMidnightMillis(
            year = cal.get(Calendar.YEAR),
            monthZeroBased = cal.get(Calendar.MONTH),
            dayOfMonth = cal.get(Calendar.DAY_OF_MONTH)
        )
        val startHour = cal.get(Calendar.HOUR_OF_DAY)
        val startMinute = cal.get(Calendar.MINUTE)

        val endCal = (cal.clone() as Calendar).apply {
            add(Calendar.HOUR_OF_DAY, 1)
        }
        return DefaultScheduleSelection(
            dateUtcMillis = dateUtcMillis,
            startHour = startHour,
            startMinute = startMinute,
            endHour = endCal.get(Calendar.HOUR_OF_DAY),
            endMinute = endCal.get(Calendar.MINUTE)
        )
    }

    fun formatClockTime(
        context: Context,
        epochMs: Long,
        locale: Locale = Locale.getDefault(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        return try {
            val is24Hour = DateFormat.is24HourFormat(context)
            val pattern = if (is24Hour) "HH:mm" else "h:mm a"
            SimpleDateFormat(pattern, locale).apply {
                this.timeZone = timeZone
            }.format(Date(epochMs))
        } catch (_: Throwable) {
            SimpleDateFormat("HH:mm", Locale.US).apply {
                this.timeZone = timeZone
            }.format(Date(epochMs))
        }
    }

    fun formatClockTime(hour: Int, minute: Int, is24Hour: Boolean, locale: Locale = Locale.getDefault()): String {
        return try {
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
                set(Calendar.MINUTE, minute.coerceIn(0, 59))
                set(Calendar.SECOND, 0)
            }
            val pattern = if (is24Hour) "HH:mm" else "h:mm a"
            SimpleDateFormat(pattern, locale).format(cal.time)
        } catch (_: Throwable) {
            String.format(Locale.US, "%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))
        }
    }

    fun formatDateUtc(dateUtcMillis: Long, locale: Locale = Locale.getDefault()): String {
        return try {
            val sdf = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, locale)
            sdf.timeZone = TimeZone.getTimeZone("UTC")
            sdf.format(Date(dateUtcMillis))
        } catch (_: Throwable) {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }.format(Date(dateUtcMillis))
        }
    }

    fun formatLocalDate(
        epochMs: Long,
        locale: Locale = Locale.getDefault(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        return try {
            val df = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, locale)
            df.timeZone = timeZone
            df.format(Date(epochMs))
        } catch (_: Throwable) {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                this.timeZone = timeZone
            }.format(Date(epochMs))
        }
    }

    /**
     * Full localized date string (including weekday, e.g. "Saturday, December 12, 2026")
     * suitable for clear TalkBack screen reader announcements.
     */
    fun formatAccessibleDateUtc(dateUtcMillis: Long, locale: Locale = Locale.getDefault()): String {
        return try {
            val sdf = java.text.DateFormat.getDateInstance(java.text.DateFormat.FULL, locale)
            sdf.timeZone = TimeZone.getTimeZone("UTC")
            sdf.format(Date(dateUtcMillis))
        } catch (_: Throwable) {
            formatDateUtc(dateUtcMillis, locale)
        }
    }

    fun formatAccessibleLocalDate(
        epochMs: Long,
        locale: Locale = Locale.getDefault(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        return try {
            val df = java.text.DateFormat.getDateInstance(java.text.DateFormat.FULL, locale)
            df.timeZone = timeZone
            df.format(Date(epochMs))
        } catch (_: Throwable) {
            formatLocalDate(epochMs, locale, timeZone)
        }
    }

    /**
     * Localized minute-only duration string (e.g. "60 minutes" / "60 Minuten") for TalkBack and UI.
     */
    fun formatAccessibleMinutes(minutes: Int, locale: Locale = Locale.getDefault()): String {
        val safeMinutes = minutes.coerceAtLeast(0)
        return try {
            MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE)
                .formatMeasures(Measure(safeMinutes, MeasureUnit.MINUTE))
        } catch (_: Throwable) {
            "$safeMinutes min"
        }
    }

    fun localDayKey(epochMs: Long, timeZone: TimeZone = TimeZone.getDefault()): Int {
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = epochMs }
        return cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)
    }

    fun relativeDayRelation(
        nowMs: Long,
        targetMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): RelativeDayRelation {
        val nowCal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMs }
        val targetCal = Calendar.getInstance(timeZone).apply { timeInMillis = targetMs }

        if (nowCal.get(Calendar.YEAR) == targetCal.get(Calendar.YEAR) &&
            nowCal.get(Calendar.DAY_OF_YEAR) == targetCal.get(Calendar.DAY_OF_YEAR)
        ) {
            return RelativeDayRelation.SAME_DAY
        }

        nowCal.add(Calendar.DAY_OF_YEAR, 1)
        if (nowCal.get(Calendar.YEAR) == targetCal.get(Calendar.YEAR) &&
            nowCal.get(Calendar.DAY_OF_YEAR) == targetCal.get(Calendar.DAY_OF_YEAR)
        ) {
            return RelativeDayRelation.TOMORROW
        }

        return RelativeDayRelation.OTHER_DAY
    }

    /**
     * Pure helper for formatting a planned recording end time relative to [nowMs], making
     * midnight rollovers explicit ("Tomorrow, 01:00" or "Tomorrow (Dec 13), 01:00").
     */
    fun formatEndTimeDisplay(
        endTimeMs: Long,
        nowMs: Long,
        is24Hour: Boolean,
        tomorrowTemplate: String,
        tomorrowWithDateTemplate: String? = null,
        otherDateTemplate: String,
        includeDateForTomorrow: Boolean = false,
        locale: Locale = Locale.getDefault(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val pattern = if (is24Hour) "HH:mm" else "h:mm a"
        val clock = try {
            SimpleDateFormat(pattern, locale).apply {
                this.timeZone = timeZone
            }.format(Date(endTimeMs))
        } catch (_: Throwable) {
            SimpleDateFormat("HH:mm", Locale.US).apply {
                this.timeZone = timeZone
            }.format(Date(endTimeMs))
        }

        return when (relativeDayRelation(nowMs = nowMs, targetMs = endTimeMs, timeZone = timeZone)) {
            RelativeDayRelation.SAME_DAY -> clock
            RelativeDayRelation.TOMORROW -> {
                if (includeDateForTomorrow && !tomorrowWithDateTemplate.isNullOrBlank()) {
                    val dateStr = formatLocalDate(endTimeMs, locale, timeZone)
                    try {
                        String.format(locale, tomorrowWithDateTemplate, dateStr, clock)
                    } catch (_: Throwable) {
                        "$dateStr, $clock"
                    }
                } else {
                    try {
                        String.format(locale, tomorrowTemplate, clock)
                    } catch (_: Throwable) {
                        clock
                    }
                }
            }
            RelativeDayRelation.OTHER_DAY -> {
                val dateStr = formatLocalDate(endTimeMs, locale, timeZone)
                try {
                    String.format(locale, otherDateTemplate, dateStr, clock)
                } catch (_: Throwable) {
                    "$dateStr, $clock"
                }
            }
        }
    }

    fun formatEndTimeForContext(
        context: Context,
        endTimeMs: Long,
        nowMs: Long = System.currentTimeMillis(),
        includeDateForTomorrow: Boolean = false,
        locale: Locale = Locale.getDefault()
    ): String {
        val is24Hour = try {
            DateFormat.is24HourFormat(context)
        } catch (_: Throwable) {
            true
        }
        val tomorrowTemplate = try {
            context.getString(R.string.recording_end_tomorrow)
        } catch (_: Throwable) {
            "Tomorrow, %1\$s"
        }
        val tomorrowWithDateTemplate = try {
            context.getString(R.string.recording_end_tomorrow_with_date)
        } catch (_: Throwable) {
            "Tomorrow (%1\$s), %2\$s"
        }
        return formatEndTimeDisplay(
            endTimeMs = endTimeMs,
            nowMs = nowMs,
            is24Hour = is24Hour,
            tomorrowTemplate = tomorrowTemplate,
            tomorrowWithDateTemplate = tomorrowWithDateTemplate,
            otherDateTemplate = "%1\$s, %2\$s",
            includeDateForTomorrow = includeDateForTomorrow,
            locale = locale
        )
    }

    fun orderedWeekdays(firstDayOfWeek: Int = Calendar.MONDAY): List<Int> {
        val start = if (firstDayOfWeek in Calendar.SUNDAY..Calendar.SATURDAY) firstDayOfWeek else Calendar.MONDAY
        return (0 until 7).map { offset ->
            ((start - 1 + offset) % 7) + 1
        }
    }

    fun formatWeekdaySummary(
        repeatDays: Set<Int>,
        weekdayLabels: List<String>,
        firstDayOfWeek: Int = Calendar.MONDAY
    ): String {
        if (repeatDays.isEmpty() || weekdayLabels.size < 7) return ""
        return orderedWeekdays(firstDayOfWeek)
            .filter { it in repeatDays }
            .mapNotNull { dayOfWeek -> weekdayLabels.getOrNull(dayOfWeek - 1) }
            .joinToString(", ")
    }

    fun formatScheduleDetail(
        schedule: RecordingSchedule,
        weekdayLabels: List<String>,
        locale: Locale = Locale.getDefault(),
        timeZone: TimeZone = schedule.effectiveTimeZone()
    ): String {
        return if (schedule.isRepeating) {
            val firstDay = Calendar.getInstance(locale).firstDayOfWeek
            formatWeekdaySummary(schedule.repeatDays, weekdayLabels, firstDay)
        } else {
            val startDate = formatLocalDate(schedule.startTimeMs, locale, timeZone)
            val endDate = formatLocalDate(schedule.endTimeMs, locale, timeZone)
            if (startDate == endDate) startDate else "$startDate – $endDate"
        }
    }

    fun formatScheduleSummary(
        context: Context,
        startTimeMs: Long,
        endTimeMs: Long,
        locale: Locale = Locale.getDefault(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val startDate = formatLocalDate(startTimeMs, locale, timeZone)
        val endDate = formatLocalDate(endTimeMs, locale, timeZone)
        val startClock = formatClockTime(context, startTimeMs, locale, timeZone)
        val endClock = formatClockTime(context, endTimeMs, locale, timeZone)
        return if (startDate == endDate) {
            "$startDate, $startClock – $endClock"
        } else {
            "$startDate $startClock – $endDate $endClock"
        }
    }

    fun formatScheduleSummary(
        context: Context,
        schedule: RecordingSchedule,
        weekdayLabels: List<String>,
        locale: Locale = Locale.getDefault()
    ): String {
        val scheduleTz = schedule.effectiveTimeZone()
        val baseSummary = if (!schedule.isRepeating) {
            formatScheduleSummary(context, schedule.startTimeMs, schedule.endTimeMs, locale, scheduleTz)
        } else {
            val is24Hour = try {
                DateFormat.is24HourFormat(context)
            } catch (_: Throwable) {
                true
            }
            val (sH, sM) = schedule.effectiveStartHourMinute(scheduleTz)
            val (eH, eM) = schedule.effectiveEndHourMinute(scheduleTz)
            val startClock = formatClockTime(sH, sM, is24Hour, locale)
            val endClock = formatClockTime(eH, eM, is24Hour, locale)
            val firstDay = Calendar.getInstance(locale).firstDayOfWeek
            val days = formatWeekdaySummary(schedule.repeatDays, weekdayLabels, firstDay)
            if (days.isNotBlank()) "$startClock – $endClock · $days" else "$startClock – $endClock"
        }
        return if (schedule.hasCustomTimeZone && !RecordingScheduleTimeZoneHelper.isSameTimeZone(schedule.timeZoneId)) {
            val tzLabel = RecordingScheduleTimeZoneHelper.formatShortLabel(
                timeZoneId = schedule.timeZoneId,
                atMillis = schedule.startTimeMs
            )
            "$baseSummary · $tzLabel"
        } else {
            baseSummary
        }
    }

    fun formatScheduleAccessibility(
        context: Context,
        startTimeMs: Long,
        endTimeMs: Long,
        locale: Locale = Locale.getDefault(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val longDate = { epochMs: Long ->
            try {
                java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG, locale).apply {
                    this.timeZone = timeZone
                }.format(Date(epochMs))
            } catch (_: Throwable) {
                formatLocalDate(epochMs, locale, timeZone)
            }
        }
        val startDate = longDate(startTimeMs)
        val endDate = longDate(endTimeMs)
        val startClock = formatClockTime(context, startTimeMs, locale, timeZone)
        val endClock = formatClockTime(context, endTimeMs, locale, timeZone)
        return if (localDayKey(startTimeMs, timeZone) == localDayKey(endTimeMs, timeZone)) {
            "$startClock – $endClock, $startDate"
        } else {
            "$startDate $startClock – $endDate $endClock"
        }
    }

    fun formatScheduleAccessibility(
        context: Context,
        schedule: RecordingSchedule,
        repeatPrefix: String,
        locale: Locale = Locale.getDefault(),
        timeZone: TimeZone = schedule.effectiveTimeZone()
    ): String {
        val baseAccessible = if (!schedule.isRepeating) {
            formatScheduleAccessibility(context, schedule.startTimeMs, schedule.endTimeMs, locale, timeZone)
        } else {
            val is24Hour = try {
                DateFormat.is24HourFormat(context)
            } catch (_: Throwable) {
                true
            }
            val (sH, sM) = schedule.effectiveStartHourMinute(timeZone)
            val (eH, eM) = schedule.effectiveEndHourMinute(timeZone)
            val startClock = formatClockTime(sH, sM, is24Hour, locale)
            val endClock = formatClockTime(eH, eM, is24Hour, locale)
            val firstDay = Calendar.getInstance(locale).firstDayOfWeek
            val fullWeekdays = try {
                java.text.DateFormatSymbols.getInstance(locale).weekdays
            } catch (_: Throwable) {
                emptyArray()
            }
            val names = orderedWeekdays(firstDay)
                .filter { it in schedule.repeatDays }
                .mapNotNull { dayOfWeek ->
                    fullWeekdays.getOrNull(dayOfWeek)?.takeIf { it.isNotBlank() }
                }
                .joinToString(", ")
            if (names.isNotBlank()) {
                "$startClock – $endClock, $repeatPrefix: $names"
            } else {
                "$startClock – $endClock, $repeatPrefix"
            }
        }
        return if (schedule.hasCustomTimeZone && !RecordingScheduleTimeZoneHelper.isSameTimeZone(schedule.timeZoneId)) {
            val tzAccessible = RecordingScheduleTimeZoneHelper.formatAccessibleLabel(
                timeZoneId = schedule.timeZoneId,
                atMillis = schedule.startTimeMs,
                locale = locale
            )
            "$baseAccessible, $tzAccessible"
        } else {
            baseAccessible
        }
    }

    /**
     * Formats a remaining duration safely for compact UI/notification display.
     * Never throws on negative or huge values.
     */
    fun formatRemainingCompact(remainingMs: Long): String {
        if (remainingMs <= 0L) return "0m"
        val totalSeconds = remainingMs / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return when {
            (hours > 0L) && (minutes > 0L) -> "${hours}h ${minutes}m"
            hours > 0L -> "${hours}h"
            minutes > 0L -> "${minutes}m"
            else -> "${seconds.coerceAtLeast(1L)}s"
        }
    }
}

enum class ScheduleStationSourceType {
    CURRENT,
    FAVORITES,
    PLAYLIST,
    RECENT,
    CUSTOM
}

data class ScheduleStationSource(
    val key: String,
    val type: ScheduleStationSourceType,
    val playlistName: String? = null,
    val stations: List<DataRadioStation>
)

object ScheduleStationPickerHelper {
    const val KEY_CURRENT = "current"
    const val KEY_FAVORITES = "favorites"
    const val KEY_RECENT = "recent"
    const val KEY_CUSTOM = "custom"
    const val PLAYLIST_KEY_PREFIX = "playlist:"

    /**
     * Builds the ordered, non-empty station source list for the two-step station picker:
     * Currently playing, Favorites, each non-empty Playlist, Recently played, Custom stations.
     * Stations are deduplicated within each source (not across sources), so selecting a playlist
     * always displays all stations belonging to that playlist.
     */
    fun buildSources(
        currentStation: DataRadioStation?,
        favorites: List<DataRadioStation>,
        favoriteLists: List<FavoriteListEntity>,
        favoriteListItems: List<FavoriteListItemEntity>,
        history: List<DataRadioStation>,
        customStations: List<DataRadioStation>
    ): List<ScheduleStationSource> {
        val sources = mutableListOf<ScheduleStationSource>()

        if (currentStation != null && currentStation.StationUuid.isNotBlank()) {
            sources.add(
                ScheduleStationSource(
                    key = KEY_CURRENT,
                    type = ScheduleStationSourceType.CURRENT,
                    stations = listOf(currentStation)
                )
            )
        }

        val validFavorites = deduplicateValidStations(favorites)
        if (validFavorites.isNotEmpty()) {
            sources.add(
                ScheduleStationSource(
                    key = KEY_FAVORITES,
                    type = ScheduleStationSourceType.FAVORITES,
                    stations = validFavorites
                )
            )
        }

        if (favoriteLists.isNotEmpty() && favoriteListItems.isNotEmpty()) {
            val stationByUuid = HashMap<String, DataRadioStation>()
            currentStation?.takeIf { it.StationUuid.isNotBlank() }?.let { stationByUuid[it.StationUuid] = it }
            history.forEach { if (it.StationUuid.isNotBlank()) stationByUuid[it.StationUuid] = it }
            customStations.forEach { if (it.StationUuid.isNotBlank()) stationByUuid[it.StationUuid] = it }
            validFavorites.forEach { stationByUuid[it.StationUuid] = it }

            val itemsByListId = favoriteListItems.groupBy { it.listId }
            val orderedLists = favoriteLists.sortedWith(
                compareBy<FavoriteListEntity> { it.displayOrder }.thenBy { it.createdAt }
            )
            for (list in orderedLists) {
                val resolved = itemsByListId[list.id]
                    .orEmpty()
                    .sortedWith(compareBy<FavoriteListItemEntity> { it.displayOrder }.thenBy { it.addedAt })
                    .mapNotNull { item -> stationByUuid[item.stationUuid] }
                    .let(::deduplicateValidStations)
                if (resolved.isNotEmpty()) {
                    sources.add(
                        ScheduleStationSource(
                            key = "$PLAYLIST_KEY_PREFIX${list.id}",
                            type = ScheduleStationSourceType.PLAYLIST,
                            playlistName = list.name,
                            stations = resolved
                        )
                    )
                }
            }
        }

        val validRecent = deduplicateValidStations(history)
        if (validRecent.isNotEmpty()) {
            sources.add(
                ScheduleStationSource(
                    key = KEY_RECENT,
                    type = ScheduleStationSourceType.RECENT,
                    stations = validRecent
                )
            )
        }

        val validCustom = deduplicateValidStations(customStations)
        if (validCustom.isNotEmpty()) {
            sources.add(
                ScheduleStationSource(
                    key = KEY_CUSTOM,
                    type = ScheduleStationSourceType.CUSTOM,
                    stations = validCustom
                )
            )
        }

        return sources
    }

    fun defaultSourceKey(sources: List<ScheduleStationSource>): String? {
        if (sources.isEmpty()) return null
        return sources.firstOrNull { it.type == ScheduleStationSourceType.FAVORITES }?.key
            ?: sources.first().key
    }

    private fun deduplicateValidStations(stations: List<DataRadioStation>): List<DataRadioStation> {
        val seen = HashSet<String>()
        return stations.filter { it.StationUuid.isNotBlank() && seen.add(it.StationUuid) }
    }
}

@Serializable
enum class RecordingScheduleFailureReason {
    MISSED_WINDOW,
    BACKGROUND_START_BLOCKED,
    EXACT_ALARM_PERMISSION_MISSING,
    INVALID_STREAM_URL,
    NETWORK_OR_STREAM_ERROR,
    STORAGE_WRITE_ERROR,
    EMPTY_RECORDING,
    UNEXPECTED_ERROR;

    fun messageResId(): Int = when (this) {
        MISSED_WINDOW -> R.string.recording_failed_missed
        BACKGROUND_START_BLOCKED -> R.string.schedule_recording_battery_title
        EXACT_ALARM_PERMISSION_MISSING -> R.string.schedule_recording_permission_title
        INVALID_STREAM_URL -> R.string.error_stream_url
        NETWORK_OR_STREAM_ERROR -> R.string.error_station_load
        STORAGE_WRITE_ERROR -> R.string.database_error_no_space
        EMPTY_RECORDING -> R.string.error_play_stream
        UNEXPECTED_ERROR -> R.string.recording_failed
    }
}

@Serializable
data class RecordingScheduleFailure(
    val id: String = UUID.randomUUID().toString(),
    val scheduleId: String,
    val stationUuid: String,
    val stationName: String,
    val iconUrl: String = "",
    val scheduledStartTimeMs: Long = 0L,
    val scheduledEndTimeMs: Long = 0L,
    val failedAtMs: Long = System.currentTimeMillis(),
    val reason: RecordingScheduleFailureReason,
    val detail: String = ""
)
