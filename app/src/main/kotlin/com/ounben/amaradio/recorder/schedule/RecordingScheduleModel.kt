package com.ounben.amaradio.recorder.schedule

import android.content.Context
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
    val createdAtMs: Long = System.currentTimeMillis()
) {
    val durationMs: Long
        get() = (endTimeMs - startTimeMs).coerceAtLeast(0L)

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
            id: String = UUID.randomUUID().toString(),
            createdAtMs: Long = System.currentTimeMillis()
        ): RecordingSchedule {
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
                createdAtMs = createdAtMs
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

    const val MIN_DURATION_MS: Long = 60_000L
    const val MAX_DURATION_MS: Long = 24L * 60L * 60L * 1000L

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
        val year = utcCal.get(Calendar.YEAR)
        val month = utcCal.get(Calendar.MONTH)
        val day = utcCal.get(Calendar.DAY_OF_MONTH)

        val startCal = Calendar.getInstance(timeZone).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, startHour.coerceIn(0, 23))
            set(Calendar.MINUTE, startMinute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val endCal = Calendar.getInstance(timeZone).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, day)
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

    fun validateWindow(
        window: ScheduleWindow,
        nowMs: Long = System.currentTimeMillis()
    ): ScheduleValidationError? {
        if (window.startTimeMs <= nowMs) {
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

    fun formatClockTime(context: Context, epochMs: Long, locale: Locale = Locale.getDefault()): String {
        return try {
            val is24Hour = DateFormat.is24HourFormat(context)
            val pattern = if (is24Hour) "HH:mm" else "h:mm a"
            SimpleDateFormat(pattern, locale).format(Date(epochMs))
        } catch (_: Throwable) {
            SimpleDateFormat("HH:mm", Locale.US).format(Date(epochMs))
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

    fun formatScheduleSummary(
        context: Context,
        startTimeMs: Long,
        endTimeMs: Long,
        locale: Locale = Locale.getDefault()
    ): String {
        val startDate = formatLocalDate(startTimeMs, locale)
        val endDate = formatLocalDate(endTimeMs, locale)
        val startClock = formatClockTime(context, startTimeMs, locale)
        val endClock = formatClockTime(context, endTimeMs, locale)
        return if (startDate == endDate) {
            "$startDate, $startClock – $endClock"
        } else {
            "$startDate $startClock – $endDate $endClock"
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
