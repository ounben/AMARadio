package com.ounben.amaradio.alarm

import android.content.Context
import com.ounben.amaradio.recorder.schedule.RecordingScheduleTimeCalculator
import com.ounben.amaradio.station.DataRadioStation
import kotlinx.serialization.Serializable
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

const val RADIO_ALARM_TAG = "RadioAlarm"

@Serializable
data class RadioAlarm(
    val id: String = UUID.randomUUID().toString(),
    val stationUuid: String,
    val stationName: String,
    val streamUrl: String,
    val iconUrl: String = "",
    val homepage: String = "",
    val country: String = "",
    val tags: String = "",
    val codec: String = "",
    val bitrate: Int = 0,
    val hour: Int,
    val minute: Int,
    /**
     * Set of [Calendar.SUNDAY] (1) .. [Calendar.SATURDAY] (7).
     * Empty means a one-shot alarm for a specific date and time.
     */
    val repeatDays: Set<Int> = emptySet(),
    val nextTriggerTimeMs: Long,
    val enabled: Boolean = true,
    val createdAtMs: Long = System.currentTimeMillis()
) {
    val isRepeating: Boolean
        get() = repeatDays.isNotEmpty()

    fun toDataRadioStation(): DataRadioStation {
        return DataRadioStation(
            StationUuid = stationUuid,
            Name = stationName,
            StreamUrl = streamUrl,
            HomePageUrl = homepage,
            IconUrl = iconUrl,
            Country = country,
            TagsAll = tags,
            Codec = codec,
            Bitrate = bitrate
        ).apply {
            playableUrl = streamUrl
        }
    }

    companion object {
        fun fromStation(
            station: DataRadioStation,
            hour: Int,
            minute: Int,
            repeatDays: Set<Int>,
            nextTriggerTimeMs: Long,
            id: String = UUID.randomUUID().toString(),
            enabled: Boolean = true,
            createdAtMs: Long = System.currentTimeMillis()
        ): RadioAlarm {
            val resolvedUrl = station.playableUrl?.takeIf { it.isNotBlank() } ?: station.StreamUrl
            return RadioAlarm(
                id = id,
                stationUuid = station.StationUuid,
                stationName = station.Name.ifBlank { "Radio" },
                streamUrl = resolvedUrl,
                iconUrl = station.IconUrl,
                homepage = station.HomePageUrl,
                country = station.Country,
                tags = station.TagsAll,
                codec = station.Codec,
                bitrate = station.Bitrate,
                hour = hour.coerceIn(0, 23),
                minute = minute.coerceIn(0, 59),
                repeatDays = repeatDays.filter { it in Calendar.SUNDAY..Calendar.SATURDAY }.toSet(),
                nextTriggerTimeMs = nextTriggerTimeMs,
                enabled = enabled,
                createdAtMs = createdAtMs
            )
        }
    }
}

enum class AlarmValidationError {
    PAST_TIME
}

data class AlarmDefaultSelection(
    val dateUtcMillis: Long,
    val hour: Int,
    val minute: Int
)

object RadioAlarmTimeCalculator {
    const val MIN_LEAD_TIME_MS = 5_000L

    /**
     * Returns a clean default one-shot selection (now + 10 min, rounded up to a 5-minute mark).
     */
    fun defaultSelection(
        nowMs: Long = System.currentTimeMillis(),
        zone: TimeZone = TimeZone.getDefault()
    ): AlarmDefaultSelection {
        val local = Calendar.getInstance(zone).apply {
            timeInMillis = nowMs
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.MINUTE, 10)
            val rem = get(Calendar.MINUTE) % 5
            if (rem != 0) {
                add(Calendar.MINUTE, 5 - rem)
            }
        }
        val utcDate = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(
                local.get(Calendar.YEAR),
                local.get(Calendar.MONTH),
                local.get(Calendar.DAY_OF_MONTH),
                0,
                0,
                0
            )
        }
        return AlarmDefaultSelection(
            dateUtcMillis = utcDate.timeInMillis,
            hour = local.get(Calendar.HOUR_OF_DAY),
            minute = local.get(Calendar.MINUTE)
        )
    }

    /**
     * Converts a local epoch timestamp into the UTC-midnight millis expected by Material 3 DatePicker.
     */
    fun dateUtcMillisFromLocalTimestamp(
        timestampMs: Long,
        zone: TimeZone = TimeZone.getDefault()
    ): Long {
        val local = Calendar.getInstance(zone).apply {
            timeInMillis = timestampMs
        }
        val utcDate = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(
                local.get(Calendar.YEAR),
                local.get(Calendar.MONTH),
                local.get(Calendar.DAY_OF_MONTH),
                0,
                0,
                0
            )
        }
        return utcDate.timeInMillis
    }

    /**
     * Combines a Material 3 DatePicker UTC-midnight date with local [hour] and [minute].
     */
    fun computeOneShotTriggerMs(
        selectedDateUtcMillis: Long,
        hour: Int,
        minute: Int,
        zone: TimeZone = TimeZone.getDefault()
    ): Long {
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = selectedDateUtcMillis
        }
        val localCal = Calendar.getInstance(zone).apply {
            clear()
            set(
                utcCal.get(Calendar.YEAR),
                utcCal.get(Calendar.MONTH),
                utcCal.get(Calendar.DAY_OF_MONTH),
                hour.coerceIn(0, 23),
                minute.coerceIn(0, 59),
                0
            )
            set(Calendar.MILLISECOND, 0)
        }
        return localCal.timeInMillis
    }

    /**
     * Computes the next occurrence of [hour]:[minute] (today if still in the future, else tomorrow).
     * Used when re-enabling a one-shot alarm whose previous date has already passed.
     */
    fun computeNextOneShotOccurrenceMs(
        hour: Int,
        minute: Int,
        nowMs: Long = System.currentTimeMillis(),
        zone: TimeZone = TimeZone.getDefault()
    ): Long {
        val clampedHour = hour.coerceIn(0, 23)
        val clampedMinute = minute.coerceIn(0, 59)
        val candidate = Calendar.getInstance(zone).apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, clampedHour)
            set(Calendar.MINUTE, clampedMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (candidate.timeInMillis <= nowMs + MIN_LEAD_TIME_MS) {
            candidate.add(Calendar.DAY_OF_YEAR, 1)
        }
        return candidate.timeInMillis
    }

    /**
     * Computes the earliest future trigger timestamp matching [hour]:[minute] on any weekday in [repeatDays].
     */
    fun computeNextRepeatingTriggerMs(
        hour: Int,
        minute: Int,
        repeatDays: Set<Int>,
        nowMs: Long = System.currentTimeMillis(),
        zone: TimeZone = TimeZone.getDefault()
    ): Long {
        val validDays = repeatDays.filter { it in Calendar.SUNDAY..Calendar.SATURDAY }.toSet()
        if (validDays.isEmpty()) {
            return computeNextOneShotOccurrenceMs(hour, minute, nowMs, zone)
        }
        val clampedHour = hour.coerceIn(0, 23)
        val clampedMinute = minute.coerceIn(0, 59)
        for (dayOffset in 0..7) {
            val candidate = Calendar.getInstance(zone).apply {
                timeInMillis = nowMs
                add(Calendar.DAY_OF_YEAR, dayOffset)
                set(Calendar.HOUR_OF_DAY, clampedHour)
                set(Calendar.MINUTE, clampedMinute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val dayOfWeek = candidate.get(Calendar.DAY_OF_WEEK)
            if (dayOfWeek in validDays && candidate.timeInMillis > nowMs + 1_000L) {
                return candidate.timeInMillis
            }
        }
        return computeNextOneShotOccurrenceMs(clampedHour, clampedMinute, nowMs, zone)
    }

    fun computeTriggerTimeMs(
        selectedDateUtcMillis: Long,
        hour: Int,
        minute: Int,
        repeatDays: Set<Int>,
        nowMs: Long = System.currentTimeMillis(),
        zone: TimeZone = TimeZone.getDefault()
    ): Long {
        val validDays = repeatDays.filter { it in Calendar.SUNDAY..Calendar.SATURDAY }.toSet()
        return if (validDays.isEmpty()) {
            computeOneShotTriggerMs(selectedDateUtcMillis, hour, minute, zone)
        } else {
            computeNextRepeatingTriggerMs(hour, minute, validDays, nowMs, zone)
        }
    }

    fun validateTriggerTime(
        triggerTimeMs: Long,
        isRepeating: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): AlarmValidationError? {
        if (!isRepeating && triggerTimeMs <= nowMs + MIN_LEAD_TIME_MS) {
            return AlarmValidationError.PAST_TIME
        }
        return null
    }

    /**
     * Returns the 7 [Calendar] day-of-week constants ordered starting at [firstDayOfWeek]
     * (e.g., Monday..Sunday in Germany, Sunday..Saturday in the US).
     */
    fun orderedWeekdays(firstDayOfWeek: Int = Calendar.MONDAY): List<Int> {
        val start = if (firstDayOfWeek in Calendar.SUNDAY..Calendar.SATURDAY) firstDayOfWeek else Calendar.MONDAY
        return (0 until 7).map { offset ->
            ((start - 1 + offset) % 7) + 1
        }
    }

    /**
     * Formats selected [repeatDays] using the localized `R.array.weekdays` labels (indexed Sunday=0 .. Saturday=6),
     * ordered starting from [firstDayOfWeek].
     */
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

    fun formatAlarmScheduleDetail(
        alarm: RadioAlarm,
        weekdayLabels: List<String>,
        locale: Locale = Locale.getDefault()
    ): String {
        return if (alarm.isRepeating) {
            val firstDay = Calendar.getInstance(locale).firstDayOfWeek
            formatWeekdaySummary(alarm.repeatDays, weekdayLabels, firstDay)
        } else {
            RecordingScheduleTimeCalculator.formatLocalDate(alarm.nextTriggerTimeMs, locale)
        }
    }

    /**
     * Formats an alarm's schedule with full weekday names or long localized date
     * so TalkBack reads existing alarm times unambiguously without cryptic abbreviations.
     */
    fun formatAlarmScheduleAccessibility(
        alarm: RadioAlarm,
        repeatPrefix: String,
        locale: Locale = Locale.getDefault()
    ): String {
        return if (alarm.isRepeating) {
            val firstDay = Calendar.getInstance(locale).firstDayOfWeek
            val fullWeekdays = try {
                java.text.DateFormatSymbols.getInstance(locale).weekdays
            } catch (_: Throwable) {
                emptyArray()
            }
            val names = orderedWeekdays(firstDay)
                .filter { it in alarm.repeatDays }
                .mapNotNull { dayOfWeek ->
                    fullWeekdays.getOrNull(dayOfWeek)?.takeIf { it.isNotBlank() }
                }
                .joinToString(", ")
            if (names.isNotBlank()) "$repeatPrefix: $names" else repeatPrefix
        } else {
            try {
                java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG, locale)
                    .format(java.util.Date(alarm.nextTriggerTimeMs))
            } catch (_: Throwable) {
                RecordingScheduleTimeCalculator.formatLocalDate(alarm.nextTriggerTimeMs, locale)
            }
        }
    }

    fun formatAlarmSummary(
        context: Context,
        alarm: RadioAlarm,
        weekdayLabels: List<String>,
        locale: Locale = Locale.getDefault()
    ): String {
        val is24Hour = try {
            android.text.format.DateFormat.is24HourFormat(context)
        } catch (_: Throwable) {
            true
        }
        val clock = RecordingScheduleTimeCalculator.formatClockTime(alarm.hour, alarm.minute, is24Hour, locale)
        return if (alarm.isRepeating) {
            val firstDay = Calendar.getInstance(locale).firstDayOfWeek
            val days = formatWeekdaySummary(alarm.repeatDays, weekdayLabels, firstDay)
            if (days.isNotBlank()) "$clock · $days" else clock
        } else {
            val date = RecordingScheduleTimeCalculator.formatLocalDate(alarm.nextTriggerTimeMs, locale)
            "$date, $clock"
        }
    }
}
