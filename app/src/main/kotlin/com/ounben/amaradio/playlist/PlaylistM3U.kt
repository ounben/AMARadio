package com.ounben.amaradio.playlist

import android.util.Log
import java.io.BufferedReader
import java.io.StringReader
import java.net.MalformedURLException
import java.net.URL
import java.util.Locale

class PlaylistM3U(private val path: URL, private val fullText: String) {
    var extended = false
    private val entries = ArrayList<PlaylistM3UEntry>()
    private var header: String? = null

    init {
        decode()
    }

    private fun decode() {
        val lines = getLines()
        for (line in lines) {
            try {
                decodeLine(line)
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to decode M3U line", t)
            }
        }
    }

    @Throws(MalformedURLException::class)
    private fun resolveToBase(file: String): URL {
        return URL(path, file)
    }

    @Throws(MalformedURLException::class)
    private fun decodeLine(line: String) {
        val trimmed = line.trim().removePrefix("\uFEFF")
        if (trimmed.isEmpty()) return

        if (trimmed.startsWith(EXTENDED)) {
            extended = true
        } else if (trimmed.startsWith(COMMENTMARKER)) {
            if (extended) {
                header = trimmed
            }
        } else {
            val lineLower = trimmed.lowercase(Locale.ROOT)
            if (lineLower.startsWith("http://") || lineLower.startsWith("https://")) {
                entries.add(PlaylistM3UEntry(header, trimmed))
            } else {
                entries.add(PlaylistM3UEntry(header, resolveToBase(trimmed).toString()))
            }
            header = null
        }
    }

    private fun getLines(): Array<String> {
        val list = ArrayList<String>()
        try {
            BufferedReader(StringReader(fullText)).use { br ->
                var line: String?
                while (br.readLine().also { line = it } != null) {
                    list.add(line ?: continue)
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read M3U playlist lines", t)
        }
        return list.toTypedArray()
    }

    fun getEntries(): Array<PlaylistM3UEntry> {
        return entries.toTypedArray()
    }

    companion object {
        private const val TAG = "PlaylistM3U"
        const val COMMENTMARKER = "#"
        const val EXTENDED = "#EXTM3U"
    }
}
