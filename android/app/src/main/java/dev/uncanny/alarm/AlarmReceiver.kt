package dev.uncanny.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Starts the ring for the fired entry and re-arms it for the next day.
 *
 * The receiver cannot show the ring UI itself: neither a receiver woken by an
 * exact alarm nor an activity PendingIntent fired by AlarmManager is granted a
 * background activity start (both are rejected with BAL_BLOCK on Android 14),
 * so the notification's full-screen intent is the only route to it — with
 * notifications denied the ring is stopped from the app instead, which shows a
 * banner while [AlarmService] is playing.
 */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != ACTION_FIRE) return
        val id = intent.getLongExtra(EXTRA_ALARM_ID, SLEEP_DEADLINE_ID)
        val alarm = AlarmStore.alarms(context).firstOrNull { it.id == id } ?: return
        if (!alarm.enabled) return
        AlarmService.ring(context, alarm.label)
        // now + a minute: the entry's own time has just passed, so this resolves
        // to tomorrow rather than re-arming the instant that is already firing.
        AlarmScheduler.arm(context, alarm, nowMillis = System.currentTimeMillis() + 60_000L)
    }

    companion object {
        const val ACTION_FIRE = "dev.uncanny.action.FIRE_DEADLINE_ALARM"
        const val EXTRA_ALARM_ID = "alarm_id"
    }
}
