package com.ounben.amaradio.playlist

import android.util.Log
import java.net.URL
import java.util.Locale

object PlaylistParser {
    private const val TAG = "PlaylistParser"
    private val PLS_FILE_LINE_REGEX = Regex("^File\\d+\\s*=\\s*(.+)$", RegexOption.IGNORE_CASE)

    fun isPlaylist(url: String): Boolean {
        return try {
            val lower = url.trim()
                .lowercase(Locale.ROOT)
                .substringBefore('?')
                .substringBefore('#')
            lower.endsWith(".m3u") || lower.endsWith(".pls")
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to check playlist URL: $url", t)
            false
        }
    }

    /**
     * Detects whether a downloaded playlist body (even from a `.pls` or `.m3u` URL, such as
     * `https://ljud1-cdn.sr.se/lc/p2/p2_128.pls`) is actually an HLS playlist rather than a
     * simple SHOUTcast/Icecast redirect playlist.
     *
     * Classic `.m3u` playlists often start with `#EXTM3U` and `#EXTINF:-1,...` and may be served
     * with `audio/x-mpegurl`, so we only match HLS-specific `#EXT-X-` directives or Apple's
     * explicit `vnd.apple.mpegurl` MIME type paired with `#EXTM3U`.
     */
    fun isHlsContent(contentType: String?, content: String): Boolean {
        val trimmed = content.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        if (trimmed.isEmpty()) return false
        if (trimmed.contains("#EXT-X-", ignoreCase = true)) return true
        val lowerCt = contentType?.lowercase(Locale.ROOT) ?: ""
        return lowerCt.contains("vnd.apple.mpegurl") && trimmed.startsWith("#EXTM3U", ignoreCase = true)
    }

    fun parse(url: String, content: String): String? {
        return try {
            val lower = url.trim()
                .lowercase(Locale.ROOT)
                .substringBefore('?')
                .substringBefore('#')
            val isM3u = lower.endsWith(".m3u")
            val isPls = lower.endsWith(".pls")
            if (!isM3u && !isPls) return url

            val trimmedContent = content.trim()
            if (trimmedContent.isEmpty()) {
                Log.w(TAG, "Playlist content is empty for $url")
                return null
            }
            if (trimmedContent.startsWith("<html", ignoreCase = true) ||
                trimmedContent.startsWith("<!DOCTYPE", ignoreCase = true)
            ) {
                Log.w(TAG, "Received HTML instead of playlist content for $url")
                return null
            }
            if (isHlsContent(null, trimmedContent)) {
                return null
            }

            if (isM3u) {
                val playlist = PlaylistM3U(URL(url), trimmedContent)
                playlist.getEntries()
                    .firstOrNull { entry ->
                        val c = entry.content
                        c != null && (c.startsWith("http://", ignoreCase = true) || c.startsWith("https://", ignoreCase = true))
                    }
                    ?.content
            } else {
                parsePls(trimmedContent)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to parse playlist from $url", t)
            null
        }
    }

    private fun parsePls(content: String): String? {
        return try {
            var fallback: String? = null
            for (rawLine in content.lineSequence()) {
                val line = rawLine.trim().removePrefix("\uFEFF")
                if (line.isEmpty()) continue
                val match = PLS_FILE_LINE_REGEX.matchEntire(line) ?: continue
                val value = match.groupValues.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                if (value.startsWith("http://", ignoreCase = true) || value.startsWith("https://", ignoreCase = true)) {
                    return value
                }
                if (fallback == null) {
                    fallback = value
                }
            }
            fallback
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to parse PLS playlist content", t)
            null
        }
    }
}
