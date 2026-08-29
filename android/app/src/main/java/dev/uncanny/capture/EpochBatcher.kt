package dev.uncanny.capture

import dev.uncanny.data.EpochEntity

/**
 * Buffers epoch rows and hands them over at most once a minute, so an eight
 * hour night is ~480 transactions instead of ~960 and the disk stays idle
 * between them.
 */
class EpochBatcher(
    private val flushIntervalMillis: Long = 60_000L,
    private val sink: (List<EpochEntity>) -> Unit,
) {
    private val pending = mutableListOf<EpochEntity>()
    private var lastFlushAt: Long? = null

    val pendingCount: Int get() = pending.size

    fun add(
        epoch: EpochEntity,
        nowMillis: Long,
    ) {
        pending += epoch
        val since = lastFlushAt
        if (since == null || nowMillis - since >= flushIntervalMillis) {
            flush(nowMillis)
        }
    }

    /** Hands over whatever is buffered; called on every stop and shutdown. */
    fun flush(nowMillis: Long) {
        lastFlushAt = nowMillis
        if (pending.isEmpty()) return
        val batch = pending.toList()
        pending.clear()
        sink(batch)
    }
}
