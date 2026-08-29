package dev.uncanny.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import dev.uncanny.MainActivity
import java.time.ZoneId

/**
 * Registers the alarm list with [AlarmManager].
 *
 * Nothing about the armed state is persisted: an enabled entry's next occurrence
 * is derived from its wall-clock time whenever it is needed. An earlier version
 * stored the trigger instant, which then went stale whenever the system dropped
 * the alarm (a user force-stop cancels an app's alarms) and the UI kept
 * promising a ring that would never come.
 *
 * [sync] is therefore called on every app start as well as after a reboot:
 * `setAlarmClock` replaces an existing registration for the same PendingIntent,
 * so re-arming is idempotent and cheap.
 */
object AlarmScheduler {
    fun sync(
        context: Context,
        previous: List<AlarmEntry> = emptyList(),
        alarms: List<AlarmEntry> = AlarmStore.alarms(context),
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ) {
        previous.filter { old -> alarms.none { it.id == old.id } }.forEach { cancel(context, it) }
        alarms.forEach { alarm ->
            if (alarm.enabled) arm(context, alarm, nowMillis, zone) else cancel(context, alarm)
        }
    }

    /** Epoch millis an enabled [alarm] will next ring at, or null when it is off. */
    fun nextTrigger(
        alarm: AlarmEntry,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long? = if (alarm.enabled) nextTriggerMillis(alarm.time, nowMillis, zone) else null

    fun arm(
        context: Context,
        alarm: AlarmEntry,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long {
        val triggerAt = nextTriggerMillis(alarm.time, nowMillis, zone)
        armAt(context, alarm, triggerAt)
        return triggerAt
    }

    fun armAt(
        context: Context,
        alarm: AlarmEntry,
        triggerAtMillis: Long,
    ) {
        // setAlarmClock, not setExactAndAllowWhileIdle: it is the only variant the
        // system treats as a user-visible alarm clock, exempt from Doze, and it
        // surfaces in the status bar so a mis-set time is noticed the evening
        // before rather than the morning after.
        context.getSystemService(AlarmManager::class.java).setAlarmClock(
            AlarmManager.AlarmClockInfo(triggerAtMillis, showIntent(context, alarm)),
            firePendingIntent(context, alarm),
        )
    }

    fun cancel(
        context: Context,
        alarm: AlarmEntry,
    ) {
        context.getSystemService(AlarmManager::class.java)
            .cancel(firePendingIntent(context, alarm))
    }

    private fun firePendingIntent(
        context: Context,
        alarm: AlarmEntry,
    ): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            alarm.requestCode,
            Intent(context, AlarmReceiver::class.java)
                .setAction(AlarmReceiver.ACTION_FIRE)
                .putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarm.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun showIntent(
        context: Context,
        alarm: AlarmEntry,
    ): PendingIntent =
        PendingIntent.getActivity(
            context,
            alarm.requestCode,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}
