package dev.uncanny.alarm

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * The wall-clock time the user must be up by. Stored as hour/minute rather than
 * an instant so it survives timezone changes and reboots.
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
 * Epoch millis of the next occurrence of [deadline] strictly after [nowMillis].
 *
 * Resolved through [ZonedDateTime] rather than by adding 24 h, so a DST
 * transition during the night still lands on the right wall-clock time.
 */
fun nextTriggerMillis(
    deadline: Deadline,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): Long {
    val now = Instant.ofEpochMilli(nowMillis).atZone(zone)
    val time = LocalTime.of(deadline.hour, deadline.minute)
    var candidate = now.with(time).withSecond(0).withNano(0)
    if (!candidate.isAfter(now)) {
        candidate = now.plusDays(1).with(time).withSecond(0).withNano(0)
    }
    return candidate.toInstant().toEpochMilli()
}

/**
 * Whether an alarm armed for [triggerAtMillis] is still in the future, i.e.
 * worth re-arming after a reboot. A deadline the phone slept through has
 * already been missed and re-arming it a day later would be a surprise.
 */
fun isStillPending(
    triggerAtMillis: Long,
    nowMillis: Long,
): Boolean = triggerAtMillis > nowMillis
