package dev.uncanny.capture

import dev.uncanny.data.EpochEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class EpochBatcherTest {
    private val flushes = mutableListOf<List<EpochEntity>>()
    private val batcher = EpochBatcher(flushIntervalMillis = 60_000L) { flushes += it }

    @Test
    fun flushesTheFirstEpochImmediately() {
        batcher.add(epoch(0), nowMillis = 1_000L)

        assertEquals(1, flushes.size)
    }

    @Test
    fun holdsEpochsUntilTheIntervalElapses() {
        batcher.add(epoch(0), nowMillis = 0L)
        batcher.add(epoch(1), nowMillis = 30_000L)
        batcher.add(epoch(2), nowMillis = 59_999L)

        assertEquals(1, flushes.size)
        assertEquals(2, batcher.pendingCount)
    }

    @Test
    fun flushesEveryMinuteAsABatch() {
        batcher.add(epoch(0), nowMillis = 0L)
        batcher.add(epoch(1), nowMillis = 30_000L)
        batcher.add(epoch(2), nowMillis = 60_000L)

        assertEquals(2, flushes.size)
        assertEquals(listOf(1L, 2L), flushes[1].map { it.startedAt })
        assertEquals(0, batcher.pendingCount)
    }

    @Test
    fun explicitFlushLosesNothingOnStop() {
        batcher.add(epoch(0), nowMillis = 0L)
        batcher.add(epoch(1), nowMillis = 10_000L)
        batcher.flush(nowMillis = 11_000L)

        assertEquals(2, flushes.size)
        assertEquals(0, batcher.pendingCount)
    }

    @Test
    fun flushOnEmptyBufferDoesNotHitTheDatabase() {
        batcher.flush(nowMillis = 0L)

        assertEquals(0, flushes.size)
    }

    private fun epoch(startedAt: Long) =
        EpochEntity(
            sessionId = 1,
            startedAt = startedAt,
            rateBpm = 14.0,
            confidence = 0.8,
            variability = 0.1,
            envelopeEntropy = 0.5,
            ambientDbfs = -50.0,
            movementEnergy = 0.01,
            motionEnergy = 0.02,
            snoreDensity = 0.0,
            snore = false,
            disturbance = false,
        )
}
