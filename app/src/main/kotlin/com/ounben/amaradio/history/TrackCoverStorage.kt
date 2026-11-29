package com.ounben.amaradio.history

import android.graphics.Bitmap
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale

/**
 * Persists downloaded track album covers as compact JPEGs in internal storage (`filesDir/track_covers`)
 * so Track History entries keep their covers offline until pruned by history truncation or cleared.
 */
class TrackCoverStorage(private val coverDir: File) {

    fun fileNameForUrl(sourceUrl: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(sourceUrl.trim().toByteArray(Charsets.UTF_8))
        val hex = StringBuilder(HASH_HEX_LENGTH)
        for (i in 0 until HASH_HEX_LENGTH / 2) {
            hex.append(String.format(Locale.US, "%02x", digest[i]))
        }
        return "$hex.jpg"
    }

    fun findCachedFile(sourceUrl: String): File? {
        return try {
            val trimmed = sourceUrl.trim()
            if (trimmed.isEmpty()) return null
            val file = if (trimmed.startsWith("file:", ignoreCase = true)) {
                val name = extractManagedFileName(trimmed) ?: return null
                File(coverDir, name)
            } else {
                File(coverDir, fileNameForUrl(trimmed))
            }
            file.takeIf { it.isFile && it.length() > 0L }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to find cached track cover", t)
            null
        }
    }

    fun saveCoverBitmap(sourceUrl: String, bitmap: Bitmap): String? {
        val trimmed = sourceUrl.trim()
        if (trimmed.isEmpty()) return null
        var tmpFile: File? = null
        return try {
            if (bitmap.isRecycled) return null
            findCachedFile(trimmed)?.let { existing ->
                try {
                    existing.setLastModified(System.currentTimeMillis())
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed to update cached cover timestamp", t)
                }
                return toFileUri(existing)
            }
            if (!coverDir.exists() && !coverDir.mkdirs() && !coverDir.isDirectory) {
                Log.w(TAG, "Failed to create track cover directory: ${coverDir.absolutePath}")
                return null
            }
            val target = File(coverDir, fileNameForUrl(trimmed))
            val tmp = File(coverDir, "${target.name}.tmp")
            tmpFile = tmp
            FileOutputStream(tmp).use { out ->
                val ok = bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                if (!ok) {
                    Log.w(TAG, "Failed to compress track cover bitmap to JPEG")
                    deleteQuietly(tmp)
                    return null
                }
            }
            if (!tmp.renameTo(target)) {
                if (target.exists()) {
                    deleteQuietly(target)
                }
                if (!tmp.renameTo(target)) {
                    Log.w(TAG, "Failed to move temporary cover file to ${target.name}")
                    deleteQuietly(tmp)
                    return null
                }
            }
            tmpFile = null
            toFileUri(target)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to save track cover bitmap", t)
            tmpFile?.let { deleteQuietly(it) }
            null
        }
    }

    fun pruneUnused(
        referencedArtUrls: Collection<String>,
        minAgeMs: Long = DEFAULT_PRUNE_MIN_AGE_MS,
        nowMs: Long = System.currentTimeMillis()
    ): Int {
        var deleted = 0
        try {
            val files = coverDir.listFiles() ?: return 0
            val keepNames = HashSet<String>(referencedArtUrls.size)
            for (url in referencedArtUrls) {
                extractManagedFileName(url)?.let { keepNames.add(it) }
            }
            for (file in files) {
                try {
                    if (!file.isFile) continue
                    if (keepNames.contains(file.name)) continue
                    if (minAgeMs > 0L && (nowMs - file.lastModified()) < minAgeMs) continue
                    if (file.delete()) deleted++
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed to prune track cover file ${file.name}", t)
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to prune unused track covers", t)
        }
        return deleted
    }

    fun clearAll(): Int {
        var deleted = 0
        try {
            val files = coverDir.listFiles() ?: return 0
            for (file in files) {
                try {
                    if (file.isFile && file.delete()) deleted++
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed to delete track cover file ${file.name}", t)
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to clear track cover cache", t)
        }
        return deleted
    }

    internal fun extractManagedFileName(artUrl: String): String? {
        val trimmed = artUrl.trim()
        if (!trimmed.startsWith("file:", ignoreCase = true)) return null
        val noQuery = trimmed.substringBefore('?')
        val marker = "/$DIR_NAME/"
        val idx = noQuery.lastIndexOf(marker)
        if (idx < 0) return null
        val name = noQuery.substring(idx + marker.length)
        if (name.isEmpty() || name == "." || name == ".." || name.contains('/') || name.contains('\\')) {
            return null
        }
        return name
    }

    internal fun toFileUri(file: File): String {
        val path = file.absolutePath
        return if (path.startsWith("/")) "file://$path" else file.toURI().toString()
    }

    private fun deleteQuietly(file: File) {
        try {
            if (file.exists() && !file.delete()) {
                Log.w(TAG, "Could not delete file ${file.name}")
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to delete file ${file.name}", t)
        }
    }

    companion object {
        private const val TAG = "TrackCoverStorage"
        const val DIR_NAME = "track_covers"
        private const val HASH_HEX_LENGTH = 24
        private const val JPEG_QUALITY = 82
        const val DEFAULT_PRUNE_MIN_AGE_MS = 30_000L
    }
}
