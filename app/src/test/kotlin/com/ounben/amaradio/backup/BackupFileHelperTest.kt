package com.ounben.amaradio.backup

import android.content.ActivityNotFoundException
import com.ounben.amaradio.database.user.FavoriteListEntity
import com.ounben.amaradio.station.DataRadioStation
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupFileHelperTest {

    private val json = Json { encodeDefaults = true }

    private fun createZipBytes(entries: Map<String, ByteArray>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            entries.forEach { (name, content) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(content)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    @Test
    fun `dispatchOpenWithFallback launches primary when ACTION_OPEN_DOCUMENT resolves`() {
        var primaryLaunched = false
        var fallbackLaunched = false

        val ok = BackupFileHelper.dispatchOpenWithFallback(
            canResolveOpenDocument = { true },
            canResolveGetContent = { true },
            launchPrimary = { primaryLaunched = true },
            launchFallback = { fallbackLaunched = true }
        )

        assertTrue(ok)
        assertTrue(primaryLaunched)
        assertFalse(fallbackLaunched)
    }

    @Test
    fun `dispatchOpenWithFallback falls back to ACTION_GET_CONTENT when documentsui is missing`() {
        var primaryLaunched = false
        var fallbackLaunched = false

        val ok = BackupFileHelper.dispatchOpenWithFallback(
            canResolveOpenDocument = { false },
            canResolveGetContent = { true },
            launchPrimary = { primaryLaunched = true },
            launchFallback = { fallbackLaunched = true }
        )

        assertTrue(ok)
        assertFalse(primaryLaunched)
        assertTrue(fallbackLaunched)
    }

    @Test
    fun `dispatchOpenWithFallback falls back when ACTION_OPEN_DOCUMENT throws ActivityNotFoundException`() {
        var fallbackLaunched = false

        val ok = BackupFileHelper.dispatchOpenWithFallback(
            canResolveOpenDocument = { true },
            canResolveGetContent = { true },
            launchPrimary = { throw ActivityNotFoundException("documentsui disabled") },
            launchFallback = { fallbackLaunched = true }
        )

        assertTrue(ok)
        assertTrue(fallbackLaunched)
    }

    @Test
    fun `dispatchOpenWithFallback returns false when neither picker resolves`() {
        var fallbackLaunched = false

        val ok = BackupFileHelper.dispatchOpenWithFallback(
            canResolveOpenDocument = { false },
            canResolveGetContent = { false },
            launchPrimary = {},
            launchFallback = { fallbackLaunched = true }
        )

        assertFalse(ok)
        assertFalse(fallbackLaunched)
    }

    @Test
    fun `inspectBackup parses valid backup zip containing backup json`() = runBlocking {
        val data = BackupData(
            version = 4,
            favorites = listOf(DataRadioStation(Name = "Station A", StationUuid = "u1")),
            customStations = listOf(DataRadioStation(Name = "Custom 1", StationUuid = "c1")),
            favoriteLists = listOf(FavoriteListEntity(id = "l1", name = "Roadtrip", displayOrder = 0)),
            settings = mapOf("theme_name" to "dark")
        )
        val zipBytes = createZipBytes(
            mapOf(
                "backup.json" to json.encodeToString(data).toByteArray(Charsets.UTF_8),
                "icons/u1.jpg" to byteArrayOf(1, 2, 3)
            )
        )

        val inspection = BackupManager.inspectBackup(ByteArrayInputStream(zipBytes))

        assertNotNull(inspection)
        assertEquals(4, inspection?.version)
        assertEquals(1, inspection?.favoritesCount)
        assertEquals(1, inspection?.customStationsCount)
        assertEquals(1, inspection?.favoriteListsCount)
        assertEquals(1, inspection?.settingsCount)
    }

    @Test
    fun `inspectBackup rejects zip without backup json`() = runBlocking {
        val zipBytes = createZipBytes(
            mapOf("readme.txt" to "not a backup".toByteArray(Charsets.UTF_8))
        )

        val inspection = BackupManager.inspectBackup(ByteArrayInputStream(zipBytes))

        assertNull(inspection)
    }

    @Test
    fun `inspectBackup rejects zip with malformed backup json`() = runBlocking {
        val zipBytes = createZipBytes(
            mapOf("backup.json" to "{not valid json".toByteArray(Charsets.UTF_8))
        )

        val inspection = BackupManager.inspectBackup(ByteArrayInputStream(zipBytes))

        assertNull(inspection)
    }

    @Test
    fun `inspectBackup rejects non-zip content`() = runBlocking {
        val m3uBytes = "#EXTM3U\n#EXTINF:-1,Radio\nhttps://example.com/stream.mp3\n".toByteArray(Charsets.UTF_8)

        val inspection = BackupManager.inspectBackup(ByteArrayInputStream(m3uBytes))

        assertNull(inspection)
    }

    @Test
    fun `hasZipMagicHeader detects zip vs playlist stream`() {
        val zipBytes = createZipBytes(mapOf("a.txt" to byteArrayOf(42)))
        assertTrue(BackupFileHelper.hasZipMagicHeader(ByteArrayInputStream(zipBytes)))

        val playlistBytes = "#EXTM3U\nhttps://example.com/stream\n".toByteArray(Charsets.UTF_8)
        assertFalse(BackupFileHelper.hasZipMagicHeader(ByteArrayInputStream(playlistBytes)))

        assertFalse(BackupFileHelper.hasZipMagicHeader(ByteArrayInputStream(byteArrayOf(0x50, 0x4B))))
    }

    @Test
    fun `isLikelyZipBackup and isLikelyPlaylist classify mime types and filenames`() {
        assertTrue(BackupFileHelper.isLikelyZipBackup("application/zip", null, null))
        assertTrue(BackupFileHelper.isLikelyZipBackup("application/x-zip-compressed", null, null))
        assertTrue(BackupFileHelper.isLikelyZipBackup("*/*", "AMARadio_Backup_20261217.ZIP", null))
        assertFalse(BackupFileHelper.isLikelyZipBackup("audio/x-mpegurl", "favorites.m3u", null))

        assertTrue(BackupFileHelper.isLikelyPlaylist("audio/x-mpegurl", null, null))
        assertTrue(BackupFileHelper.isLikelyPlaylist("application/octet-stream", "radio.pls", null))
        assertFalse(BackupFileHelper.isLikelyPlaylist("application/zip", "backup.zip", null))
    }

    @Test
    fun `sanitizeExportFileName strips path separators and unsafe characters`() {
        assertEquals(
            "AMARadio_Backup_20261217.zip",
            BackupFileHelper.sanitizeExportFileName("../dir/AMARadio_Backup_20261217.zip")
        )
        assertEquals(
            "my_list_.m3u",
            BackupFileHelper.sanitizeExportFileName("my:list?.m3u")
        )
    }
}
