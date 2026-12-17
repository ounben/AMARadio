package com.ounben.amaradio.recorder

import android.content.ContentValues
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Handles lossless radio stream recording and finalization into Scoped Storage (Android MediaStore).
 * Records into a temporary .part file first, then finalizes per format so duration, seeking,
 * and TV-stream audio extraction work accurately in RecordingPlayerDialog and external players:
 *  - MP3: synchronizes to first valid MPEG frame, scans frames for exact duration, and prepends a
 *         valid ID3v2 cover tag + fresh Xing/Info seek-table header.
 *  - AAC / AAC+ / HLS / MPEG-TS / fMP4 (TV streams): losslessly strips any video tracks and muxes
 *         the audio track via AacMuxer into an M4A container (or clean MP3 if the TV stream carries
 *         MPEG Audio) with zero-based timestamps and embedded cover art.
 *  - OGG / OggFLAC: buffers complete Ogg pages, zero-bases live granulepos across chunk boundaries
 *         and chained streams, recalculates CRC32, and computes exact duration from granulepos.
 */
class MediaWriter(
    private val context: Context,
    private val stationName: String,
    private val format: FormatParser.AudioFormat,
    private val isHls: Boolean = false
) {
    companion object {
        private const val TAG = "MediaWriter"
    }

    private var tempPartFile: File? = null
    private var outputStream: OutputStream? = null
    private var baseFileName: String = ""
    private var tempFilePrefix: String = ""
    private var firstAudioWriteTimeMs: Long = 0L
    private var totalAudioBytesWritten: Long = 0L

    fun hasRecordedAudio(): Boolean = totalAudioBytesWritten > 0L

    private val oggStreamHandler = OggStreamHandler()
    private var mp3Synced = false
    private var tsSynced = false

    fun openStream(stationUuid: String = ""): Boolean {
        val now = System.currentTimeMillis()
        val timeStr = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(now))
        val sanitizedStation = sanitizeFileName(stationName)
        baseFileName = "${sanitizedStation}_$timeStr"
        tempFilePrefix = "${baseFileName}_${System.nanoTime()}"
        firstAudioWriteTimeMs = 0L
        totalAudioBytesWritten = 0L
        mp3Synced = false
        tsSynced = false

        return try {
            val tmpDir = File(context.cacheDir, "recordings_tmp")
            if (!tmpDir.exists()) tmpDir.mkdirs()

            val partExt = if (isHls) "hls.part" else "${format.extension}.part"
            val tmpFile = File(tmpDir, "$tempFilePrefix.$partExt")
            tempPartFile = tmpFile
            outputStream = BufferedOutputStream(FileOutputStream(tmpFile), 64 * 1024)
            Log.i(TAG, "Opened temp recording stream: ${tmpFile.absolutePath} (format=$format, isHls=$isHls)")
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Error creating temp recording file", t)
            false
        }
    }

    fun write(data: ByteArray, length: Int) {
        if (length <= 0) return
        try {
            val os = outputStream ?: return

            if (format == FormatParser.AudioFormat.OGG || format == FormatParser.AudioFormat.OGG_FLAC) {
                val processed = oggStreamHandler.processOggChunk(data, length)
                if (processed.isEmpty()) return
                if (firstAudioWriteTimeMs == 0L) {
                    firstAudioWriteTimeMs = System.currentTimeMillis()
                }
                os.write(processed, 0, processed.size)
                totalAudioBytesWritten += processed.size
                return
            }

            if (format == FormatParser.AudioFormat.MPEG_TS && !isHls && !tsSynced) {
                val syncOffset = FormatParser.findMpegTsSyncOffset(data, length)
                if (syncOffset < 0) {
                    // Wait for a valid 188-byte TS packet alignment
                    return
                }
                tsSynced = true
                val validLen = length - syncOffset
                if (validLen > 0) {
                    if (firstAudioWriteTimeMs == 0L) {
                        firstAudioWriteTimeMs = System.currentTimeMillis()
                    }
                    os.write(data, syncOffset, validLen)
                    totalAudioBytesWritten += validLen
                }
                return
            }

            if (format == FormatParser.AudioFormat.MP3 && !isHls && !mp3Synced) {
                val syncOffset = Mp3FrameHelper.findFirstValidMp3FrameOffset(data, length)
                if (syncOffset < 0) {
                    // Discard leading garbage until we sync to a valid MP3 frame
                    return
                }
                mp3Synced = true
                val validLen = length - syncOffset
                if (validLen > 0) {
                    if (firstAudioWriteTimeMs == 0L) {
                        firstAudioWriteTimeMs = System.currentTimeMillis()
                    }
                    os.write(data, syncOffset, validLen)
                    totalAudioBytesWritten += validLen
                }
                return
            }

            if (firstAudioWriteTimeMs == 0L) {
                firstAudioWriteTimeMs = System.currentTimeMillis()
            }
            os.write(data, 0, length)
            totalAudioBytesWritten += length
        } catch (t: Throwable) {
            Log.e(TAG, "Error writing audio bytes", t)
            throw t
        }
    }

    fun finalizeFile(stationUuid: String): RecordingResult? {
        val partFile = tempPartFile ?: return null
        try {
            if (format == FormatParser.AudioFormat.OGG || format == FormatParser.AudioFormat.OGG_FLAC) {
                val tail = oggStreamHandler.flush()
                if (tail.isNotEmpty()) {
                    outputStream?.write(tail, 0, tail.size)
                    totalAudioBytesWritten += tail.size
                }
            }
            outputStream?.flush()
            outputStream?.close()
        } catch (t: Throwable) {
            Log.e(TAG, "Error closing temp output stream", t)
        } finally {
            outputStream = null
        }

        if (!partFile.exists() || partFile.length() == 0L) {
            try { partFile.delete() } catch (e: Exception) { Log.w(TAG, "Failed to delete empty part file", e) }
            tempPartFile = null
            return null
        }

        val wallClockDurationMs = if (firstAudioWriteTimeMs > 0L) {
            (System.currentTimeMillis() - firstAudioWriteTimeMs).coerceAtLeast(0L)
        } else {
            0L
        }

        var muxedM4aFile: File? = null
        var extractedMp3File: File? = null
        try {
            return when {
                // 1. AAC / AAC+ / HLS / MPEG-TS / fMP4 (including TV streams with video+audio)
                isHls ||
                    format == FormatParser.AudioFormat.AAC ||
                    format == FormatParser.AudioFormat.AAC_PLUS ||
                    format == FormatParser.AudioFormat.MPEG_TS ||
                    format == FormatParser.AudioFormat.M4A -> {
                    val m4aFile = File(partFile.parentFile, "$tempFilePrefix.m4a")
                    val mp3File = File(partFile.parentFile, "$tempFilePrefix.extracted.mp3")
                    muxedM4aFile = m4aFile
                    extractedMp3File = mp3File

                    val muxResult = AacMuxer.extractAudioFromContainer(partFile, m4aFile, mp3File)

                    if (muxResult.success &&
                        muxResult.outputFormat == FormatParser.AudioFormat.M4A &&
                        m4aFile.exists() && m4aFile.length() > 0L
                    ) {
                        if (stationUuid.isNotEmpty()) {
                            TagEmbedder.embedM4aCoverArt(m4aFile, context, stationUuid, stationName)
                        }
                        val exactDuration = resolveBestDurationMs(
                            computedMs = muxResult.durationMs,
                            file = m4aFile,
                            wallClockMs = wallClockDurationMs
                        )
                        publishFileToMediaStore(
                            sourceFile = m4aFile,
                            finalFormat = FormatParser.AudioFormat.M4A,
                            durationMs = exactDuration
                        )
                    } else if (muxResult.success &&
                        muxResult.outputFormat == FormatParser.AudioFormat.MP3 &&
                        mp3File.exists() && mp3File.length() > 0L
                    ) {
                        val analysis = Mp3FrameHelper.analyzeMp3File(mp3File)
                        val id3Tag = if (stationUuid.isNotEmpty()) {
                            TagEmbedder.createId3v2CoverArtTag(context, stationUuid, stationName)
                        } else {
                            null
                        }
                        val exactDuration = if (analysis.durationMs > 0L) {
                            analysis.durationMs
                        } else {
                            resolveBestDurationMs(0L, mp3File, wallClockDurationMs)
                        }
                        publishMp3ToMediaStore(
                            rawPartFile = mp3File,
                            analysis = analysis,
                            id3Tag = id3Tag,
                            durationMs = exactDuration
                        )
                    } else {
                        // Graceful fallback if an exotic stream cannot be demuxed by MediaExtractor/MediaMuxer
                        Log.w(TAG, "Audio extraction/muxing failed for $baseFileName; falling back to raw ${format.extension}")
                        val fallbackFormat = if (format == FormatParser.AudioFormat.MPEG_TS) {
                            FormatParser.AudioFormat.MPEG_TS
                        } else {
                            format
                        }
                        val fallbackDuration = resolveBestDurationMs(
                            computedMs = 0L,
                            file = partFile,
                            wallClockMs = wallClockDurationMs
                        )
                        publishFileToMediaStore(
                            sourceFile = partFile,
                            finalFormat = fallbackFormat,
                            durationMs = fallbackDuration
                        )
                    }
                }

                // 2. MP3 -> exact frame scan + ID3v2 cover art + fresh Xing/Info seek header
                format == FormatParser.AudioFormat.MP3 || format == FormatParser.AudioFormat.UNKNOWN -> {
                    val analysis = Mp3FrameHelper.analyzeMp3File(partFile)
                    val id3Tag = if (stationUuid.isNotEmpty()) {
                        TagEmbedder.createId3v2CoverArtTag(context, stationUuid, stationName)
                    } else {
                        null
                    }
                    val exactDuration = if (analysis.durationMs > 0L) {
                        analysis.durationMs
                    } else {
                        resolveBestDurationMs(0L, partFile, wallClockDurationMs)
                    }
                    publishMp3ToMediaStore(
                        rawPartFile = partFile,
                        analysis = analysis,
                        id3Tag = id3Tag,
                        durationMs = exactDuration
                    )
                }

                // 3. OGG / OggFLAC -> exact duration from normalized granule positions
                format == FormatParser.AudioFormat.OGG || format == FormatParser.AudioFormat.OGG_FLAC -> {
                    val computedOggMs = oggStreamHandler.getComputedDurationMs()
                    val exactDuration = resolveBestDurationMs(
                        computedMs = computedOggMs,
                        file = partFile,
                        wallClockMs = wallClockDurationMs,
                        trustRetrieverOnlyIfReasonable = true
                    )
                    publishFileToMediaStore(
                        sourceFile = partFile,
                        finalFormat = format,
                        durationMs = exactDuration
                    )
                }

                // 4. FLAC or other formats
                else -> {
                    val exactDuration = resolveBestDurationMs(
                        computedMs = 0L,
                        file = partFile,
                        wallClockMs = wallClockDurationMs
                    )
                    publishFileToMediaStore(
                        sourceFile = partFile,
                        finalFormat = format,
                        durationMs = exactDuration
                    )
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Error finalizing recording file $baseFileName", t)
            return null
        } finally {
            try { partFile.delete() } catch (e: Exception) { Log.w(TAG, "Failed to delete temp part file", e) }
            try { muxedM4aFile?.delete() } catch (e: Exception) { Log.w(TAG, "Failed to delete temp M4A file", e) }
            try { extractedMp3File?.delete() } catch (e: Exception) { Log.w(TAG, "Failed to delete temp MP3 file", e) }
            tempPartFile = null
        }
    }

    private fun resolveBestDurationMs(
        computedMs: Long,
        file: File,
        wallClockMs: Long,
        trustRetrieverOnlyIfReasonable: Boolean = false
    ): Long {
        if (computedMs > 0L) return computedMs

        val retrieverMs = getFileDurationMs(file)
        if (retrieverMs > 0L) {
            if (!trustRetrieverOnlyIfReasonable || wallClockMs <= 0L) {
                return retrieverMs
            }
            val upperBound = maxOf(wallClockMs * 3L, wallClockMs + 60_000L)
            if (retrieverMs <= upperBound) {
                return retrieverMs
            }
        }
        return wallClockMs
    }

    private fun createMediaStoreEntry(finalFileName: String, finalFormat: FormatParser.AudioFormat): Uri? {
        val sanitizedStation = sanitizeFileName(stationName)
        val relativePath = "${Environment.DIRECTORY_MUSIC}/AMARadio/$sanitizedStation"

        val contentValues = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, finalFileName)
            put(MediaStore.Audio.Media.MIME_TYPE, finalFormat.mimeType)
            put(MediaStore.Audio.Media.TITLE, sanitizedStation)
            put(MediaStore.Audio.Media.DATE_ADDED, System.currentTimeMillis() / 1000)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Audio.Media.RELATIVE_PATH, relativePath)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
        }

        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        return try {
            context.contentResolver.insert(collection, contentValues).also { inserted ->
                if (inserted == null) {
                    Log.e(TAG, "MediaStore insert returned null for $finalFileName")
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Error inserting MediaStore entry for $finalFileName", t)
            null
        }
    }

    private fun deleteOrphanedMediaStoreEntry(uri: Uri) {
        try {
            context.contentResolver.delete(uri, null, null)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to clean up orphaned MediaStore entry $uri", t)
        }
    }

    private fun finishMediaStoreEntry(uri: Uri, finalFileName: String, durationMs: Long, totalBytes: Long) {
        val updateValues = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, finalFileName)
            put(MediaStore.Audio.Media.DURATION, durationMs)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Audio.Media.IS_PENDING, 0)
            }
        }
        try {
            val count = context.contentResolver.update(uri, updateValues, null, null)
            Log.i(TAG, "Finalized MediaStore entry (IS_PENDING=0, DURATION=${durationMs}ms, updated=$count) for $finalFileName ($totalBytes bytes)")
        } catch (t: Throwable) {
            Log.e(TAG, "Error finalizing MediaStore entry for $finalFileName", t)
        }
    }

    private fun publishMp3ToMediaStore(
        rawPartFile: File,
        analysis: Mp3FrameHelper.Mp3Analysis,
        id3Tag: ByteArray?,
        durationMs: Long
    ): RecordingResult? {
        val finalFormat = FormatParser.AudioFormat.MP3
        val finalFileName = "$baseFileName.${finalFormat.extension}"

        if (RecordingStorageHelper.requiresSafFolder()) {
            return publishViaSafOrFallback(
                finalFileName = finalFileName,
                finalFormat = finalFormat,
                durationMs = durationMs
            ) { os ->
                Mp3FrameHelper.writeFinalizedMp3(rawPartFile, analysis, id3Tag, os)
            }
        }

        val uri = createMediaStoreEntry(finalFileName, finalFormat) ?: return null

        val bytesWritten = try {
            context.contentResolver.openOutputStream(uri)?.use { os ->
                Mp3FrameHelper.writeFinalizedMp3(rawPartFile, analysis, id3Tag, os)
            } ?: run {
                Log.e(TAG, "openOutputStream returned null for MP3 MediaStore URI $uri")
                deleteOrphanedMediaStoreEntry(uri)
                return null
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed writing finalized MP3 to MediaStore ($finalFileName)", t)
            deleteOrphanedMediaStoreEntry(uri)
            return null
        }

        finishMediaStoreEntry(uri, finalFileName, durationMs, bytesWritten)

        return RecordingResult(
            uri = uri,
            fileName = finalFileName,
            durationMs = durationMs,
            fileSizeBytes = bytesWritten,
            format = finalFormat
        )
    }

    private fun publishFileToMediaStore(
        sourceFile: File,
        finalFormat: FormatParser.AudioFormat,
        durationMs: Long
    ): RecordingResult? {
        val finalFileName = "$baseFileName.${finalFormat.extension}"

        if (RecordingStorageHelper.requiresSafFolder()) {
            return publishViaSafOrFallback(
                finalFileName = finalFileName,
                finalFormat = finalFormat,
                durationMs = durationMs
            ) { os ->
                copyFileToOutputStream(sourceFile, os)
            }
        }

        val uri = createMediaStoreEntry(finalFileName, finalFormat) ?: return null

        var bytesWritten = 0L
        try {
            val opened = context.contentResolver.openOutputStream(uri)?.use { rawOs ->
                bytesWritten = copyFileToOutputStream(sourceFile, rawOs)
                true
            } ?: false
            if (!opened) {
                Log.e(TAG, "openOutputStream returned null for MediaStore URI $uri")
                deleteOrphanedMediaStoreEntry(uri)
                return null
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed writing recording to MediaStore ($finalFileName)", t)
            deleteOrphanedMediaStoreEntry(uri)
            return null
        }

        finishMediaStoreEntry(uri, finalFileName, durationMs, bytesWritten)

        return RecordingResult(
            uri = uri,
            fileName = finalFileName,
            durationMs = durationMs,
            fileSizeBytes = bytesWritten,
            format = finalFormat
        )
    }

    private fun publishViaSafOrFallback(
        finalFileName: String,
        finalFormat: FormatParser.AudioFormat,
        durationMs: Long,
        writer: (OutputStream) -> Long
    ): RecordingResult? {
        // 1. Primary path on API 26-28: persisted SAF tree folder
        val safUri = RecordingStorageHelper.createSafRecordingFile(
            context = context,
            stationName = stationName,
            finalFileName = finalFileName,
            mimeType = finalFormat.mimeType
        )
        if (safUri != null) {
            try {
                val bytesWritten = context.contentResolver.openOutputStream(safUri)?.use { rawOs ->
                    writer(rawOs)
                }
                if (bytesWritten != null && bytesWritten > 0L) {
                    Log.i(TAG, "Saved recording via SAF: $safUri ($bytesWritten bytes)")
                    return RecordingResult(
                        uri = safUri,
                        fileName = finalFileName,
                        durationMs = durationMs,
                        fileSizeBytes = bytesWritten,
                        format = finalFormat,
                        savedToFallback = false
                    )
                }
                Log.w(TAG, "SAF output stream returned null or 0 bytes for $finalFileName; cleaning up")
                RecordingStorageHelper.deleteSafDocumentQuietly(context, safUri)
            } catch (t: Throwable) {
                Log.e(TAG, "Failed writing recording via SAF ($finalFileName); falling back to app storage", t)
                RecordingStorageHelper.deleteSafDocumentQuietly(context, safUri)
            }
        }

        // 2. Non-loss fallback: app-private external Music dir (no manifest permission required)
        val fallbackFile = RecordingStorageHelper.createAppFallbackRecordingFile(
            context = context,
            stationName = stationName,
            finalFileName = finalFileName
        ) ?: return null

        return try {
            val bytesWritten = FileOutputStream(fallbackFile).use { fos ->
                writer(fos)
            }
            if (bytesWritten <= 0L || !fallbackFile.exists()) {
                try { fallbackFile.delete() } catch (_: Exception) {}
                return null
            }
            Log.i(TAG, "Saved recording to app-private fallback storage: ${fallbackFile.absolutePath} ($bytesWritten bytes)")
            RecordingResult(
                uri = Uri.fromFile(fallbackFile),
                fileName = fallbackFile.name,
                durationMs = durationMs,
                fileSizeBytes = bytesWritten,
                format = finalFormat,
                savedToFallback = true
            )
        } catch (t: Throwable) {
            Log.e(TAG, "Failed writing recording to app-private fallback storage ($finalFileName)", t)
            try { fallbackFile.delete() } catch (_: Exception) {}
            null
        }
    }

    private fun copyFileToOutputStream(sourceFile: File, rawOs: OutputStream): Long {
        var bytesWritten = 0L
        BufferedOutputStream(rawOs, 64 * 1024).use { bos ->
            BufferedInputStream(FileInputStream(sourceFile), 64 * 1024).use { bis ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val r = bis.read(buf)
                    if (r <= 0) break
                    bos.write(buf, 0, r)
                    bytesWritten += r
                }
                bos.flush()
            }
        }
        return bytesWritten
    }

    private fun getFileDurationMs(file: File): Long {
        var retriever: MediaMetadataRetriever? = null
        return try {
            retriever = MediaMetadataRetriever()
            retriever.setDataSource(file.absolutePath)
            val durationStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            durationStr?.toLongOrNull() ?: 0L
        } catch (t: Throwable) {
            Log.w(TAG, "MediaMetadataRetriever failed to read duration for ${file.name}: ${t.message}")
            0L
        } finally {
            try { retriever?.release() } catch (e: Exception) { Log.w(TAG, "Failed to release MediaMetadataRetriever", e) }
        }
    }

    private fun sanitizeFileName(name: String): String =
        RecordingStorageHelper.sanitizeFolderName(name)

    data class RecordingResult(
        val uri: Uri,
        val fileName: String,
        val durationMs: Long,
        val fileSizeBytes: Long,
        val format: FormatParser.AudioFormat,
        val savedToFallback: Boolean = false
    )
}
