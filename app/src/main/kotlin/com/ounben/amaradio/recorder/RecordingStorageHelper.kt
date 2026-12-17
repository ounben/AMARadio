package com.ounben.amaradio.recorder

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.UriPermission
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.documentfile.provider.DocumentFile
import androidx.preference.PreferenceManager
import com.ounben.amaradio.R
import com.ounben.amaradio.ui.showAppToast
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Coordinates recording storage across Android API levels without requiring
 * `WRITE_EXTERNAL_STORAGE` in `AndroidManifest.xml`:
 * - API 29+ (Android 10+): Scoped Storage via `MediaStore.Audio.Media` (handled in [MediaWriter]).
 * - API 26-28 (Android 8.0-9): Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE`) with
 *   persisted URI permissions, plus a non-loss app-private fallback under
 *   `getExternalFilesDir(Environment.DIRECTORY_MUSIC)/AMARadio/<station>/`.
 */
object RecordingStorageHelper {
    private const val TAG = "RecordingStorageHelper"
    const val PREF_KEY_RECORDING_SAF_TREE_URI = "recording_saf_tree_uri"
    private const val ROOT_FOLDER_NAME = "AMARadio"
    private const val PRIMARY_MUSIC_DOCUMENT_ID = "primary:Music"
    private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

    /** Lightweight grant representation for unit-testing persisted permission checks. */
    data class PersistedGrant(
        val uriString: String,
        val isReadPermission: Boolean,
        val isWritePermission: Boolean
    )

    /**
     * Returns `true` on Android 8.0-9 (API 26-28) where `MediaStore` shared-storage inserts
     * require `WRITE_EXTERNAL_STORAGE`, so SAF (`ACTION_OPEN_DOCUMENT_TREE`) is used instead.
     */
    fun requiresSafFolder(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
        sdkInt < Build.VERSION_CODES.Q

    fun sanitizeFolderName(name: String): String {
        var sanitized = name.replace(Regex("""[\\/:*?"<>|!#$%&'()+,;=@\[\]^`{}~.]"""), "_").trim()
        while (sanitized.startsWith("_")) {
            sanitized = sanitized.substring(1).trim()
        }
        while (sanitized.endsWith("_")) {
            sanitized = sanitized.substring(0, sanitized.length - 1).trim()
        }
        return sanitized.ifEmpty { "Radio_Station" }
    }

    fun resolveMimeTypeForExtension(extension: String): String =
        when (extension.trim().lowercase(Locale.ROOT).removePrefix(".")) {
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "aac" -> "audio/aac"
            "ogg", "oga" -> "audio/ogg"
            "flac" -> "audio/flac"
            "ts" -> "video/mp2t"
            else -> "audio/*"
        }

    fun hasPersistedReadWriteGrant(
        grants: Collection<PersistedGrant>,
        targetUriString: String
    ): Boolean {
        if (targetUriString.isBlank()) return false
        return grants.any {
            it.uriString == targetUriString && it.isReadPermission && it.isWritePermission
        }
    }

    fun hasPersistedReadWriteGrant(
        persistedPermissions: Collection<UriPermission>,
        treeUri: Uri
    ): Boolean = hasPersistedReadWriteGrant(
        grants = persistedPermissions.map {
            PersistedGrant(
                uriString = it.uri.toString(),
                isReadPermission = it.isReadPermission,
                isWritePermission = it.isWritePermission
            )
        },
        targetUriString = treeUri.toString()
    )

    fun getPersistedTreeUri(context: Context): Uri? {
        return try {
            val prefs = PreferenceManager.getDefaultSharedPreferences(context)
            val raw = prefs.getString(PREF_KEY_RECORDING_SAF_TREE_URI, null)?.trim()
            if (raw.isNullOrEmpty()) null else Uri.parse(raw)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed reading persisted SAF tree URI", t)
            null
        }
    }

    fun savePersistedTreeUri(context: Context, treeUri: Uri) {
        try {
            PreferenceManager.getDefaultSharedPreferences(context)
                .edit()
                .putString(PREF_KEY_RECORDING_SAF_TREE_URI, treeUri.toString())
                .apply()
        } catch (t: Throwable) {
            Log.w(TAG, "Failed saving persisted SAF tree URI", t)
        }
    }

    fun hasValidSafTreePermission(context: Context): Boolean {
        val treeUri = getPersistedTreeUri(context) ?: return false
        return try {
            val persisted = context.contentResolver.persistedUriPermissions
            if (!hasPersistedReadWriteGrant(persisted, treeUri)) {
                return false
            }
            val treeDoc = DocumentFile.fromTreeUri(context, treeUri)
            treeDoc != null && treeDoc.exists() && treeDoc.isDirectory && treeDoc.canWrite()
        } catch (t: Throwable) {
            Log.w(TAG, "Failed verifying SAF tree permission for $treeUri", t)
            false
        }
    }

    fun persistTreeUriPermission(context: Context, treeUri: Uri): Boolean {
        return try {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
            val treeDoc = DocumentFile.fromTreeUri(context, treeUri)
            if (treeDoc == null || !treeDoc.exists() || !treeDoc.isDirectory || !treeDoc.canWrite()) {
                Log.w(TAG, "Selected SAF folder is not writable: $treeUri")
                return false
            }
            savePersistedTreeUri(context, treeUri)
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Failed taking persistable URI permission for $treeUri", t)
            false
        }
    }

    fun buildOpenDocumentTreeIntent(): Intent {
        return Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
            )
            try {
                val initialMusicUri = DocumentsContract.buildDocumentUri(
                    EXTERNAL_STORAGE_AUTHORITY,
                    PRIMARY_MUSIC_DOCUMENT_ID
                )
                putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialMusicUri)
            } catch (t: Throwable) {
                Log.d(TAG, "Unable to attach EXTRA_INITIAL_URI hint", t)
            }
        }
    }

    fun createSafRecordingFile(
        context: Context,
        stationName: String,
        finalFileName: String,
        mimeType: String,
        explicitTreeUri: Uri? = null
    ): Uri? {
        val treeUri = if (explicitTreeUri != null) {
            explicitTreeUri
        } else {
            if (!hasValidSafTreePermission(context)) return null
            getPersistedTreeUri(context) ?: return null
        }

        return try {
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
            if (rootDoc == null || !rootDoc.exists() || !rootDoc.isDirectory || !rootDoc.canWrite()) {
                Log.w(TAG, "SAF root folder is unavailable or read-only: $treeUri")
                return null
            }

            val sanitizedStation = sanitizeFolderName(stationName)
            val appDir = findOrCreateSubDirectory(rootDoc, ROOT_FOLDER_NAME) ?: rootDoc
            val targetDir = findOrCreateSubDirectory(appDir, sanitizedStation) ?: appDir

            val created = targetDir.createFile(mimeType, finalFileName)
                ?: targetDir.createFile("application/octet-stream", finalFileName)
            if (created == null) {
                Log.e(TAG, "DocumentFile.createFile returned null for $finalFileName in ${targetDir.uri}")
            }
            created?.uri
        } catch (t: Throwable) {
            Log.e(TAG, "Error creating SAF recording file $finalFileName", t)
            null
        }
    }

    private fun findOrCreateSubDirectory(parent: DocumentFile, name: String): DocumentFile? {
        return try {
            parent.findFile(name)?.takeIf { it.isDirectory && it.canWrite() }
                ?: parent.createDirectory(name)?.takeIf { it.isDirectory && it.canWrite() }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed finding/creating SAF subdirectory '$name'", t)
            null
        }
    }

    fun createAppFallbackRecordingFile(
        context: Context,
        stationName: String,
        finalFileName: String
    ): File? {
        return try {
            val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC)
                ?: File(context.filesDir, "recordings")
            val sanitizedStation = sanitizeFolderName(stationName)
            val targetDir = File(baseDir, "$ROOT_FOLDER_NAME/$sanitizedStation")
            if (!targetDir.exists() && !targetDir.mkdirs()) {
                Log.w(TAG, "Failed creating fallback recording directory: ${targetDir.absolutePath}")
            }
            resolveUniqueFile(targetDir, finalFileName)
        } catch (t: Throwable) {
            Log.e(TAG, "Error creating app-private fallback recording file $finalFileName", t)
            null
        }
    }

    internal fun resolveUniqueFile(directory: File, fileName: String): File {
        var candidate = File(directory, fileName)
        if (!candidate.exists()) return candidate
        val dotIndex = fileName.lastIndexOf('.')
        val stem = if (dotIndex > 0) fileName.substring(0, dotIndex) else fileName
        val ext = if (dotIndex > 0) fileName.substring(dotIndex) else ""
        var index = 1
        while (candidate.exists() && index < 1000) {
            candidate = File(directory, "${stem}_$index$ext")
            index++
        }
        return candidate
    }

    fun resolveLocalFile(uriStr: String): File? {
        val trimmed = uriStr.trim()
        if (trimmed.isEmpty()) return null
        return when {
            trimmed.startsWith("file://", ignoreCase = true) -> {
                val path = try {
                    java.net.URI(trimmed).path
                } catch (_: Throwable) {
                    Uri.parse(trimmed)?.path
                }?.takeIf { it.isNotBlank() }
                    ?: trimmed.removePrefix("file://").takeIf { it.startsWith("/") }
                if (path.isNullOrBlank()) null else File(path)
            }
            trimmed.startsWith("/") -> File(trimmed)
            else -> null
        }
    }

    fun isLocalFileUri(uriStr: String): Boolean = resolveLocalFile(uriStr) != null

    fun isRecordingAccessible(context: Context, fileUriStr: String): Boolean {
        val localFile = resolveLocalFile(fileUriStr)
        if (localFile != null) {
            return localFile.exists() && localFile.isFile && localFile.length() > 0L
        }
        return try {
            val uri = Uri.parse(fileUriStr)
            context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
        } catch (_: FileNotFoundException) {
            false
        } catch (se: SecurityException) {
            // Do not purge a user's DB entry if SAF tree permission was temporarily revoked;
            // only treat as missing when DocumentFile explicitly reports non-existence.
            Log.w(TAG, "Permission check failed for $fileUriStr: ${se.message}")
            try {
                val uri = Uri.parse(fileUriStr)
                if (DocumentsContract.isDocumentUri(context, uri)) {
                    DocumentFile.fromSingleUri(context, uri)?.exists() ?: true
                } else {
                    true
                }
            } catch (_: Throwable) {
                true
            }
        } catch (t: Throwable) {
            Log.d(TAG, "Recording file check returned false for $fileUriStr: ${t.message}")
            false
        }
    }

    fun deleteRecordingFile(context: Context, fileUriStr: String): Boolean {
        val localFile = resolveLocalFile(fileUriStr)
        if (localFile != null) {
            return try {
                !localFile.exists() || localFile.delete()
            } catch (t: Throwable) {
                Log.w(TAG, "Failed deleting local recording file ${localFile.absolutePath}", t)
                false
            }
        }
        val uri = Uri.parse(fileUriStr)
        return try {
            if (DocumentsContract.isDocumentUri(context, uri)) {
                DocumentFile.fromSingleUri(context, uri)?.delete() == true ||
                    DocumentsContract.deleteDocument(context.contentResolver, uri)
            } else {
                context.contentResolver.delete(uri, null, null) > 0
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed deleting recording URI $fileUriStr", t)
            false
        }
    }

    fun deleteSafDocumentQuietly(context: Context, uri: Uri) {
        try {
            if (DocumentFile.fromSingleUri(context, uri)?.delete() != true) {
                if (DocumentsContract.isDocumentUri(context, uri)) {
                    DocumentsContract.deleteDocument(context.contentResolver, uri)
                } else {
                    context.contentResolver.delete(uri, null, null)
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed cleaning up orphaned SAF document $uri", t)
        }
    }

    fun resolveDisplayFileName(
        context: Context,
        sourceUriStr: String,
        stationName: String,
        timestampMs: Long,
        formatExtension: String
    ): String {
        val localFile = resolveLocalFile(sourceUriStr)
        if (localFile != null && localFile.name.isNotBlank()) {
            return localFile.name
        }
        try {
            val uri = Uri.parse(sourceUriStr)
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val queried = if (idx >= 0) cursor.getString(idx) else null
                    if (!queried.isNullOrBlank()) return queried
                }
            }
        } catch (t: Throwable) {
            Log.d(TAG, "Could not query display name for $sourceUriStr: ${t.message}")
        }
        val ext = formatExtension.trim().lowercase(Locale.ROOT).removePrefix(".").ifEmpty { "mp3" }
        val timeStr = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(timestampMs))
        return "${sanitizeFolderName(stationName)}_$timeStr.$ext"
    }

    fun exportRecordingToSafTree(
        context: Context,
        sourceUriStr: String,
        stationName: String,
        timestampMs: Long,
        formatExtension: String,
        treeUri: Uri
    ): Uri? {
        val fileName = resolveDisplayFileName(
            context = context,
            sourceUriStr = sourceUriStr,
            stationName = stationName,
            timestampMs = timestampMs,
            formatExtension = formatExtension
        )
        val mimeType = resolveMimeTypeForExtension(formatExtension)
        val destUri = createSafRecordingFile(
            context = context,
            stationName = stationName,
            finalFileName = fileName,
            mimeType = mimeType,
            explicitTreeUri = treeUri
        ) ?: return null

        return try {
            val localSource = resolveLocalFile(sourceUriStr)
            val inputStream = if (localSource != null) {
                FileInputStream(localSource)
            } else {
                context.contentResolver.openInputStream(Uri.parse(sourceUriStr))
            }
            if (inputStream == null) {
                Log.e(TAG, "Unable to open source recording stream for export: $sourceUriStr")
                deleteSafDocumentQuietly(context, destUri)
                return null
            }

            var copiedBytes = 0L
            inputStream.use { rawIn ->
                val rawOut = context.contentResolver.openOutputStream(destUri)
                if (rawOut == null) {
                    Log.e(TAG, "openOutputStream returned null for SAF export destination $destUri")
                    deleteSafDocumentQuietly(context, destUri)
                    return null
                }
                rawOut.use { outStream ->
                    BufferedInputStream(rawIn, 64 * 1024).use { bis ->
                        BufferedOutputStream(outStream, 64 * 1024).use { bos ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val read = bis.read(buf)
                                if (read <= 0) break
                                bos.write(buf, 0, read)
                                copiedBytes += read
                            }
                            bos.flush()
                        }
                    }
                }
            }

            if (copiedBytes <= 0L) {
                Log.w(TAG, "Exported recording had 0 bytes; removing empty destination $destUri")
                deleteSafDocumentQuietly(context, destUri)
                return null
            }
            destUri
        } catch (t: Throwable) {
            Log.e(TAG, "Failed exporting recording $sourceUriStr to $destUri", t)
            deleteSafDocumentQuietly(context, destUri)
            null
        }
    }
}

@Stable
class RecordingStorageGate(
    private val dispatch: (() -> Unit) -> Unit
) {
    /**
     * On API 29+, executes [action] immediately.
     * On API 26-28, checks for a valid persisted SAF folder permission first and launches
     * `ACTION_OPEN_DOCUMENT_TREE` if missing/revoked. If cancelled or picker is unavailable,
     * shows a clear notice and still executes [action] so recording proceeds via app-private fallback.
     */
    fun runWithStorage(action: () -> Unit) {
        dispatch(action)
    }
}

@Composable
fun rememberRecordingStorageGate(): RecordingStorageGate {
    val context = LocalContext.current
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val treePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val actionToRun = pendingAction
        pendingAction = null
        val treeUri = if (result.resultCode == Activity.RESULT_OK) result.data?.data else null
        if (treeUri != null && RecordingStorageHelper.persistTreeUriPermission(context, treeUri)) {
            actionToRun?.invoke()
        } else {
            showAppToast(context, R.string.recording_saf_cancelled_fallback)
            actionToRun?.invoke()
        }
    }

    return remember(context, treePickerLauncher) {
        RecordingStorageGate { action ->
            if (!RecordingStorageHelper.requiresSafFolder() ||
                RecordingStorageHelper.hasValidSafTreePermission(context)
            ) {
                action()
            } else {
                pendingAction = action
                try {
                    treePickerLauncher.launch(RecordingStorageHelper.buildOpenDocumentTreeIntent())
                } catch (e: ActivityNotFoundException) {
                    Log.w("RecordingStorageGate", "ACTION_OPEN_DOCUMENT_TREE not available on device", e)
                    pendingAction = null
                    showAppToast(context, R.string.recording_saf_picker_unavailable)
                    action()
                } catch (t: Throwable) {
                    Log.w("RecordingStorageGate", "Failed launching folder picker", t)
                    pendingAction = null
                    showAppToast(context, R.string.recording_saf_picker_unavailable)
                    action()
                }
            }
        }
    }
}
