package dev.uncanny.schedule

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * A calendar entry reduced to what the scheduler needs. Titles are kept only in
 * memory to derive keyword weight and are never persisted.
 */
data class ScheduleEvent(
    val title: String,
    val startMinutes: Int,
    val allDay: Boolean,
    val hasLocation: Boolean,
)

/** Millis range covering the local calendar day after [today]. */
data class DayWindow(
    val startMillis: Long,
    val endMillis: Long,
)

fun tomorrowWindow(
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): DayWindow {
    val today: LocalDate = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    val start = today.plusDays(1).atStartOfDay(zone)
    return DayWindow(
        startMillis = start.toInstant().toEpochMilli(),
        endMillis = start.plusDays(1).toInstant().toEpochMilli(),
    )
}

/**
 * Converts a raw calendar row into a [ScheduleEvent].
 *
 * All-day events carry a UTC-midnight begin instant, so their local start time
 * is meaningless; they are reported with the minute of the day pinned to 0 and
 * consumed as intensity input only.
 */
fun scheduleEvent(
    title: String?,
    beginMillis: Long,
    allDay: Boolean,
    location: String?,
    zone: ZoneId = ZoneId.systemDefault(),
): ScheduleEvent {
    val minutes =
        if (allDay) {
            0
        } else {
            val local = Instant.ofEpochMilli(beginMillis).atZone(zone)
            local.hour * 60 + local.minute
        }
    return ScheduleEvent(
        title = title?.trim().orEmpty().ifEmpty { "(untitled)" },
        startMinutes = minutes,
        allDay = allDay,
        hasLocation = !location.isNullOrBlank(),
    )
}

/** Earliest timed event of the day in minutes from midnight, or null if none. */
fun firstTimedEventMinutes(events: List<ScheduleEvent>): Int? = events.filterNot { it.allDay }.minOfOrNull { it.startMinutes }

fun timedEventCount(events: List<ScheduleEvent>): Int = events.count { !it.allDay }
