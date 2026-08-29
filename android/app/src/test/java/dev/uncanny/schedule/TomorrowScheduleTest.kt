package dev.uncanny.schedule

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class TomorrowScheduleTest {
    private val zurich = ZoneId.of("Europe/Zurich")

    private fun millis(
        text: String,
        zone: ZoneId = zurich,
    ): Long = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun windowCoversTheLocalDayAfterToday() {
        val window = tomorrowWindow(millis("2026-03-10T23:59:00"), zurich)
        assertEquals(millis("2026-03-11T00:00:00"), window.startMillis)
        assertEquals(millis("2026-03-12T00:00:00"), window.endMillis)
    }

    @Test
    fun windowAfterMidnightIsTheNextCalendarDayNotTheSameNight() {
        // Queried at 01:00 the "next day" is genuinely the 11th: the alarm this
        // night rings on the 10th and its schedule was read the evening before.
        val window = tomorrowWindow(millis("2026-03-10T01:00:00"), zurich)
        assertEquals(millis("2026-03-11T00:00:00"), window.startMillis)
    }

    @Test
    fun timedEventKeepsItsLocalStartMinute() {
        val event =
            scheduleEvent(
                title = " Standup ",
                beginMillis = millis("2026-03-11T09:15:00"),
                allDay = false,
                location = null,
                zone = zurich,
            )
        assertEquals("Standup", event.title)
        assertEquals(9 * 60 + 15, event.startMinutes)
        assertFalse(event.hasLocation)
    }

    @Test
    fun allDayEventCarriesNoUsableStartTime() {
        // Providers store all-day events at UTC midnight, which in Zurich reads as
        // 01:00 -- treating that as a real start time would fake a 1 a.m. meeting.
        val event =
            scheduleEvent(
                title = "Conference",
                beginMillis = millis("2026-03-11T00:00:00", ZoneId.of("UTC")),
                allDay = true,
                location = "Berlin",
                zone = zurich,
            )
        assertTrue(event.allDay)
        assertEquals(0, event.startMinutes)
        assertTrue(event.hasLocation)
    }

    @Test
    fun untitledEventsStayReadable() {
        val event =
            scheduleEvent(
                title = "   ",
                beginMillis = millis("2026-03-11T09:00:00"),
                allDay = false,
                location = "  ",
                zone = zurich,
            )
        assertEquals("(untitled)", event.title)
        assertFalse(event.hasLocation)
    }

    @Test
    fun summaryIgnoresAllDayEntries() {
        val events =
            listOf(
                ScheduleEvent("Conference", 0, allDay = true, hasLocation = false),
                ScheduleEvent("Flight", 6 * 60, allDay = false, hasLocation = true),
                ScheduleEvent("Review", 14 * 60, allDay = false, hasLocation = false),
            )
        assertEquals(2, timedEventCount(events))
        assertEquals(6 * 60, firstTimedEventMinutes(events))
    }

    @Test
    fun aDayOfOnlyAllDayEventsHasNoFirstTime() {
        val events = listOf(ScheduleEvent("Holiday", 0, allDay = true, hasLocation = false))
        assertNull(firstTimedEventMinutes(events))
        assertEquals(0, timedEventCount(events))
    }
}
