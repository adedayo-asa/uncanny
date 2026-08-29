package dev.uncanny.capture

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Exercises the Kotlin side of the extractor loop with a fake native layer:
 * the JNI contract is "samples consumed, or -1", and the loop must keep pushing
 * the remainder so a read straddling an epoch boundary yields both epochs.
 */
class FeatureExtractorTest {
    private class FakeRaw(
        private val consumptions: List<Int>,
    ) : RawExtractor {
        var resets = 0
        var closed = false
        private var call = 0

        override fun push(
            samples: ShortArray,
            offset: Int,
            count: Int,
            out: DoubleArray,
        ): Int {
            val consumed = consumptions.getOrElse(call) { -1 }
            out[0] = (call + 1).toDouble()
            call += 1
            return consumed
        }

        override fun reset() {
            resets += 1
        }

        override fun close() {
            closed = true
        }
    }

    @Test
    fun emitsNothingWhenNoEpochCompletes() {
        val extractor = FeatureExtractor(FakeRaw(listOf(-1)), FEATURES)
        val epochs = mutableListOf<EpochFeatures>()

        extractor.push(ShortArray(100), 100) { epochs += it }

        assertEquals(emptyList<EpochFeatures>(), epochs)
    }

    @Test
    fun emitsTwoEpochsWhenAReadStraddlesTwoBoundaries() {
        val extractor = FeatureExtractor(FakeRaw(listOf(40, 30, -1)), FEATURES)
        val rates = mutableListOf<Double>()

        extractor.push(ShortArray(100), 100) { rates += it.rateBpm }

        assertEquals(listOf(1.0, 2.0), rates)
    }

    @Test
    fun stopsAtEndOfBufferWithoutAskingForMore() {
        val fake = FakeRaw(listOf(100))
        val extractor = FeatureExtractor(fake, FEATURES)
        var count = 0

        extractor.push(ShortArray(100), 100) { count += 1 }

        assertEquals(1, count)
    }

    @Test
    fun mapsNativeSlotsOntoFeatures() {
        val values = doubleArrayOf(14.0, 0.8, 0.3, 0.6, -42.0, 0.02, 0.4, 1.0, 0.0)

        val features = EpochFeatures.fromNative(values)

        assertEquals(14.0, features.rateBpm, 0.0)
        assertEquals(0.8, features.confidence, 0.0)
        assertEquals(0.3, features.variability, 0.0)
        assertEquals(0.6, features.envelopeEntropy, 0.0)
        assertEquals(-42.0, features.ambientDbfs, 0.0)
        assertEquals(0.02, features.movementEnergy, 0.0)
        assertEquals(0.4, features.snoreDensity, 0.0)
        assertEquals(true, features.snore)
        assertEquals(false, features.disturbance)
    }

    @Test
    fun closesTheNativeHandle() {
        val fake = FakeRaw(emptyList())
        FeatureExtractor(fake, FEATURES).use { it.reset() }

        assertEquals(1, fake.resets)
        assertEquals(true, fake.closed)
    }

    private companion object {
        const val FEATURES = 9
    }
}
