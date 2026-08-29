package dev.uncanny.capture

import dev.uncanny.CoreBridge

/**
 * One 30 s epoch of audio reduced to the only data that leaves the audio path.
 * Mirrors `uncanny::EpochFeatures`; raw audio is never stored or uploaded.
 */
data class EpochFeatures(
    val rateBpm: Double,
    val confidence: Double,
    val variability: Double,
    val envelopeEntropy: Double,
    val ambientDbfs: Double,
    val movementEnergy: Double,
    val snoreDensity: Double,
    val snore: Boolean,
    val disturbance: Boolean,
) {
    companion object {
        fun fromNative(values: DoubleArray): EpochFeatures =
            EpochFeatures(
                rateBpm = values[0],
                confidence = values[1],
                variability = values[2],
                envelopeEntropy = values[3],
                ambientDbfs = values[4],
                movementEnergy = values[5],
                snoreDensity = values[6],
                snore = values[7] != 0.0,
                disturbance = values[8] != 0.0,
            )
    }
}

/**
 * The streaming half of the C++ extractor: pushes PCM and reports how many
 * samples were consumed before an epoch completed, or -1 for none.
 */
internal interface RawExtractor : AutoCloseable {
    fun push(
        samples: ShortArray,
        offset: Int,
        count: Int,
        out: DoubleArray,
    ): Int

    fun reset()
}

internal class JniExtractor : RawExtractor {
    private var handle: Long = CoreBridge.nativeCreateExtractor()

    init {
        check(handle != 0L) { "could not allocate the native feature extractor" }
    }

    override fun push(
        samples: ShortArray,
        offset: Int,
        count: Int,
        out: DoubleArray,
    ): Int = CoreBridge.nativePush(handle, samples, offset, count, out)

    override fun reset() = CoreBridge.nativeResetExtractor(handle)

    override fun close() {
        if (handle != 0L) {
            CoreBridge.nativeDestroyExtractor(handle)
            handle = 0L
        }
    }
}

/**
 * Feeds captured PCM into the native extractor and emits one [EpochFeatures]
 * per completed epoch. Allocation-free per read: the only buffer is reused.
 */
class FeatureExtractor internal constructor(
    private val raw: RawExtractor,
    featureCount: Int,
) : AutoCloseable {
    constructor() : this(JniExtractor(), CoreBridge.featureCount())

    private val values = DoubleArray(featureCount)

    /**
     * A read from `AudioRecord` can straddle an epoch boundary, so keep pushing
     * the remainder until the native side reports no further epoch.
     */
    fun push(
        samples: ShortArray,
        count: Int,
        onEpoch: (EpochFeatures) -> Unit,
    ) {
        var offset = 0
        while (offset < count) {
            val consumed = raw.push(samples, offset, count - offset, values)
            if (consumed <= 0) return
            offset += consumed
            onEpoch(EpochFeatures.fromNative(values))
        }
    }

    fun reset() = raw.reset()

    override fun close() = raw.close()
}
