package com.ounben.amaradio.utils

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.net.toUri
import coil.imageLoader
import com.ounben.amaradio.Utils
import java.io.File
import java.io.FileOutputStream

class StationIconProvider : ContentProvider() {

    companion object {
        private const val TAG = "IconProvider"
        const val AUTHORITY = "com.ounben.amaradio.stationicons"

        fun getIconUri(
            uuid: String,
            name: String,
            remoteUrl: String? = null,
            allowRemoteIcons: Boolean = Utils.isLoadIconsEnabledCached()
        ): Uri {
            val builder = Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath(uuid)
                .appendQueryParameter("name", name)

            if (!allowRemoteIcons) {
                builder.appendQueryParameter("logos", "0")
            }

            val effectiveUrl = Utils.resolveEffectiveStationIconUrl(remoteUrl, allowRemoteIcons)
            if (effectiveUrl != null) {
                builder.appendQueryParameter("url", effectiveUrl)
                // Pass through timestamp if present to invalidate external caches (Android Auto)
                try {
                    val uri = effectiveUrl.toUri()
                    if (uri.isHierarchical) {
                        uri.getQueryParameter("t")?.let { builder.appendQueryParameter("t", it) }
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed to inspect remoteUrl query parameters for uuid=$uuid", t)
                }
            }

            return builder.build()
        }
    }

    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        return try {
            val rawSegment = uri.lastPathSegment
            if (rawSegment.isNullOrBlank() || rawSegment == "." || rawSegment == ".." || rawSegment.contains('/') || rawSegment.contains('\\')) {
                Log.w(TAG, "Rejected invalid station icon segment: $rawSegment")
                return null
            }
            val stationUuid = rawSegment
            val name = try {
                if (uri.isHierarchical) uri.getQueryParameter("name") ?: "Radio" else "Radio"
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to parse 'name' query parameter", t)
                "Radio"
            }
            val remoteUrl = try {
                if (uri.isHierarchical) uri.getQueryParameter("url") else null
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to parse 'url' query parameter", t)
                null
            }

            val ctx = context ?: return null
            val allowRemoteIcons = Utils.shouldLoadIcons(ctx)

            // 1. Check if remoteUrl is a local file path (custom user icon — always allowed)
            if (!remoteUrl.isNullOrBlank() && remoteUrl.startsWith("file:/")) {
                try {
                    val localPath = remoteUrl.toUri().path
                    if (!localPath.isNullOrBlank()) {
                        val localFile = File(localPath)
                        if (localFile.isFile && localFile.canRead()) {
                            return ParcelFileDescriptor.open(localFile, ParcelFileDescriptor.MODE_READ_ONLY)
                        }
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "Local file icon lookup failed for $stationUuid", t)
                }
            }

            if (allowRemoteIcons) {
                // 2. Suche im permanenten Ordner station_icons
                val iconDir = File(ctx.filesDir, "station_icons")
                val iconFile = File(iconDir, "$stationUuid.jpg")
                val dirCanonical = iconDir.canonicalPath
                val fileCanonical = iconFile.canonicalPath
                if (!fileCanonical.startsWith("$dirCanonical${File.separator}")) {
                    Log.w(TAG, "Rejected path traversal attempt for segment: $stationUuid")
                    return null
                }

                // Nur zurückgeben, wenn die Datei existiert und KEIN kleiner Platzhalter ist
                if (iconFile.exists() && iconFile.length() > 2048) { // Echte Bilder sind meist > 2KB
                    try {
                        return ParcelFileDescriptor.open(iconFile, ParcelFileDescriptor.MODE_READ_ONLY)
                    } catch (t: Throwable) {
                        Log.w(TAG, "Failed to open cached station icon for $stationUuid", t)
                    }
                }

                // 3. Fallback: Suche in Coils internem Cache (wo die App-Liste ihre Bilder speichert)
                if (!remoteUrl.isNullOrBlank() && remoteUrl != "null") {
                    try {
                        // Wir schauen direkt in den Coil Disk Cache. Das ist pfeilschnell und ohne Netzwerk.
                        val snapshot = ctx.imageLoader.diskCache?.get(remoteUrl)
                        snapshot?.use {
                            val coilFile = it.data.toFile()
                            if (coilFile.exists()) {
                                if (!iconDir.exists()) iconDir.mkdirs()
                                // Kopiere das echte Bild in unseren station_icons Ordner
                                coilFile.copyTo(iconFile, overwrite = true)
                                return ParcelFileDescriptor.open(iconFile, ParcelFileDescriptor.MODE_READ_ONLY)
                            }
                        }
                    } catch (t: Throwable) {
                        Log.e(TAG, "Coil cache lookup failed for $stationUuid", t)
                    }
                }
            }

            // 3. Letzter Ausweg: Platzhalter als RAM-Stream (KEINE Datei schreiben!)
            // So verhindern wir, dass wir den Pfad für spätere echte Bilder mit einem Platzhalter-File blockieren.
            openPipeHelper(uri, "image/jpeg", null, null) { output, _, _, _, _ ->
                var bitmap: Bitmap? = null
                try {
                    bitmap = StationPlaceholderUtils.createPlaceholderBitmap(name, stationUuid, size = 256)
                    FileOutputStream(output.fileDescriptor).use { out ->
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
                    }
                } catch (t: Throwable) {
                    Log.e(TAG, "Pipe transfer failed for $stationUuid", t)
                } finally {
                    try {
                        bitmap?.recycle()
                    } catch (t: Throwable) {
                        Log.w(TAG, "Failed to recycle placeholder bitmap for $stationUuid", t)
                    }
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "openFile failed for uri=$uri", t)
            null
        }
    }

    override fun query(uri: Uri, p1: Array<out String>?, p2: String?, p3: Array<out String>?, p4: String?): Cursor? = null
    override fun getType(uri: Uri): String = "image/jpeg"
    override fun insert(uri: Uri, p1: ContentValues?): Uri? = null
    override fun delete(uri: Uri, p1: String?, p2: Array<out String>?): Int = 0
    override fun update(uri: Uri, p1: ContentValues?, p2: String?, p3: Array<out String>?): Int = 0
}
