package dev.uncanny.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Receives the exact alarm and hands off to the foreground service that rings. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != ACTION_FIRE) return
        AlarmService.ring(context)
    }

    companion object {
        const val ACTION_FIRE = "dev.uncanny.action.FIRE_DEADLINE_ALARM"
    }
}
