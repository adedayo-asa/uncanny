package dev.uncanny.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MovementAccumulatorTest {
    private val accumulator = MovementAccumulator()

    @Test
    fun reportsNoDataBeforeTwoSamples() {
        assertEquals(NO_MOTION_DATA, accumulator.energy(), 0.0)

        accumulator.add(0f, 0f, 9.81f)

        assertEquals(NO_MOTION_DATA, accumulator.energy(), 0.0)
    }

    @Test
    fun stillPhoneHasNoEnergyRegardlessOfOrientation() {
        repeat(10) { accumulator.add(9.81f, 0f, 0f) }

        assertEquals(0.0, accumulator.energy(), 1e-3)
    }

    @Test
    fun turningOverShowsUpAsEnergy() {
        repeat(5) { accumulator.add(0f, 0f, 9.81f) }
        accumulator.add(0f, 0f, 14.0f)
        accumulator.add(0f, 0f, 4.0f)
        repeat(5) { accumulator.add(0f, 0f, 9.81f) }

        assertTrue("expected movement energy, got ${accumulator.energy()}", accumulator.energy() > 1.0)
    }

    @Test
    fun resetStartsTheNextEpochClean() {
        repeat(5) { accumulator.add(0f, 0f, 20f) }
        accumulator.reset()
        repeat(5) { accumulator.add(0f, 0f, 9.81f) }

        assertEquals(0.0, accumulator.energy(), 1e-3)
    }
}
