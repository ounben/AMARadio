package com.ounben.amaradio.backup

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale

/**
 * Compatibility helper for file import/export on devices where the system SAF UI
 * (`documentsui`) is disabled or stripped (e.g. Android Car Head Units).
 *
 * Strategy (Google Play / F-Droid compliant, zero storage permissions):
 * - Open/Import: Try `ACTION_OPEN_DOCUMENT` first, fall back to `ACTION_GET_CONTENT`
 *   wrapped in a chooser so third-party file managers can handle selection.
 * - Create/Export: Try `ACTION_CREATE_DOCUMENT` first; if unavailable, fall back to
 *   `MediaStore.Downloads` on API 29+ (`Downloads/AMARadio/...`) or a `FileProvider`
 *   share sheet (`ACTION_SEND`) from `cacheDir/shared_exports/`.
 * - Incoming `ACTION_VIEW` / `ACTION_SEND`: Detect `.zip` backups safely before
 *   showing an import confirmation dialog.
 */
object BackupFileHelper {

    private const val TAG = "BackupFileHelper"
    private const val SHARED_EXPORTS_DIR = "shared_exports"
    private const val PENDING_IMPORTS_DIR = "pending_imports"
    private const val DOWNLOADS_SUBFOLDER = "AMARadio"
    internal const val MAX_INCOMING_BACKUP_BYTES = 120L * 1024L * 1024L

    private val ZIP_MIME_TYPES = setOf(
        "application/zip",
        "application/x-zip-compressed",
        "application/x-zip"
    )

    private val PLAYLIST_MIME_TYPES = setOf(
        "audio/x-mpegurl",
        "audio/mpegurl",
        "application/vnd.apple.mpegurl",
        "application/x-mpegurl",
        "audio/x-scpls",
        "application/pls+xml"
    )

    sealed class FallbackExportResult {
        data class SavedToDownloads(val displayPath: String) : FallbackExportResult()
        data object SharedViaChooser : FallbackExportResult()
        data object Failed : FallbackExportResult()
    }

    fun buildOpenDocumentIntent(
        mimeType: String,
        extraMimeTypes: Array<String>? = null
    ): Intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = mimeType
        if (!extraMimeTypes.isNullOrEmpty()) {
            putExtra(Intent.EXTRA_MIME_TYPES, extraMimeTypes)
        }
    }

    fun buildGetContentIntent(
        mimeType: String,
        extraMimeTypes: Array<String>? = null
    ): Intent = Intent(Intent.ACTION_GET_CONTENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = mimeType
        if (!extraMimeTypes.isNullOrEmpty()) {
            putExtra(Intent.EXTRA_MIME_TYPES, extraMimeTypes)
        }
    }

    fun buildCreateDocumentIntent(
        mimeType: String,
        fileName: String
    ): Intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = mimeType
        putExtra(Intent.EXTRA_TITLE, fileName)
    }

    fun canResolveIntent(context: Context, intent: Intent): Boolean {
        return try {
            intent.resolveActivity(context.packageManager) != null
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to resolve intent action=${intent.action}", t)
            false
        }
    }

    /**
     * Attempts to launch [Intent.ACTION_OPEN_DOCUMENT] first; if `documentsui` is missing,
     * disabled, or throws [ActivityNotFoundException] / [SecurityException], falls back
     * to [Intent.ACTION_GET_CONTENT] wrapped in a chooser for third-party file managers.
     *
     * @return `true` if a picker was launched, `false` if no compatible picker exists.
     */
    fun launchOpenFileWithFallback(
        context: Context,
        mimeType: String,
        extraMimeTypes: Array<String>? = null,
        chooserTitle: CharSequence? = null,
        launch: (Intent) -> Unit
    ): Boolean {
        val openDocIntent = buildOpenDocumentIntent(mimeType, extraMimeTypes)
        val getContentIntent = buildGetContentIntent(mimeType, extraMimeTypes)
        return dispatchOpenWithFallback(
            canResolveOpenDocument = { canResolveIntent(context, openDocIntent) },
            canResolveGetContent = { canResolveIntent(context, getContentIntent) },
            launchPrimary = { launch(openDocIntent) },
            launchFallback = {
                val chooser = Intent.createChooser(getContentIntent, chooserTitle)
                launch(chooser)
            }
        )
    }

    internal fun dispatchOpenWithFallback(
        canResolveOpenDocument: () -> Boolean,
        canResolveGetContent: () -> Boolean,
        launchPrimary: () -> Unit,
        launchFallback: () -> Unit
    ): Boolean {
        if (canResolveOpenDocument()) {
            try {
                launchPrimary()
                return true
            } catch (e: ActivityNotFoundException) {
                Log.w(TAG, "ACTION_OPEN_DOCUMENT failed, falling back to ACTION_GET_CONTENT", e)
            } catch (e: SecurityException) {
                Log.w(TAG, "ACTION_OPEN_DOCUMENT rejected, falling back to ACTION_GET_CONTENT", e)
            } catch (t: Throwable) {
                Log.w(TAG, "ACTION_OPEN_DOCUMENT unexpected error, falling back to ACTION_GET_CONTENT", t)
            }
        } else {
            Log.i(TAG, "ACTION_OPEN_DOCUMENT unavailable, trying ACTION_GET_CONTENT fallback")
        }

        if (!canResolveGetContent()) {
            Log.w(TAG, "ACTION_GET_CONTENT cannot be resolved on this device")
            return false
        }

        return try {
            launchFallback()
            true
        } catch (t: Throwable) {
            Log.e(TAG, "ACTION_GET_CONTENT fallback launch failed", t)
            false
        }
    }

    /**
     * Attempts to launch [Intent.ACTION_CREATE_DOCUMENT]. Returns `false` if SAF document creation
     * is unavailable or fails, allowing callers to trigger [exportWithFallback].
     */
    fun launchCreateDocument(
        context: Context,
        mimeType: String,
        fileName: String,
        launch: (Intent) -> Unit
    ): Boolean {
        val createDocIntent = buildCreateDocumentIntent(mimeType, fileName)
        if (!canResolveIntent(context, createDocIntent)) {
            Log.i(TAG, "ACTION_CREATE_DOCUMENT unavailable for $fileName")
            return false
        }
        return try {
            launch(createDocIntent)
            true
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "ACTION_CREATE_DOCUMENT failed for $fileName", e)
            false
        } catch (e: SecurityException) {
            Log.w(TAG, "ACTION_CREATE_DOCUMENT rejected for $fileName", e)
            false
        } catch (t: Throwable) {
            Log.w(TAG, "ACTION_CREATE_DOCUMENT unexpected error for $fileName", t)
            false
        }
    }

    /**
     * Opens an [OutputStream] for [uri] with `"wt"` (write + truncate) so overwriting an existing
     * document on Android 10+ never leaves trailing bytes from a longer previous file.
     * Falls back to default mode if the provider does not support `"wt"`.
     */
    fun openTruncatingOutputStream(context: Context, uri: Uri): OutputStream? {
        try {
            val truncating = context.contentResolver.openOutputStream(uri, "wt")
            if (truncating != null) {
                Log.d(TAG, "Opened truncating output stream (mode=wt) for uri=$uri")
                return truncating
            }
            Log.w(TAG, "openOutputStream(mode=wt) returned null for uri=$uri, falling back to default mode")
        } catch (t: Throwable) {
            Log.w(TAG, "openOutputStream(mode=wt) failed for uri=$uri, falling back to default mode", t)
        }
        return try {
            context.contentResolver.openOutputStream(uri).also { stream ->
                if (stream == null) {
                    Log.e(TAG, "Fallback openOutputStream returned null for uri=$uri")
                } else {
                    Log.d(TAG, "Opened fallback output stream (default mode) for uri=$uri")
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to open output stream for uri=$uri", t)
            null
        }
    }

    /**
     * Permission-free export fallback when `ACTION_CREATE_DOCUMENT` is unavailable:
     * 1. On API 29+ (Android 10+), saves directly into `Downloads/AMARadio/` via `MediaStore.Downloads`.
     * 2. On API 26–28 (or if `MediaStore.Downloads` fails), writes to `cacheDir/shared_exports/`
     *    and opens an `ACTION_SEND` chooser via `FileProvider`.
     */
    suspend fun exportWithFallback(
        context: Context,
        fileName: String,
        mimeType: String,
        chooserTitle: CharSequence,
        writeContent: suspend (OutputStream) -> Boolean
    ): FallbackExportResult {
        val safeName = sanitizeExportFileName(fileName)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val savedPath = saveToMediaStoreDownloads(context, safeName, mimeType, writeContent)
            if (savedPath != null) {
                return FallbackExportResult.SavedToDownloads(savedPath)
            }
        }

        val shared = exportToCacheAndShare(context, safeName, mimeType, chooserTitle, writeContent)
        return if (shared) {
            FallbackExportResult.SharedViaChooser
        } else {
            FallbackExportResult.Failed
        }
    }

    private suspend fun saveToMediaStoreDownloads(
        context: Context,
        fileName: String,
        mimeType: String,
        writeContent: suspend (OutputStream) -> Boolean
    ): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return withContext(Dispatchers.IO) {
            val resolver = context.applicationContext.contentResolver
            val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/$DOWNLOADS_SUBFOLDER"
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, relativePath)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            var insertedUri: Uri? = null
            try {
                insertedUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                val uri = insertedUri ?: return@withContext null
                val ok = resolver.openOutputStream(uri)?.use { os ->
                    writeContent(os)
                } ?: false
                if (!ok) {
                    runCatching { resolver.delete(uri, null, null) }
                    return@withContext null
                }
                val finishValues = ContentValues().apply {
                    put(MediaStore.Downloads.IS_PENDING, 0)
                }
                resolver.update(uri, finishValues, null, null)
                "$relativePath/$fileName"
            } catch (e: CancellationException) {
                insertedUri?.let { runCatching { resolver.delete(it, null, null) } }
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "MediaStore.Downloads fallback export failed for $fileName", t)
                insertedUri?.let { runCatching { resolver.delete(it, null, null) } }
                null
            }
        }
    }

    private suspend fun exportToCacheAndShare(
        context: Context,
        fileName: String,
        mimeType: String,
        chooserTitle: CharSequence,
        writeContent: suspend (OutputStream) -> Boolean
    ): Boolean {
        val shareFile = withContext(Dispatchers.IO) {
            try {
                val exportDir = File(context.cacheDir, SHARED_EXPORTS_DIR)
                if (!exportDir.exists()) exportDir.mkdirs()
                // Clean up stale shared export files so cache does not grow unbounded
                exportDir.listFiles()?.forEach { oldFile ->
                    if (oldFile.isFile) runCatching { oldFile.delete() }
                }
                val target = File(exportDir, fileName)
                val ok = FileOutputStream(target).use { fos ->
                    writeContent(fos)
                }
                if (!ok || !target.exists() || target.length() <= 0L) {
                    runCatching { target.delete() }
                    null
                } else {
                    target
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Failed writing fallback export file to cache: $fileName", t)
                null
            }
        } ?: return false

        return withContext(Dispatchers.Main) {
            try {
                val authority = "${context.packageName}.fileprovider"
                val contentUri = FileProvider.getUriForFile(context, authority, shareFile)
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = mimeType
                    putExtra(Intent.EXTRA_STREAM, contentUri)
                    putExtra(Intent.EXTRA_TITLE, fileName)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(shareIntent, chooserTitle)
                context.startActivity(chooser)
                true
            } catch (t: Throwable) {
                Log.e(TAG, "Failed launching ACTION_SEND chooser for $fileName", t)
                runCatching { shareFile.delete() }
                false
            }
        }
    }

    /**
     * Extracts the shared/viewed [Uri] from an incoming [Intent.ACTION_VIEW] or
     * [Intent.ACTION_SEND] intent, restricting to `content://` and `file://` schemes.
     */
    fun extractIncomingUri(intent: Intent?): Uri? {
        if (intent == null) return null
        val candidate: Uri = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> {
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            }
            else -> null
        } ?: return null

        val scheme = candidate.scheme?.lowercase(Locale.ROOT)
        return if (scheme == "content" || scheme == "file") candidate else null
    }

    fun isLikelyZipBackup(mimeType: String?, displayName: String?, uri: Uri?): Boolean {
        val normalizedMime = mimeType?.lowercase(Locale.ROOT)?.substringBefore(';')?.trim()
        if (normalizedMime != null && normalizedMime in ZIP_MIME_TYPES) return true
        if (hasExtension(displayName, ".zip")) return true
        if (hasExtension(uri?.lastPathSegment, ".zip")) return true
        return false
    }

    fun isLikelyPlaylist(mimeType: String?, displayName: String?, uri: Uri?): Boolean {
        val normalizedMime = mimeType?.lowercase(Locale.ROOT)?.substringBefore(';')?.trim()
        if (normalizedMime != null && normalizedMime in PLAYLIST_MIME_TYPES) return true
        val extensions = listOf(".m3u", ".m3u8", ".pls")
        if (extensions.any { hasExtension(displayName, it) }) return true
        if (extensions.any { hasExtension(uri?.lastPathSegment, it) }) return true
        return false
    }

    /**
     * Checks whether the first 4 bytes of [inputStream] match the standard ZIP local file header
     * magic (`PK\x03\x04`). Used to disambiguate `ACTION_VIEW` intents with generic MIME types.
     */
    fun hasZipMagicHeader(inputStream: InputStream): Boolean {
        val header = ByteArray(4)
        var offset = 0
        while (offset < 4) {
            val read = inputStream.read(header, offset, 4 - offset)
            if (read == -1) return false
            offset += read
        }
        return header[0] == 0x50.toByte() &&
            header[1] == 0x4B.toByte() &&
            header[2] == 0x03.toByte() &&
            header[3] == 0x04.toByte()
    }

    /**
     * Copies an incoming backup stream into a bounded temporary file inside `cacheDir/pending_imports/`.
     * Reading once into cache avoids single-use ContentProvider stream errors and temporary URI
     * permission revocation while the confirmation dialog is open.
     */
    suspend fun stageIncomingBackupToTempFile(context: Context, uri: Uri): File? = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, PENDING_IMPORTS_DIR)
        if (!dir.exists()) dir.mkdirs()
        cleanupStagedImports(context)
        val tempFile = File(dir, "incoming_backup_${System.currentTimeMillis()}.zip")
        try {
            val input = context.contentResolver.openInputStream(uri) ?: return@withContext null
            var total = 0L
            input.use { ins ->
                FileOutputStream(tempFile).use { fos ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        val read = ins.read(buffer)
                        if (read == -1) break
                        total += read
                        if (total > MAX_INCOMING_BACKUP_BYTES) {
                            Log.w(TAG, "Rejected incoming backup exceeding $MAX_INCOMING_BACKUP_BYTES bytes")
                            runCatching { tempFile.delete() }
                            return@withContext null
                        }
                        fos.write(buffer, 0, read)
                    }
                }
            }
            if (total <= 0L) {
                runCatching { tempFile.delete() }
                null
            } else {
                tempFile
            }
        } catch (e: CancellationException) {
            runCatching { tempFile.delete() }
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "Failed staging incoming backup from uri=$uri", t)
            runCatching { tempFile.delete() }
            null
        }
    }

    fun cleanupStagedImports(context: Context) {
        try {
            val dir = File(context.cacheDir, PENDING_IMPORTS_DIR)
            if (dir.exists() && dir.isDirectory) {
                dir.listFiles()?.forEach { file ->
                    if (file.isFile) runCatching { file.delete() }
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed cleaning up staged import files", t)
        }
    }

    internal fun sanitizeExportFileName(fileName: String): String {
        val cleaned = fileName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._ -]"), "_")
            .trim()
        return cleaned.ifBlank { "AMARadio_Export" }
    }

    private fun hasExtension(name: String?, ext: String): Boolean {
        if (name.isNullOrBlank()) return false
        return name.trim().lowercase(Locale.ROOT).endsWith(ext)
    }
}
