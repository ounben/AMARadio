package com.ounben.amaradio.favorites

import com.ounben.amaradio.station.DataRadioStation
import java.io.BufferedReader
import java.io.Reader
import java.io.Writer

/**
 * Extended M3U playlist serializer/parser compatible with AMARadio, RadioDroid, and VLC.
 *
 * Format:
 * ```
 * #EXTM3U
 * #PLAYLIST:<name>
 * #AMARADIO-PLAYLIST-ID:<uuid>
 * #AMARADIO-PLAYLIST-NAME:<name>
 * #RADIOBROWSERUUID:<station-uuid>
 * #EXTINF:-1,<station-name>
 * <stream-url>
 * ```
 */
object FavoritePlaylistM3U {
    const val HEADER_EXTM3U = "#EXTM3U"
    const val TAG_PLAYLIST = "#PLAYLIST:"
    const val TAG_AMARADIO_PLAYLIST_ID = "#AMARADIO-PLAYLIST-ID:"
    const val TAG_AMARADIO_PLAYLIST_NAME = "#AMARADIO-PLAYLIST-NAME:"
    const val TAG_RADIOBROWSER_UUID = "#RADIOBROWSERUUID:"
    const val TAG_EXTINF = "#EXTINF:"

    const val MAX_M3U_LINES = 50_000
    const val MAX_M3U_CHARS = 10_000_000L
    private const val MAX_PLAYLIST_ID_LENGTH = 128
    private const val MAX_PLAYLIST_NAME_LENGTH = 120

    data class RawEntry(
        val uuid: String?,
        val title: String?,
        val streamUrl: String
    )

    data class ParsedM3U(
        val amaradioPlaylistId: String?,
        val playlistName: String?,
        val entries: List<RawEntry>
    )

    fun writeM3U(
        writer: Writer,
        stations: List<DataRadioStation>,
        playlistId: String? = null,
        playlistName: String? = null
    ) {
        writer.write("$HEADER_EXTM3U\n")
        val cleanName = sanitizeSingleLine(playlistName, MAX_PLAYLIST_NAME_LENGTH)
        val cleanId = sanitizePlaylistId(playlistId)
        if (cleanName != null) {
            writer.write("$TAG_PLAYLIST$cleanName\n")
        }
        if (cleanId != null) {
            writer.write("$TAG_AMARADIO_PLAYLIST_ID$cleanId\n")
        }
        if (cleanName != null) {
            writer.write("$TAG_AMARADIO_PLAYLIST_NAME$cleanName\n")
        }
        stations.forEach { station ->
            val uuid = sanitizeSingleLine(station.StationUuid, MAX_PLAYLIST_ID_LENGTH)
            if (uuid != null) {
                writer.write("$TAG_RADIOBROWSER_UUID$uuid\n")
            }
            val stationName = sanitizeSingleLine(station.Name, 500) ?: ""
            writer.write("$TAG_EXTINF-1,$stationName\n")
            val streamUrl = sanitizeSingleLine(station.StreamUrl, 4096) ?: ""
            writer.write("$streamUrl\n\n")
        }
        writer.flush()
    }

    fun parseM3U(reader: Reader): ParsedM3U {
        val entries = mutableListOf<RawEntry>()
        var amaradioPlaylistId: String? = null
        var amaradioPlaylistName: String? = null
        var standardPlaylistName: String? = null

        var currentUuid: String? = null
        var currentTitle: String? = null
        var lineCount = 0
        var totalChars = 0L

        val buffered = if (reader is BufferedReader) reader else BufferedReader(reader)
        while (true) {
            val rawLine = buffered.readLine() ?: break
            lineCount++
            totalChars += rawLine.length
            if (lineCount > MAX_M3U_LINES || totalChars > MAX_M3U_CHARS) {
                break
            }

            val stripped = if (lineCount == 1) rawLine.removePrefix("\uFEFF") else rawLine
            val line = stripped.trim()
            if (line.isEmpty()) continue

            when {
                line.startsWith(TAG_AMARADIO_PLAYLIST_ID, ignoreCase = true) -> {
                    val value = sanitizePlaylistId(line.substring(TAG_AMARADIO_PLAYLIST_ID.length))
                    if (value != null && amaradioPlaylistId == null) {
                        amaradioPlaylistId = value
                    }
                }
                line.startsWith(TAG_AMARADIO_PLAYLIST_NAME, ignoreCase = true) -> {
                    val value = sanitizeSingleLine(line.substring(TAG_AMARADIO_PLAYLIST_NAME.length), MAX_PLAYLIST_NAME_LENGTH)
                    if (value != null && amaradioPlaylistName == null) {
                        amaradioPlaylistName = value
                    }
                }
                line.startsWith(TAG_PLAYLIST, ignoreCase = true) -> {
                    val value = sanitizeSingleLine(line.substring(TAG_PLAYLIST.length), MAX_PLAYLIST_NAME_LENGTH)
                    if (value != null && standardPlaylistName == null) {
                        standardPlaylistName = value
                    }
                }
                line.startsWith(TAG_RADIOBROWSER_UUID, ignoreCase = true) -> {
                    val uuid = sanitizeSingleLine(line.substring(TAG_RADIOBROWSER_UUID.length), MAX_PLAYLIST_ID_LENGTH)
                    if (uuid != null) {
                        currentUuid = uuid
                    }
                }
                line.startsWith(TAG_EXTINF, ignoreCase = true) -> {
                    val commaIndex = line.indexOf(",")
                    if (commaIndex != -1) {
                        currentTitle = line.substring(commaIndex + 1).trim().ifEmpty { null }
                    }
                }
                !line.startsWith("#") -> {
                    entries.add(
                        RawEntry(
                            uuid = currentUuid,
                            title = currentTitle,
                            streamUrl = line
                        )
                    )
                    currentUuid = null
                    currentTitle = null
                }
            }
        }

        return ParsedM3U(
            amaradioPlaylistId = amaradioPlaylistId,
            playlistName = amaradioPlaylistName ?: standardPlaylistName,
            entries = entries
        )
    }

    /**
     * Parses either an extended M3U/M3U8 playlist or a Shoutcast/Icecast PLS playlist (`[playlist]`).
     */
    fun parseM3UOrPLS(reader: Reader): ParsedM3U {
        val buffered = if (reader is BufferedReader) reader else BufferedReader(reader)
        val lines = mutableListOf<String>()
        var lineCount = 0
        var totalChars = 0L
        while (true) {
            val rawLine = buffered.readLine() ?: break
            lineCount++
            totalChars += rawLine.length
            if (lineCount > MAX_M3U_LINES || totalChars > MAX_M3U_CHARS) break
            val cleaned = if (lineCount == 1) rawLine.removePrefix("\uFEFF") else rawLine
            lines.add(cleaned)
        }

        val firstNonEmpty = lines.firstOrNull { it.trim().isNotEmpty() }?.trim().orEmpty()
        val looksLikePls = firstNonEmpty.equals("[playlist]", ignoreCase = true) ||
            lines.any { line ->
                val t = line.trim()
                t.matches(Regex("""^File\d+\s*=\s*https?://.*""", RegexOption.IGNORE_CASE))
            }

        return if (looksLikePls) {
            parsePlsLines(lines)
        } else {
            parseM3U(lines.joinToString("\n").reader())
        }
    }

    private fun parsePlsLines(lines: List<String>): ParsedM3U {
        val fileRegex = Regex("""^File(\d+)\s*=\s*(.+)$""", RegexOption.IGNORE_CASE)
        val titleRegex = Regex("""^Title(\d+)\s*=\s*(.+)$""", RegexOption.IGNORE_CASE)
        val filesByIndex = linkedMapOf<Int, String>()
        val titlesByIndex = hashMapOf<Int, String>()

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) continue
            val fileMatch = fileRegex.matchEntire(line)
            if (fileMatch != null) {
                val index = fileMatch.groupValues[1].toIntOrNull() ?: continue
                val url = fileMatch.groupValues[2].trim()
                if (url.isNotEmpty()) {
                    filesByIndex[index] = url
                }
                continue
            }
            val titleMatch = titleRegex.matchEntire(line)
            if (titleMatch != null) {
                val index = titleMatch.groupValues[1].toIntOrNull() ?: continue
                val title = sanitizeSingleLine(titleMatch.groupValues[2], 500)
                if (title != null) {
                    titlesByIndex[index] = title
                }
            }
        }

        val entries = filesByIndex.entries
            .sortedBy { it.key }
            .map { (idx, url) ->
                RawEntry(
                    uuid = null,
                    title = titlesByIndex[idx],
                    streamUrl = url
                )
            }

        return ParsedM3U(
            amaradioPlaylistId = null,
            playlistName = null,
            entries = entries
        )
    }

    fun suggestExportFilename(playlistName: String): String {
        val cleaned = playlistName
            .replace(Regex("""[\\/:*?"<>|\r\n]+"""), "_")
            .trim()
            .trim('.')
            .take(80)
            .ifEmpty { "playlist" }
        return "$cleaned.m3u"
    }

    fun extractPlaylistNameFromFilename(displayName: String?): String? {
        if (displayName.isNullOrBlank()) return null
        val base = displayName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .substringAfterLast(':')
            .replace(Regex("""\.(m3u8?|pls)$""", RegexOption.IGNORE_CASE), "")
            .trim()
        return sanitizeSingleLine(base, MAX_PLAYLIST_NAME_LENGTH)
    }

    private fun sanitizeSingleLine(raw: String?, maxLength: Int): String? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.replace(Regex("""[\r\n]+"""), " ").trim().take(maxLength).trim()
        return cleaned.ifEmpty { null }
    }

    private fun sanitizePlaylistId(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        if (trimmed.length > MAX_PLAYLIST_ID_LENGTH) return null
        if (trimmed.any { it.isISOControl() || it.isWhitespace() }) return null
        return trimmed
    }
}
