package dev.uncanny.alarm

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * The wall-clock time an alarm rings at. Stored as hour/minute rather than an
 * instant so it survives timezone changes and reboots.
 */
data class Deadline(
    val hour: Int,
    val minute: Int,
) {
    init {
        require(hour in 0..23) { "hour out of range: $hour" }
        require(minute in 0..59) { "minute out of range: $minute" }
    }

    override fun toString(): String = "%02d:%02d".format(hour, minute)
}

/**
 * Epoch millis of the next occurrence of [time] strictly after [nowMillis].
 *
 * Resolved through [ZonedDateTime] rather than by adding 24 h, so a DST
 * transition during the night still lands on the right wall-clock time.
 */
fun nextTriggerMillis(
    time: Deadline,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): Long {
    val now = Instant.ofEpochMilli(nowMillis).atZone(zone)
    val local = LocalTime.of(time.hour, time.minute)
    var candidate = now.with(local).withSecond(0).withNano(0)
    if (!candidate.isAfter(now)) {
        candidate = now.plusDays(1).with(local).withSecond(0).withNano(0)
    }
    return candidate.toInstant().toEpochMilli()
}

/**
 * How long until [triggerAtMillis], as "in 7h 20m". Rounded down to the minute:
 * the useful question at bedtime is how much sleep is left, not the seconds.
 */
fun timeUntilLabel(
    triggerAtMillis: Long,
    nowMillis: Long,
): String {
    val minutes = ((triggerAtMillis - nowMillis) / 60_000L).coerceAtLeast(0L)
    val hours = minutes / 60
    return if (hours > 0) "in ${hours}h ${minutes % 60}m" else "in ${minutes}m"
}
