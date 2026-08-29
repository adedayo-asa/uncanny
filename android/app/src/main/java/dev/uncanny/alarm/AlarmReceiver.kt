package dev.uncanny.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat

/**
 * Receives the exact alarm, hands off to the service that rings, and immediately
 * re-arms the same entry for the next day so a list alarm keeps repeating.
 *
 * With notifications denied there is no notification to carry the full-screen
 * intent or the dismiss action, so the alarm UI is started from here: an exact
 * alarm's receiver may start an activity from the background, and that privilege
 * is not carried into the foreground service it starts.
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
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            context.startActivity(
                Intent(context, AlarmActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            )
        }
        // now + a minute: the entry's own time has just passed, so this resolves to
        // tomorrow rather than re-arming the instant that is already firing.
        AlarmScheduler.arm(context, alarm, nowMillis = System.currentTimeMillis() + 60_000L)
    }

    companion object {
        const val ACTION_FIRE = "dev.uncanny.action.FIRE_DEADLINE_ALARM"
        const val EXTRA_ALARM_ID = "alarm_id"
    }
}
