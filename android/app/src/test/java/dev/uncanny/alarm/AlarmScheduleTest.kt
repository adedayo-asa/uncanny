package dev.uncanny.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class AlarmScheduleTest {
    private val zurich = ZoneId.of("Europe/Zurich")

    private fun millis(
        text: String,
        zone: ZoneId = zurich,
    ): Long = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun eveningDeadlineLandsOnTheFollowingMorning() {
        val trigger =
            nextTriggerMillis(Deadline(7, 0), millis("2026-03-10T23:30:00"), zurich)
        assertEquals(millis("2026-03-11T07:00:00"), trigger)
    }

    @Test
    fun deadlineLaterTodayIsNotPushedToTomorrow() {
        val trigger =
            nextTriggerMillis(Deadline(7, 0), millis("2026-03-10T03:15:00"), zurich)
        assertEquals(millis("2026-03-10T07:00:00"), trigger)
    }

    @Test
    fun deadlineExactlyNowMovesToTheNextDay() {
        val now = millis("2026-03-10T07:00:00")
        assertEquals(millis("2026-03-11T07:00:00"), nextTriggerMillis(Deadline(7, 0), now, zurich))
    }

    @Test
    fun springForwardKeepsTheWallClockDeadline() {
        // Zurich skips 02:00-03:00 on 2026-03-29: a naive +24h would ring at 06:00.
        val trigger =
            nextTriggerMillis(Deadline(7, 0), millis("2026-03-28T23:00:00"), zurich)
        assertEquals(millis("2026-03-29T07:00:00"), trigger)
        // The wall clock is honoured, so only 7 real hours elapse over that night.
        assertEquals(7 * 3600_000L, trigger - millis("2026-03-28T23:00:00"))
    }

    @Test
    fun deadlineIsRejectedOutsideAWallClockDay() {
        listOf(-1 to 0, 24 to 0, 0 to 60).forEach { (hour, minute) ->
            runCatching { Deadline(hour, minute) }.also { assertTrue(it.isFailure) }
        }
    }

    @Test
    fun timeUntilIsRoundedDownToWholeMinutes() {
        val now = millis("2026-03-10T23:30:00")
        assertEquals("in 7h 30m", timeUntilLabel(millis("2026-03-11T07:00:00"), now))
        assertEquals("in 30m", timeUntilLabel(millis("2026-03-11T00:00:59"), now))
        // A trigger already in the past reads as imminent rather than negative.
        assertEquals("in 0m", timeUntilLabel(millis("2026-03-10T22:00:00"), now))
    }
}
