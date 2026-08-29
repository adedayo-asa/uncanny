package dev.uncanny.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.time.ZoneId

/**
 * The guaranteed alarm (E3.1). Armed with [AlarmManager.setAlarmClock] the
 * moment a sleep session starts, so it fires even if the app is killed, the
 * phone is in Doze, or the smart-wake logic never runs at all.
 *
 * Nothing here consults sleep state on purpose: this is the safety net the rest
 * of the product is built on top of, and the early alarm of E3.4 may only
 * cancel it at the moment it actually fires itself.
 */
object DeadlineAlarm {
    private const val PREFS = "uncanny_alarm"
    private const val KEY_HOUR = "deadline_hour"
    private const val KEY_MINUTE = "deadline_minute"
    private const val KEY_TRIGGER_AT = "trigger_at"
    private const val REQUEST_CODE = 1

    val defaultDeadline = Deadline(hour = 7, minute = 0)

    fun deadline(context: Context): Deadline {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.contains(KEY_HOUR)) return defaultDeadline
        return Deadline(
            hour = prefs.getInt(KEY_HOUR, defaultDeadline.hour),
            minute = prefs.getInt(KEY_MINUTE, defaultDeadline.minute),
        )
    }

    fun setDeadline(
        context: Context,
        deadline: Deadline,
    ) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_HOUR, deadline.hour)
            .putInt(KEY_MINUTE, deadline.minute)
            .apply()
    }

    /** Epoch millis the alarm is currently armed for, or null when disarmed. */
    fun armedAt(context: Context): Long? {
        val at =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getLong(KEY_TRIGGER_AT, 0L)
        return at.takeIf { it > 0L }
    }

    /**
     * Arms the next occurrence of the stored deadline and returns the instant it
     * will fire at.
     */
    fun arm(
        context: Context,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long {
        val triggerAt = nextTriggerMillis(deadline(context), nowMillis, zone)
        armAt(context, triggerAt)
        return triggerAt
    }

    fun armAt(
        context: Context,
        triggerAtMillis: Long,
    ) {
        val manager = context.getSystemService(AlarmManager::class.java)
        // setAlarmClock, not setExactAndAllowWhileIdle: it is the only variant the
        // system treats as a user-visible alarm clock, exempt from Doze, and it
        // surfaces in the status bar so a mis-set deadline is noticed the evening
        // before rather than the morning after.
        manager.setAlarmClock(
            AlarmManager.AlarmClockInfo(triggerAtMillis, showIntent(context)),
            firePendingIntent(context),
        )
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_TRIGGER_AT, triggerAtMillis)
            .apply()
    }

    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(firePendingIntent(context))
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(KEY_TRIGGER_AT)
            .apply()
    }

    /** Re-arms after a reboot or an app update, if the deadline is still ahead. */
    fun restore(
        context: Context,
        nowMillis: Long = System.currentTimeMillis(),
    ) {
        val triggerAt = armedAt(context) ?: return
        if (isStillPending(triggerAt, nowMillis)) {
            armAt(context, triggerAt)
        } else {
            cancel(context)
        }
    }

    private fun firePendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_FIRE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun showIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            REQUEST_CODE,
            Intent(context, dev.uncanny.MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}
