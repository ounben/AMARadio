package com.ounben.amaradio.recorder.schedule

import com.ounben.amaradio.station.DataRadioStation
import java.time.ZoneId
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

data class TimeZoneOption(
    val id: String,
    val city: String,
    val displayName: String,
    val utcOffsetLabel: String,
    val offsetMs: Int,
    val searchableText: String
)

data class StationTimeZoneSuggestion(
    val countryCode: String,
    val candidateZoneIds: List<String>,
    val recommendedZoneId: String?
)

data class LocalTimeConversionPreview(
    val visualText: String,
    val accessibleText: String
)

/**
 * Resolves, formats, and suggests IANA time zones for scheduled recordings without requiring
 * external libraries (uses Android ICU on-device with a JVM fallback for unit tests).
 */
object RecordingScheduleTimeZoneHelper {

    private val ALLOWED_REGION_PREFIXES = listOf(
        "Africa/",
        "America/",
        "Antarctica/",
        "Arctic/",
        "Asia/",
        "Atlantic/",
        "Australia/",
        "Europe/",
        "Indian/",
        "Pacific/"
    )

    private val EXCLUDED_LEGACY_IDS = setOf(
        "America/Argentina/ComodRivadavia",
        "America/Atka",
        "America/Buenos_Aires",
        "America/Catamarca",
        "America/Coral_Harbour",
        "America/Cordoba",
        "America/Ensenada",
        "America/Fort_Wayne",
        "America/Godthab",
        "America/Indianapolis",
        "America/Jujuy",
        "America/Knox_IN",
        "America/Louisville",
        "America/Mendoza",
        "America/Montreal",
        "America/Nipigon",
        "America/Pangnirtung",
        "America/Porto_Acre",
        "America/Rainy_River",
        "America/Rosario",
        "America/Santa_Isabel",
        "America/Shiprock",
        "America/Thunder_Bay",
        "America/Virgin",
        "America/Yellowknife",
        "Asia/Ashkhabad",
        "Asia/Calcutta",
        "Asia/Chongqing",
        "Asia/Chungking",
        "Asia/Dacca",
        "Asia/Harbin",
        "Asia/Istanbul",
        "Asia/Kashgar",
        "Asia/Katmandu",
        "Asia/Macao",
        "Asia/Rangoon",
        "Asia/Saigon",
        "Asia/Tel_Aviv",
        "Asia/Thimbu",
        "Asia/Ujung_Pandang",
        "Asia/Ulan_Bator",
        "Atlantic/Faeroe",
        "Atlantic/Jan_Mayen",
        "Australia/ACT",
        "Australia/Canberra",
        "Australia/Currie",
        "Australia/LHI",
        "Australia/NSW",
        "Australia/North",
        "Australia/Queensland",
        "Australia/South",
        "Australia/Tasmania",
        "Australia/Victoria",
        "Australia/West",
        "Australia/Yancowinna",
        "Europe/Belfast",
        "Europe/Kiev",
        "Europe/Nicosia",
        "Europe/Tiraspol",
        "Europe/Uzhgorod",
        "Europe/Zaporozhye",
        "Pacific/Enderbury",
        "Pacific/Johnston",
        "Pacific/Ponape",
        "Pacific/Samoa",
        "Pacific/Truk",
        "Pacific/Yap"
    )

    /**
     * Primary/capital zone preferred when a country has multiple ICU entries that share identical
     * rules (e.g. DE has Europe/Berlin + Europe/Busingen) or a single dominant mainland zone
     * (e.g. ES mainland vs Canary Islands, PT mainland vs Azores/Madeira).
     */
    private val PREFERRED_PRIMARY_ZONES: Map<String, String> = mapOf(
        "AR" to "America/Argentina/Buenos_Aires",
        "CL" to "America/Santiago",
        "CN" to "Asia/Shanghai",
        "CY" to "Asia/Nicosia",
        "DE" to "Europe/Berlin",
        "EC" to "America/Guayaquil",
        "ES" to "Europe/Madrid",
        "FR" to "Europe/Paris",
        "GB" to "Europe/London",
        "GL" to "America/Nuuk",
        "MY" to "Asia/Kuala_Lumpur",
        "NZ" to "Pacific/Auckland",
        "PT" to "Europe/Lisbon",
        "UA" to "Europe/Kyiv",
        "UZ" to "Asia/Tashkent"
    )

    /**
     * Countries with a dominant mainland zone that should be recommended by default unless
     * [DataRadioStation.State] explicitly identifies an outlying region (e.g. Canary Islands).
     */
    private val DOMINANT_MAINLAND_COUNTRIES = setOf("CL", "CN", "EC", "ES", "NZ", "PT")

    private val US_STATE_ZONES: Map<String, String> = mapOf(
        "alabama" to "America/Chicago", "al" to "America/Chicago",
        "alaska" to "America/Anchorage", "ak" to "America/Anchorage",
        "arizona" to "America/Phoenix", "az" to "America/Phoenix",
        "arkansas" to "America/Chicago", "ar" to "America/Chicago",
        "california" to "America/Los_Angeles", "ca" to "America/Los_Angeles",
        "colorado" to "America/Denver", "co" to "America/Denver",
        "connecticut" to "America/New_York", "ct" to "America/New_York",
        "delaware" to "America/New_York", "de" to "America/New_York",
        "district of columbia" to "America/New_York", "washington, d.c." to "America/New_York",
        "washington dc" to "America/New_York", "dc" to "America/New_York",
        "florida" to "America/New_York", "fl" to "America/New_York",
        "georgia" to "America/New_York", "ga" to "America/New_York",
        "hawaii" to "Pacific/Honolulu", "hi" to "Pacific/Honolulu",
        "idaho" to "America/Boise", "id" to "America/Boise",
        "illinois" to "America/Chicago", "il" to "America/Chicago",
        "indiana" to "America/Indiana/Indianapolis", "in" to "America/Indiana/Indianapolis",
        "iowa" to "America/Chicago", "ia" to "America/Chicago",
        "kansas" to "America/Chicago", "ks" to "America/Chicago",
        "kentucky" to "America/New_York", "ky" to "America/New_York",
        "louisiana" to "America/Chicago", "la" to "America/Chicago",
        "maine" to "America/New_York", "me" to "America/New_York",
        "maryland" to "America/New_York", "md" to "America/New_York",
        "massachusetts" to "America/New_York", "ma" to "America/New_York",
        "michigan" to "America/Detroit", "mi" to "America/Detroit",
        "minnesota" to "America/Chicago", "mn" to "America/Chicago",
        "mississippi" to "America/Chicago", "ms" to "America/Chicago",
        "missouri" to "America/Chicago", "mo" to "America/Chicago",
        "montana" to "America/Denver", "mt" to "America/Denver",
        "nebraska" to "America/Chicago", "ne" to "America/Chicago",
        "nevada" to "America/Los_Angeles", "nv" to "America/Los_Angeles",
        "new hampshire" to "America/New_York", "nh" to "America/New_York",
        "new jersey" to "America/New_York", "nj" to "America/New_York",
        "new mexico" to "America/Denver", "nm" to "America/Denver",
        "new york" to "America/New_York", "ny" to "America/New_York",
        "north carolina" to "America/New_York", "nc" to "America/New_York",
        "north dakota" to "America/Chicago", "nd" to "America/Chicago",
        "ohio" to "America/New_York", "oh" to "America/New_York",
        "oklahoma" to "America/Chicago", "ok" to "America/Chicago",
        "oregon" to "America/Los_Angeles", "or" to "America/Los_Angeles",
        "pennsylvania" to "America/New_York", "pa" to "America/New_York",
        "puerto rico" to "America/Puerto_Rico", "pr" to "America/Puerto_Rico",
        "rhode island" to "America/New_York", "ri" to "America/New_York",
        "south carolina" to "America/New_York", "sc" to "America/New_York",
        "south dakota" to "America/Chicago", "sd" to "America/Chicago",
        "tennessee" to "America/Chicago", "tn" to "America/Chicago",
        "texas" to "America/Chicago", "tx" to "America/Chicago",
        "utah" to "America/Denver", "ut" to "America/Denver",
        "vermont" to "America/New_York", "vt" to "America/New_York",
        "virginia" to "America/New_York", "va" to "America/New_York",
        "washington" to "America/Los_Angeles", "wa" to "America/Los_Angeles",
        "west virginia" to "America/New_York", "wv" to "America/New_York",
        "wisconsin" to "America/Chicago", "wi" to "America/Chicago",
        "wyoming" to "America/Denver", "wy" to "America/Denver"
    )

    private val CA_PROVINCE_ZONES: Map<String, String> = mapOf(
        "alberta" to "America/Edmonton", "ab" to "America/Edmonton",
        "british columbia" to "America/Vancouver", "bc" to "America/Vancouver",
        "manitoba" to "America/Winnipeg", "mb" to "America/Winnipeg",
        "new brunswick" to "America/Halifax", "nb" to "America/Halifax",
        "newfoundland" to "America/St_Johns", "newfoundland and labrador" to "America/St_Johns", "nl" to "America/St_Johns",
        "northwest territories" to "America/Edmonton", "nt" to "America/Edmonton",
        "nova scotia" to "America/Halifax", "ns" to "America/Halifax",
        "nunavut" to "America/Toronto", "nu" to "America/Toronto",
        "ontario" to "America/Toronto", "on" to "America/Toronto",
        "prince edward island" to "America/Halifax", "pe" to "America/Halifax",
        "quebec" to "America/Toronto", "québec" to "America/Toronto", "qc" to "America/Toronto",
        "saskatchewan" to "America/Regina", "sk" to "America/Regina",
        "yukon" to "America/Whitehorse", "yt" to "America/Whitehorse"
    )

    private val AU_STATE_ZONES: Map<String, String> = mapOf(
        "australian capital territory" to "Australia/Sydney", "act" to "Australia/Sydney",
        "new south wales" to "Australia/Sydney", "nsw" to "Australia/Sydney",
        "northern territory" to "Australia/Darwin", "nt" to "Australia/Darwin",
        "queensland" to "Australia/Brisbane", "qld" to "Australia/Brisbane",
        "south australia" to "Australia/Adelaide", "sa" to "Australia/Adelaide",
        "tasmania" to "Australia/Hobart", "tas" to "Australia/Hobart",
        "victoria" to "Australia/Melbourne", "vic" to "Australia/Melbourne",
        "western australia" to "Australia/Perth", "wa" to "Australia/Perth"
    )

    private val BR_STATE_ZONES: Map<String, String> = mapOf(
        "sao paulo" to "America/Sao_Paulo", "são paulo" to "America/Sao_Paulo", "sp" to "America/Sao_Paulo",
        "rio de janeiro" to "America/Sao_Paulo", "rj" to "America/Sao_Paulo",
        "minas gerais" to "America/Sao_Paulo", "mg" to "America/Sao_Paulo",
        "parana" to "America/Sao_Paulo", "paraná" to "America/Sao_Paulo",
        "rio grande do sul" to "America/Sao_Paulo",
        "santa catarina" to "America/Sao_Paulo",
        "distrito federal" to "America/Sao_Paulo", "brasilia" to "America/Sao_Paulo",
        "bahia" to "America/Bahia",
        "pernambuco" to "America/Recife",
        "ceara" to "America/Fortaleza", "ceará" to "America/Fortaleza",
        "amazonas" to "America/Manaus", "manaus" to "America/Manaus",
        "mato grosso" to "America/Cuiaba",
        "acre" to "America/Rio_Branco"
    )

    private val MX_STATE_ZONES: Map<String, String> = mapOf(
        "ciudad de mexico" to "America/Mexico_City", "ciudad de méxico" to "America/Mexico_City",
        "mexico city" to "America/Mexico_City", "cdmx" to "America/Mexico_City",
        "jalisco" to "America/Mexico_City",
        "nuevo leon" to "America/Monterrey", "nuevo león" to "America/Monterrey",
        "baja california" to "America/Tijuana",
        "baja california sur" to "America/Mazatlan",
        "sonora" to "America/Hermosillo",
        "quintana roo" to "America/Cancun",
        "chihuahua" to "America/Chihuahua"
    )

    private val RU_REGION_ZONES: Map<String, String> = mapOf(
        "moscow" to "Europe/Moscow", "moskva" to "Europe/Moscow",
        "saint petersburg" to "Europe/Moscow", "st. petersburg" to "Europe/Moscow",
        "kaliningrad" to "Europe/Kaliningrad",
        "samara" to "Europe/Samara",
        "yekaterinburg" to "Asia/Yekaterinburg", "sverdlovsk" to "Asia/Yekaterinburg",
        "novosibirsk" to "Asia/Novosibirsk",
        "omsk" to "Asia/Omsk",
        "krasnoyarsk" to "Asia/Krasnoyarsk",
        "irkutsk" to "Asia/Irkutsk",
        "vladivostok" to "Asia/Vladivostok", "primorsky" to "Asia/Vladivostok",
        "kamchatka" to "Asia/Kamchatka"
    )

    private val FALLBACK_COUNTRY_ZONES: Map<String, List<String>> = mapOf(
        "AR" to listOf("America/Argentina/Buenos_Aires"),
        "AT" to listOf("Europe/Vienna"),
        "AU" to listOf(
            "Australia/Perth",
            "Australia/Darwin",
            "Australia/Adelaide",
            "Australia/Brisbane",
            "Australia/Sydney",
            "Australia/Melbourne",
            "Australia/Hobart"
        ),
        "BE" to listOf("Europe/Brussels"),
        "BR" to listOf("America/Rio_Branco", "America/Manaus", "America/Cuiaba", "America/Sao_Paulo", "America/Recife"),
        "CA" to listOf(
            "America/Vancouver",
            "America/Edmonton",
            "America/Regina",
            "America/Winnipeg",
            "America/Toronto",
            "America/Halifax",
            "America/St_Johns"
        ),
        "CH" to listOf("Europe/Zurich"),
        "CL" to listOf("America/Santiago", "Pacific/Easter"),
        "CN" to listOf("Asia/Shanghai"),
        "CZ" to listOf("Europe/Prague"),
        "DE" to listOf("Europe/Berlin"),
        "DK" to listOf("Europe/Copenhagen"),
        "EG" to listOf("Africa/Cairo"),
        "ES" to listOf("Europe/Madrid", "Atlantic/Canary"),
        "FI" to listOf("Europe/Helsinki"),
        "FR" to listOf("Europe/Paris"),
        "GB" to listOf("Europe/London"),
        "GR" to listOf("Europe/Athens"),
        "HK" to listOf("Asia/Hong_Kong"),
        "HU" to listOf("Europe/Budapest"),
        "ID" to listOf("Asia/Jakarta", "Asia/Makassar", "Asia/Jayapura"),
        "IE" to listOf("Europe/Dublin"),
        "IL" to listOf("Asia/Jerusalem"),
        "IN" to listOf("Asia/Kolkata"),
        "IT" to listOf("Europe/Rome"),
        "JP" to listOf("Asia/Tokyo"),
        "KR" to listOf("Asia/Seoul"),
        "MX" to listOf("America/Tijuana", "America/Hermosillo", "America/Mazatlan", "America/Mexico_City", "America/Cancun"),
        "NL" to listOf("Europe/Amsterdam"),
        "NO" to listOf("Europe/Oslo"),
        "NZ" to listOf("Pacific/Auckland", "Pacific/Chatham"),
        "PL" to listOf("Europe/Warsaw"),
        "PT" to listOf("Europe/Lisbon", "Atlantic/Madeira", "Atlantic/Azores"),
        "RO" to listOf("Europe/Bucharest"),
        "RU" to listOf(
            "Europe/Kaliningrad",
            "Europe/Moscow",
            "Europe/Samara",
            "Asia/Yekaterinburg",
            "Asia/Omsk",
            "Asia/Novosibirsk",
            "Asia/Krasnoyarsk",
            "Asia/Irkutsk",
            "Asia/Vladivostok",
            "Asia/Kamchatka"
        ),
        "SE" to listOf("Europe/Stockholm"),
        "SG" to listOf("Asia/Singapore"),
        "TH" to listOf("Asia/Bangkok"),
        "TR" to listOf("Europe/Istanbul"),
        "TW" to listOf("Asia/Taipei"),
        "UA" to listOf("Europe/Kyiv"),
        "US" to listOf(
            "Pacific/Honolulu",
            "America/Anchorage",
            "America/Los_Angeles",
            "America/Phoenix",
            "America/Denver",
            "America/Chicago",
            "America/New_York"
        ),
        "ZA" to listOf("Africa/Johannesburg")
    )

    /**
     * Validates and canonicalizes an IANA time zone ID. Returns `null` if blank or unrecognized.
     */
    fun normalizeTimeZoneId(timeZoneId: String?): String? {
        val trimmed = timeZoneId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val validated = try {
            ZoneId.of(trimmed).id
        } catch (_: Throwable) {
            return null
        }
        val canonical = try {
            android.icu.util.TimeZone.getCanonicalID(validated)
        } catch (_: Throwable) {
            null
        }
        if (!canonical.isNullOrBlank()) {
            try {
                return ZoneId.of(canonical).id
            } catch (_: Throwable) {
                // Fall back to JVM-validated ID below
            }
        }
        return validated
    }

    fun resolveTimeZone(
        timeZoneId: String?,
        defaultTimeZone: TimeZone = TimeZone.getDefault()
    ): TimeZone {
        val normalized = normalizeTimeZoneId(timeZoneId) ?: return defaultTimeZone
        return try {
            TimeZone.getTimeZone(ZoneId.of(normalized))
        } catch (_: Throwable) {
            defaultTimeZone
        }
    }

    fun canonicalId(timeZone: TimeZone): String {
        return normalizeTimeZoneId(timeZone.id) ?: timeZone.id
    }

    fun isSameTimeZone(
        timeZoneId: String?,
        deviceTimeZone: TimeZone = TimeZone.getDefault()
    ): Boolean {
        val normalized = normalizeTimeZoneId(timeZoneId) ?: return true
        return normalized == canonicalId(deviceTimeZone)
    }

    fun hasDifferentOffset(
        timeZoneId: String?,
        atMillis: Long = System.currentTimeMillis(),
        deviceTimeZone: TimeZone = TimeZone.getDefault()
    ): Boolean {
        val resolved = resolveTimeZone(timeZoneId, deviceTimeZone)
        return resolved.getOffset(atMillis) != deviceTimeZone.getOffset(atMillis)
    }

    fun formatUtcOffset(offsetMs: Int): String {
        val totalMinutes = offsetMs / 60_000
        if (totalMinutes == 0) return "UTC+0"
        val sign = if (totalMinutes >= 0) "+" else "-"
        val absMinutes = abs(totalMinutes)
        val hours = absMinutes / 60
        val minutes = absMinutes % 60
        return if (minutes == 0) {
            "UTC$sign$hours"
        } else {
            String.format(Locale.US, "UTC%s%d:%02d", sign, hours, minutes)
        }
    }

    fun cityNameOf(timeZoneId: String): String {
        val raw = timeZoneId.substringAfterLast('/')
        return raw.replace('_', ' ').trim().ifBlank { timeZoneId }
    }

    fun displayNameOf(
        timeZone: TimeZone,
        atMillis: Long = System.currentTimeMillis(),
        locale: Locale = Locale.getDefault()
    ): String {
        return try {
            val inDst = timeZone.inDaylightTime(Date(atMillis))
            timeZone.getDisplayName(inDst, TimeZone.LONG, locale)
        } catch (_: Throwable) {
            cityNameOf(timeZone.id)
        }
    }

    fun formatShortLabel(
        timeZoneId: String?,
        atMillis: Long = System.currentTimeMillis(),
        deviceTimeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val tz = resolveTimeZone(timeZoneId, deviceTimeZone)
        val city = cityNameOf(tz.id)
        val offset = formatUtcOffset(tz.getOffset(atMillis))
        return if (city.equals("UTC", ignoreCase = true) || city.equals("GMT", ignoreCase = true)) {
            offset
        } else {
            "$city ($offset)"
        }
    }

    /**
     * Produces a clear, screen-reader-friendly description (e.g. "New York, Eastern Standard Time, UTC-5")
     * without raw slashes or underscores.
     */
    fun formatAccessibleLabel(
        timeZoneId: String?,
        atMillis: Long = System.currentTimeMillis(),
        locale: Locale = Locale.getDefault(),
        deviceTimeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val tz = resolveTimeZone(timeZoneId, deviceTimeZone)
        val city = cityNameOf(tz.id)
        val longName = displayNameOf(tz, atMillis, locale)
        val offset = formatUtcOffset(tz.getOffset(atMillis))
        val isGenericGmtName = longName.startsWith("GMT", ignoreCase = true) ||
            longName.startsWith("UTC", ignoreCase = true)
        return when {
            city.equals("UTC", ignoreCase = true) || city.equals("GMT", ignoreCase = true) -> offset
            isGenericGmtName || longName.equals(city, ignoreCase = true) -> "$city, $offset"
            else -> "$city, $longName, $offset"
        }
    }

    fun buildTimeZoneOption(
        timeZoneId: String,
        atMillis: Long = System.currentTimeMillis(),
        locale: Locale = Locale.getDefault()
    ): TimeZoneOption? {
        val normalized = normalizeTimeZoneId(timeZoneId) ?: return null
        val tz = resolveTimeZone(normalized)
        val offsetMs = tz.getOffset(atMillis)
        val offsetLabel = formatUtcOffset(offsetMs)
        val city = cityNameOf(normalized)
        val displayName = displayNameOf(tz, atMillis, locale)
        val idSpaced = normalized.replace('_', ' ').replace('/', ' ')
        val searchable = "$city $normalized $idSpaced $displayName $offsetLabel".lowercase(locale)
        return TimeZoneOption(
            id = normalized,
            city = city,
            displayName = displayName,
            utcOffsetLabel = offsetLabel,
            offsetMs = offsetMs,
            searchableText = searchable
        )
    }

    fun allSelectableTimeZones(
        atMillis: Long = System.currentTimeMillis(),
        locale: Locale = Locale.getDefault()
    ): List<TimeZoneOption> {
        val canonicalSeen = LinkedHashSet<String>()
        val rawIds = try {
            ZoneId.getAvailableZoneIds()
        } catch (_: Throwable) {
            TimeZone.getAvailableIDs().toSet()
        }

        val options = ArrayList<TimeZoneOption>()
        for (rawId in rawIds) {
            if (rawId in EXCLUDED_LEGACY_IDS) continue
            val isAllowed = rawId == "UTC" || ALLOWED_REGION_PREFIXES.any { rawId.startsWith(it) }
            if (!isAllowed) continue
            val normalized = normalizeTimeZoneId(rawId) ?: continue
            if (normalized in EXCLUDED_LEGACY_IDS) continue
            val isNormalizedAllowed = normalized == "UTC" ||
                ALLOWED_REGION_PREFIXES.any { normalized.startsWith(it) }
            if (!isNormalizedAllowed) continue
            if (!canonicalSeen.add(normalized)) continue
            buildTimeZoneOption(normalized, atMillis, locale)?.let { options.add(it) }
        }
        options.sortWith(compareBy<TimeZoneOption>({ it.offsetMs }, { it.city.lowercase(locale) }, { it.id }))
        return options
    }

    fun matchesQuery(option: TimeZoneOption, query: String, locale: Locale = Locale.getDefault()): Boolean {
        val trimmed = query.trim().lowercase(locale)
        if (trimmed.isEmpty()) return true
        return option.searchableText.contains(trimmed)
    }

    fun countryTimeZoneIds(countryCode: String): List<String> {
        val cc = countryCode.trim().uppercase(Locale.US)
        if (cc.length != 2) return emptyList()
        val icuIds = try {
            android.icu.util.TimeZone.getAvailableIDs(cc)?.toList().orEmpty()
        } catch (_: Throwable) {
            emptyList()
        }
        val sourceIds = if (icuIds.isNotEmpty()) icuIds else FALLBACK_COUNTRY_ZONES[cc].orEmpty()
        val seen = LinkedHashSet<String>()
        val result = ArrayList<String>()
        for (rawId in sourceIds) {
            if (rawId in EXCLUDED_LEGACY_IDS) continue
            val normalized = normalizeTimeZoneId(rawId) ?: continue
            if (normalized in EXCLUDED_LEGACY_IDS) continue
            if (ALLOWED_REGION_PREFIXES.none { normalized.startsWith(it) }) continue
            if (seen.add(normalized)) {
                result.add(normalized)
            }
        }
        return result
    }

    fun suggestStationTimeZones(
        station: DataRadioStation?,
        atMillis: Long = System.currentTimeMillis(),
        countryZoneProvider: (String) -> List<String> = ::countryTimeZoneIds
    ): StationTimeZoneSuggestion {
        val cc = station?.CountryCode?.trim()?.uppercase(Locale.US).orEmpty()
        if (cc.length != 2) {
            return StationTimeZoneSuggestion(countryCode = "", candidateZoneIds = emptyList(), recommendedZoneId = null)
        }

        val rawCandidates = countryZoneProvider(cc)
            .mapNotNull { normalizeTimeZoneId(it) }
            .distinct()

        if (rawCandidates.isEmpty()) {
            return StationTimeZoneSuggestion(countryCode = cc, candidateZoneIds = emptyList(), recommendedZoneId = null)
        }

        val stateMatchedZone = matchStateToZoneId(cc, station?.State.orEmpty())
            ?.let { normalizeTimeZoneId(it) }

        val preferredPrimary = PREFERRED_PRIMARY_ZONES[cc]?.let { normalizeTimeZoneId(it) }

        // Deduplicate sub-zones that have identical rawOffset, current offset, and DST behavior
        // (e.g. DE's Europe/Busingen alongside Europe/Berlin, or dozens of identical US/Indiana & AR subzones),
        // always keeping stateMatchedZone and preferredPrimary if present.
        val dedupedCandidates = deduplicateEquivalentCountryZones(
            candidates = rawCandidates,
            preferredIds = listOfNotNull(stateMatchedZone, preferredPrimary),
            atMillis = atMillis
        )

        val recommendedZoneId: String? = when {
            stateMatchedZone != null -> stateMatchedZone
            dedupedCandidates.size == 1 -> dedupedCandidates.first()
            cc in DOMINANT_MAINLAND_COUNTRIES && preferredPrimary != null && preferredPrimary in dedupedCandidates ->
                preferredPrimary
            else -> null
        }

        val orderedCandidates = dedupedCandidates.sortedWith(
            compareBy<String>(
                { if (it == recommendedZoneId) 0 else 1 },
                { resolveTimeZone(it).getOffset(atMillis) },
                { cityNameOf(it) }
            )
        )

        return StationTimeZoneSuggestion(
            countryCode = cc,
            candidateZoneIds = orderedCandidates,
            recommendedZoneId = recommendedZoneId
        )
    }

    private fun deduplicateEquivalentCountryZones(
        candidates: List<String>,
        preferredIds: List<String>,
        atMillis: Long
    ): List<String> {
        if (candidates.size <= 1) return candidates
        val prioritized = (preferredIds.filter { it in candidates } + candidates).distinct()
        val seenSignatures = HashSet<String>()
        val result = ArrayList<String>()
        for (id in prioritized) {
            val tz = resolveTimeZone(id)
            val sig = "${tz.rawOffset}:${tz.getOffset(atMillis)}:${tz.useDaylightTime()}:${tz.dstSavings}"
            if (seenSignatures.add(sig)) {
                result.add(id)
            }
        }
        return result
    }

    private fun matchStateToZoneId(countryCode: String, rawState: String): String? {
        val state = rawState.trim().lowercase(Locale.US)
        if (state.isEmpty()) return null
        return when (countryCode) {
            "US" -> US_STATE_ZONES[state] ?: US_STATE_ZONES.entries.firstOrNull { (k, _) ->
                k.length > 2 && state.contains(k)
            }?.value
            "CA" -> CA_PROVINCE_ZONES[state] ?: CA_PROVINCE_ZONES.entries.firstOrNull { (k, _) ->
                k.length > 2 && state.contains(k)
            }?.value
            "AU" -> AU_STATE_ZONES[state] ?: AU_STATE_ZONES.entries.firstOrNull { (k, _) ->
                k.length > 2 && state.contains(k)
            }?.value
            "BR" -> BR_STATE_ZONES[state] ?: BR_STATE_ZONES.entries.firstOrNull { (k, _) ->
                k.length > 2 && state.contains(k)
            }?.value
            "MX" -> MX_STATE_ZONES[state] ?: MX_STATE_ZONES.entries.firstOrNull { (k, _) ->
                k.length > 2 && state.contains(k)
            }?.value
            "RU" -> RU_REGION_ZONES[state] ?: RU_REGION_ZONES.entries.firstOrNull { (k, _) ->
                k.length > 2 && state.contains(k)
            }?.value
            "ES" -> when {
                state.contains("canar") || state.contains("tenerife") || state.contains("las palmas") -> "Atlantic/Canary"
                else -> "Europe/Madrid"
            }
            "PT" -> when {
                state.contains("azore") || state.contains("açore") -> "Atlantic/Azores"
                state.contains("madeira") -> "Atlantic/Madeira"
                else -> "Europe/Lisbon"
            }
            "NZ" -> when {
                state.contains("chatham") -> "Pacific/Chatham"
                else -> "Pacific/Auckland"
            }
            "CL" -> when {
                state.contains("easter") || state.contains("pascua") -> "Pacific/Easter"
                else -> "America/Santiago"
            }
            "EC" -> when {
                state.contains("galapag") || state.contains("galápag") -> "Pacific/Galapagos"
                else -> "America/Guayaquil"
            }
            "ID" -> when {
                state.contains("bali") || state.contains("makassar") || state.contains("sulawesi") ||
                    state.contains("kalimantan") -> "Asia/Makassar"
                state.contains("papua") || state.contains("maluku") -> "Asia/Jayapura"
                else -> "Asia/Jakarta"
            }
            else -> null
        }
    }

    /**
     * Formats the device-local equivalent of a recording window scheduled in [scheduleTimeZone].
     * Returns `null` if [scheduleTimeZone] has the same UTC offset as [deviceTimeZone] at
     * [startTimeMs] (and [endTimeMs]).
     */
    fun formatDeviceLocalWindow(
        startTimeMs: Long,
        endTimeMs: Long,
        isRepeating: Boolean,
        scheduleTimeZone: TimeZone,
        is24Hour: Boolean,
        locale: Locale = Locale.getDefault(),
        repeatDays: Set<Int> = emptySet(),
        weekdayShortLabels: List<String> = emptyList(),
        weekdayFullNames: Array<String> = emptyArray(),
        deviceTimeZone: TimeZone = TimeZone.getDefault()
    ): LocalTimeConversionPreview? {
        val startOffsetDiffers = scheduleTimeZone.getOffset(startTimeMs) != deviceTimeZone.getOffset(startTimeMs)
        val endOffsetDiffers = scheduleTimeZone.getOffset(endTimeMs) != deviceTimeZone.getOffset(endTimeMs)
        if (!startOffsetDiffers && !endOffsetDiffers) return null

        val (localStartH, localStartM) = RecordingScheduleTimeCalculator.extractLocalHourMinute(startTimeMs, deviceTimeZone)
        val (localEndH, localEndM) = RecordingScheduleTimeCalculator.extractLocalHourMinute(endTimeMs, deviceTimeZone)
        val startClock = RecordingScheduleTimeCalculator.formatClockTime(localStartH, localStartM, is24Hour, locale)
        val endClock = RecordingScheduleTimeCalculator.formatClockTime(localEndH, localEndM, is24Hour, locale)

        val scheduleStartDay = RecordingScheduleTimeCalculator.localDayKey(startTimeMs, scheduleTimeZone)
        val deviceStartDay = RecordingScheduleTimeCalculator.localDayKey(startTimeMs, deviceTimeZone)
        val deviceEndDay = RecordingScheduleTimeCalculator.localDayKey(endTimeMs, deviceTimeZone)
        val startDayShifted = scheduleStartDay != deviceStartDay
        val crossesLocalMidnight = deviceStartDay != deviceEndDay

        if (isRepeating) {
            if (!startDayShifted) {
                val range = "$startClock – $endClock"
                return LocalTimeConversionPreview(visualText = range, accessibleText = range)
            }
            val scheduleCal = Calendar.getInstance(scheduleTimeZone).apply { timeInMillis = startTimeMs }
            val deviceCal = Calendar.getInstance(deviceTimeZone).apply { timeInMillis = startTimeMs }
            val dayDelta = ((deviceCal.get(Calendar.DAY_OF_WEEK) - scheduleCal.get(Calendar.DAY_OF_WEEK) + 7) % 7).let {
                if (it > 3) it - 7 else it
            }
            val shiftedDays = if (repeatDays.isNotEmpty()) {
                repeatDays.map { d -> ((d - 1 + dayDelta + 7) % 7) + 1 }.toSet()
            } else {
                setOf(deviceCal.get(Calendar.DAY_OF_WEEK))
            }
            val firstDay = Calendar.getInstance(locale).firstDayOfWeek
            val orderedShifted = RecordingScheduleTimeCalculator.orderedWeekdays(firstDay).filter { it in shiftedDays }
            val shortDays = orderedShifted.mapNotNull { weekdayShortLabels.getOrNull(it - 1)?.takeIf { s -> s.isNotBlank() } }
                .joinToString(", ")
            val fullDays = orderedShifted.mapNotNull {
                weekdayFullNames.getOrNull(it)?.takeIf { s -> s.isNotBlank() }
                    ?: weekdayShortLabels.getOrNull(it - 1)?.takeIf { s -> s.isNotBlank() }
            }.joinToString(", ")
            val visual = if (shortDays.isNotBlank()) "$shortDays, $startClock – $endClock" else "$startClock – $endClock"
            val accessible = if (fullDays.isNotBlank()) "$fullDays, $startClock – $endClock" else "$startClock – $endClock"
            return LocalTimeConversionPreview(visualText = visual, accessibleText = accessible)
        }

        val localStartDate = RecordingScheduleTimeCalculator.formatLocalDate(startTimeMs, locale, deviceTimeZone)
        val localEndDate = RecordingScheduleTimeCalculator.formatLocalDate(endTimeMs, locale, deviceTimeZone)
        val accessibleStartDate = RecordingScheduleTimeCalculator.formatAccessibleLocalDate(startTimeMs, locale, deviceTimeZone)
        val accessibleEndDate = RecordingScheduleTimeCalculator.formatAccessibleLocalDate(endTimeMs, locale, deviceTimeZone)

        val visual = when {
            crossesLocalMidnight -> "$localStartDate $startClock – $localEndDate $endClock"
            startDayShifted -> "$localStartDate, $startClock – $endClock"
            else -> "$startClock – $endClock"
        }
        val accessible = when {
            crossesLocalMidnight -> "$accessibleStartDate, $startClock – $accessibleEndDate, $endClock"
            startDayShifted -> "$accessibleStartDate, $startClock – $endClock"
            else -> "$startClock – $endClock"
        }
        return LocalTimeConversionPreview(visualText = visual, accessibleText = accessible)
    }
}
