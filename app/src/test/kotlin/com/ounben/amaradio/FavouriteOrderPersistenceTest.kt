package com.ounben.amaradio

import com.ounben.amaradio.database.toDataStation
import com.ounben.amaradio.database.user.FavoriteEntity
import com.ounben.amaradio.favorites.FavoritePlaylistM3U
import com.ounben.amaradio.station.DataRadioStation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.StringReader
import java.io.StringWriter
import java.util.Date
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.milliseconds

class FavouriteOrderPersistenceTest {

    private fun station(uuid: String, name: String = "Station $uuid"): DataRadioStation =
        DataRadioStation(
            StationUuid = uuid,
            Name = name,
            StreamUrl = "https://example.com/$uuid"
        )

    private fun entity(uuid: String, order: Int, addedAtMillis: Long): FavoriteEntity =
        FavoriteEntity(
            StationUuid = uuid,
            Name = "Station $uuid",
            Url = "https://example.com/$uuid",
            Favicon = "",
            Country = "",
            CountryCode = "",
            Tags = "",
            Language = "",
            Codec = "MP3",
            Bitrate = 128,
            addedAt = Date(addedAtMillis),
            displayOrder = order
        )

    @Test
    fun `SerializedOrderPersister serializes writes, conflates intermediates, and persists final order`() = runBlocking {
        val testScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        try {
            val firstStarted = CompletableDeferred<Unit>()
            val allowFirstFinish = CompletableDeferred<Unit>()
            val activeConcurrent = AtomicInteger(0)
            val maxConcurrent = AtomicInteger(0)
            val persisted = CopyOnWriteArrayList<List<String>>()

            val persister = SerializedOrderPersister<List<String>>(
                scope = testScope,
                dispatcher = Dispatchers.IO
            ) { snapshot ->
                val nowActive = activeConcurrent.incrementAndGet()
                maxConcurrent.accumulateAndGet(nowActive, ::maxOf)
                try {
                    if (snapshot == listOf("A", "B", "C")) {
                        firstStarted.complete(Unit)
                        allowFirstFinish.await()
                    } else {
                        delay(10.milliseconds)
                    }
                    persisted.add(snapshot)
                } finally {
                    activeConcurrent.decrementAndGet()
                }
            }

            // First write starts and blocks inside persist()
            persister.submit(listOf("A", "B", "C"))
            firstStarted.await()

            // Rapid intermediate drag updates arrive while first write is still in progress
            persister.submit(listOf("B", "A", "C"))
            persister.submit(listOf("B", "C", "A"))
            persister.submit(listOf("C", "B", "A"))

            // Release the first write and await idle
            allowFirstFinish.complete(Unit)
            persister.awaitIdle()

            assertEquals(1, maxConcurrent.get(), "Writes must never execute concurrently")
            assertEquals(listOf("C", "B", "A"), persisted.last(), "Final persisted order must be the latest snapshot")
            assertTrue(
                persisted.size <= 2,
                "Intermediate snapshots should be conflated while first write is active (got ${persisted.size})"
            )
        } finally {
            testScope.cancel()
        }
    }

    @Test
    fun `SerializedOrderPersister recovers after an exception and persists subsequent snapshots`() = runBlocking {
        val testScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        try {
            val errors = CopyOnWriteArrayList<Throwable>()
            val persisted = CopyOnWriteArrayList<List<String>>()
            val shouldFail = AtomicInteger(1)

            val persister = SerializedOrderPersister<List<String>>(
                scope = testScope,
                dispatcher = Dispatchers.IO,
                onError = { errors.add(it) }
            ) { snapshot ->
                if (shouldFail.getAndSet(0) == 1) {
                    throw IllegalStateException("Simulated transient DB error")
                }
                persisted.add(snapshot)
            }

            persister.submit(listOf("A", "B"))
            persister.awaitIdle()
            assertEquals(1, errors.size)
            assertTrue(persisted.isEmpty())

            persister.submit(listOf("B", "A"))
            persister.awaitIdle()
            assertEquals(listOf(listOf("B", "A")), persisted.toList())
        } finally {
            testScope.cancel()
        }
    }

    @Test
    fun `buildReorderedFavoriteEntities preserves addedAt, deduplicates, and preserves omitted favorites`() {
        val existing = listOf(
            entity("s1", order = 0, addedAtMillis = 1_000L),
            entity("s2", order = 1, addedAtMillis = 2_000L),
            entity("s3", order = 2, addedAtMillis = 3_000L),
            entity("s4", order = 3, addedAtMillis = 4_000L)
        )

        // Simulate a partial/filtered reorder (missing s2) plus a duplicate s3 and a new s5
        val reordered = buildReorderedFavoriteEntities(
            orderedStations = listOf(station("s3"), station("s1"), station("s3"), station("s5")),
            existingEntities = existing,
            fallbackAddedAt = Date(9_999L)
        )

        assertEquals(listOf("s3", "s1", "s5", "s2", "s4"), reordered.map { it.StationUuid })
        assertEquals(listOf(0, 1, 2, 3, 4), reordered.map { it.displayOrder })
        assertEquals(Date(3_000L), reordered[0].addedAt)
        assertEquals(Date(1_000L), reordered[1].addedAt)
        assertEquals(Date(9_999L), reordered[2].addedAt)
        assertEquals(Date(2_000L), reordered[3].addedAt)
        assertEquals(Date(4_000L), reordered[4].addedAt)
    }

    @Test
    fun `mergeOptimisticStationOrder keeps reordered order and preserves remaining items`() {
        val current = listOf(station("s1"), station("s2"), station("s3"), station("s4"))
        val merged = mergeOptimisticStationOrder(
            orderedStations = listOf(station("s3"), station("s1")),
            currentStations = current
        )
        assertEquals(listOf("s3", "s1", "s2", "s4"), merged.map { it.StationUuid })
    }

    @Test
    fun `reordered favorites sorted by displayOrder export in exact sorted order to M3U`() {
        val existing = listOf(
            entity("s1", order = 0, addedAtMillis = 100L),
            entity("s2", order = 1, addedAtMillis = 200L),
            entity("s3", order = 2, addedAtMillis = 300L)
        )
        val reorderedEntities = buildReorderedFavoriteEntities(
            orderedStations = listOf(station("s3", "Third"), station("s1", "First"), station("s2", "Second")),
            existingEntities = existing
        )
        // Simulate Room ORDER BY displayOrder ASC, addedAt ASC
        val dbOrderedStations = reorderedEntities
            .sortedWith(compareBy<FavoriteEntity> { it.displayOrder }.thenBy { it.addedAt })
            .map { it.toDataStation() }

        val writer = StringWriter()
        FavoritePlaylistM3U.writeM3U(writer = writer, stations = dbOrderedStations)
        val parsed = FavoritePlaylistM3U.parseM3U(StringReader(writer.toString()))

        assertEquals(listOf("s3", "s1", "s2"), parsed.entries.map { it.uuid })
        assertEquals(listOf("Third", "First", "Second"), parsed.entries.map { it.title })
    }
}
