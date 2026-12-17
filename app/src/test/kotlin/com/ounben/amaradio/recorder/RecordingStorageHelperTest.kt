package com.ounben.amaradio.recorder

import com.ounben.amaradio.recorder.RecordingStorageHelper.PersistedGrant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class RecordingStorageHelperTest {

    @Test
    fun `requiresSafFolder is true on API 26 to 28 and false on API 29+`() {
        assertTrue(RecordingStorageHelper.requiresSafFolder(sdkInt = 26))
        assertTrue(RecordingStorageHelper.requiresSafFolder(sdkInt = 27))
        assertTrue(RecordingStorageHelper.requiresSafFolder(sdkInt = 28))

        assertFalse(RecordingStorageHelper.requiresSafFolder(sdkInt = 29))
        assertFalse(RecordingStorageHelper.requiresSafFolder(sdkInt = 30))
        assertFalse(RecordingStorageHelper.requiresSafFolder(sdkInt = 34))
        assertFalse(RecordingStorageHelper.requiresSafFolder(sdkInt = 37))
    }

    @Test
    fun `hasPersistedReadWriteGrant requires exact URI with both read and write permissions`() {
        val treeUri = "content://com.android.externalstorage.documents/tree/primary%3AMusic"
        val otherUri = "content://com.android.externalstorage.documents/tree/primary%3ADownload"

        assertTrue(
            RecordingStorageHelper.hasPersistedReadWriteGrant(
                grants = listOf(PersistedGrant(treeUri, isReadPermission = true, isWritePermission = true)),
                targetUriString = treeUri
            )
        )
        assertFalse(
            RecordingStorageHelper.hasPersistedReadWriteGrant(
                grants = listOf(PersistedGrant(treeUri, isReadPermission = true, isWritePermission = false)),
                targetUriString = treeUri
            )
        )
        assertFalse(
            RecordingStorageHelper.hasPersistedReadWriteGrant(
                grants = listOf(PersistedGrant(treeUri, isReadPermission = false, isWritePermission = true)),
                targetUriString = treeUri
            )
        )
        assertFalse(
            RecordingStorageHelper.hasPersistedReadWriteGrant(
                grants = listOf(PersistedGrant(otherUri, isReadPermission = true, isWritePermission = true)),
                targetUriString = treeUri
            )
        )
        assertFalse(
            RecordingStorageHelper.hasPersistedReadWriteGrant(
                grants = emptyList(),
                targetUriString = treeUri
            )
        )
        assertFalse(
            RecordingStorageHelper.hasPersistedReadWriteGrant(
                grants = listOf(PersistedGrant(treeUri, isReadPermission = true, isWritePermission = true)),
                targetUriString = "   "
            )
        )
    }

    @Test
    fun `sanitizeFolderName removes unsafe characters and falls back cleanly`() {
        assertEquals("SRF 3_FM", RecordingStorageHelper.sanitizeFolderName("SRF 3/FM"))
        assertEquals("FIP_Radio", RecordingStorageHelper.sanitizeFolderName("..FIP:Radio?!"))
        assertEquals("Radio_Station", RecordingStorageHelper.sanitizeFolderName("///..."))
        assertEquals("Radio_Station", RecordingStorageHelper.sanitizeFolderName("   "))
    }

    @Test
    fun `resolveMimeTypeForExtension maps known audio formats and defaults safely`() {
        assertEquals("audio/mpeg", RecordingStorageHelper.resolveMimeTypeForExtension("mp3"))
        assertEquals("audio/mpeg", RecordingStorageHelper.resolveMimeTypeForExtension(".MP3"))
        assertEquals("audio/mp4", RecordingStorageHelper.resolveMimeTypeForExtension("m4a"))
        assertEquals("audio/aac", RecordingStorageHelper.resolveMimeTypeForExtension("aac"))
        assertEquals("audio/ogg", RecordingStorageHelper.resolveMimeTypeForExtension("ogg"))
        assertEquals("audio/ogg", RecordingStorageHelper.resolveMimeTypeForExtension("oga"))
        assertEquals("audio/flac", RecordingStorageHelper.resolveMimeTypeForExtension("flac"))
        assertEquals("video/mp2t", RecordingStorageHelper.resolveMimeTypeForExtension("ts"))
        assertEquals("audio/*", RecordingStorageHelper.resolveMimeTypeForExtension("unknown"))
    }

    @Test
    fun `resolveLocalFile distinguishes file URIs and paths from content URIs`() {
        assertTrue(RecordingStorageHelper.isLocalFileUri("file:///storage/emulated/0/Android/data/test.mp3"))
        val fileUri = RecordingStorageHelper.resolveLocalFile("file:///storage/emulated/0/Android/data/My%20Station/test.mp3")
        assertNotNull(fileUri)
        assertEquals("test.mp3", fileUri?.name)

        assertTrue(RecordingStorageHelper.isLocalFileUri("/storage/emulated/0/Android/data/test.mp3"))
        val bare = RecordingStorageHelper.resolveLocalFile("/tmp/sample.m4a")
        assertNotNull(bare)
        assertEquals("sample.m4a", bare?.name)

        assertFalse(RecordingStorageHelper.isLocalFileUri("content://media/external/audio/media/42"))
        assertFalse(RecordingStorageHelper.isLocalFileUri("content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2Ftest.mp3"))
        assertNull(RecordingStorageHelper.resolveLocalFile(""))
    }

    @Test
    fun `resolveUniqueFile appends numeric suffix on collision`(@TempDir tempDir: File) {
        val first = RecordingStorageHelper.resolveUniqueFile(tempDir, "Station_20261217.mp3")
        assertEquals("Station_20261217.mp3", first.name)
        first.writeText("audio")

        val second = RecordingStorageHelper.resolveUniqueFile(tempDir, "Station_20261217.mp3")
        assertEquals("Station_20261217_1.mp3", second.name)
        second.writeText("audio")

        val third = RecordingStorageHelper.resolveUniqueFile(tempDir, "Station_20261217.mp3")
        assertEquals("Station_20261217_2.mp3", third.name)
    }
}
