package com.ounben.amaradio.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TrackCoverStorageTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun maxHistoryItemsIs200() {
        assertEquals(200, TrackHistoryEntry.MAX_HISTORY_ITEMS_IN_TABLE)
    }

    @Test
    fun fileNameForUrl_isDeterministicAndUniquePerUrl() {
        val dir = File(tempFolder.root, TrackCoverStorage.DIR_NAME)
        val storage = TrackCoverStorage(dir)

        val a1 = storage.fileNameForUrl("https://example.com/cover1.jpg")
        val a2 = storage.fileNameForUrl("  https://example.com/cover1.jpg  ")
        val b = storage.fileNameForUrl("https://example.com/cover2.jpg")

        assertEquals(a1, a2)
        assertNotEquals(a1, b)
        assertTrue(a1.endsWith(".jpg"))
    }

    @Test
    fun findCachedFile_resolvesByRemoteUrlAndManagedFileUri() {
        val dir = File(tempFolder.root, TrackCoverStorage.DIR_NAME).apply { mkdirs() }
        val storage = TrackCoverStorage(dir)

        val remoteUrl = "https://is1-ssl.mzstatic.com/image/thumb/600x600bb.jpg"
        assertNull(storage.findCachedFile(remoteUrl))

        val file = File(dir, storage.fileNameForUrl(remoteUrl))
        file.writeBytes(byteArrayOf(1, 2, 3, 4))

        val byRemote = storage.findCachedFile(remoteUrl)
        assertNotNull(byRemote)
        assertEquals(file.name, byRemote?.name)

        val managedUri = storage.toFileUri(file)
        val byManaged = storage.findCachedFile(managedUri)
        assertNotNull(byManaged)
        assertEquals(file.name, byManaged?.name)
    }

    @Test
    fun pruneUnused_deletesOrphanedOldFilesAndKeepsReferencedAndFreshFiles() {
        val dir = File(tempFolder.root, TrackCoverStorage.DIR_NAME).apply { mkdirs() }
        val storage = TrackCoverStorage(dir)

        val keepFile = File(dir, "keep123.jpg").apply { writeBytes(byteArrayOf(1, 2)) }
        val orphanOld = File(dir, "orphan_old.jpg").apply { writeBytes(byteArrayOf(1, 2)) }
        val orphanFresh = File(dir, "orphan_fresh.jpg").apply { writeBytes(byteArrayOf(1, 2)) }

        val now = System.currentTimeMillis()
        keepFile.setLastModified(now - 120_000L)
        orphanOld.setLastModified(now - 120_000L)
        orphanFresh.setLastModified(now - 1_000L)

        val deleted = storage.pruneUnused(
            referencedArtUrls = listOf(
                storage.toFileUri(keepFile),
                "https://example.com/remote-only.jpg"
            ),
            minAgeMs = 30_000L,
            nowMs = now
        )

        assertEquals(1, deleted)
        assertTrue(keepFile.exists())
        assertFalse(orphanOld.exists())
        assertTrue(orphanFresh.exists())
    }

    @Test
    fun clearAll_deletesEveryCoverFile() {
        val dir = File(tempFolder.root, TrackCoverStorage.DIR_NAME).apply { mkdirs() }
        val storage = TrackCoverStorage(dir)

        val f1 = File(dir, "a.jpg").apply { writeBytes(byteArrayOf(1)) }
        val f2 = File(dir, "b.jpg").apply { writeBytes(byteArrayOf(2)) }

        val deleted = storage.clearAll()

        assertEquals(2, deleted)
        assertFalse(f1.exists())
        assertFalse(f2.exists())
    }
}
