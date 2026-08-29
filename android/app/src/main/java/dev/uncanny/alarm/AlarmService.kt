package dev.uncanny.alarm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dev.uncanny.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Rings the deadline alarm.
 *
 * A foreground service rather than an activity started straight from the
 * receiver: starting an activity from the background is blocked on modern
 * Android, so the ring itself has to live somewhere that is allowed to keep
 * running while a full-screen-intent notification tries to bring the UI up. If
 * the full-screen intent is refused, the high-importance notification and the
 * alarm-stream audio still wake the user.
 *
 * With notifications denied there is no notification to carry the full-screen
 * intent or the dismiss action, so the activity is started directly — an exact
 * alarm app is exempt from the background activity-start restriction while its
 * alarm fires. A ring that still reaches nobody is silenced after
 * [RING_TIMEOUT_MILLIS] rather than sounding until the battery is flat.
 */
class AlarmService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val silence = Runnable { stopSelf() }
    private var player: AlarmPlayer? = null
    private var label: String = ""

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        if (intent?.action == ACTION_DISMISS) {
            stopSelf()
            return START_NOT_STICKY
        }
        label = intent?.getStringExtra(EXTRA_LABEL).orEmpty()
        startForeground(NOTIFICATION_ID, notification())
        if (player == null) {
            player = AlarmPlayer(this).also { it.start() }
        }
        ringing.value = true
        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            startActivity(fullScreenIntent())
        }
        handler.removeCallbacks(silence)
        handler.postDelayed(silence, RING_TIMEOUT_MILLIS)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(silence)
        player?.stop()
        player = null
        ringing.value = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        val channel =
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.alarm_channel_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun fullScreenIntent(): Intent =
        Intent(this, AlarmActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)

    private fun notification(): android.app.Notification {
        val full =
            PendingIntent.getActivity(
                this,
                0,
                fullScreenIntent(),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val dismiss =
            PendingIntent.getService(
                this,
                1,
                Intent(this, AlarmService::class.java).setAction(ACTION_DISMISS),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(getString(R.string.alarm_title))
            .setContentText(label.ifBlank { getString(R.string.alarm_body) })
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(full, true)
            .setContentIntent(full)
            .addAction(0, getString(R.string.alarm_dismiss), dismiss)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "deadline_alarm"
        private const val NOTIFICATION_ID = 2
        const val ACTION_DISMISS = "dev.uncanny.action.DISMISS_ALARM"
        private const val EXTRA_LABEL = "label"
        private const val RING_TIMEOUT_MILLIS = 10 * 60 * 1000L

        private val ringing = MutableStateFlow(false)

        /** True while the alarm is sounding; drives the full-screen UI. */
        val alarmRinging: StateFlow<Boolean> = ringing

        fun ring(
            context: Context,
            label: String,
        ) {
            context.startForegroundService(
                Intent(context, AlarmService::class.java).putExtra(EXTRA_LABEL, label),
            )
        }

        fun dismiss(context: Context) {
            context.startService(
                Intent(context, AlarmService::class.java).setAction(ACTION_DISMISS),
            )
        }
    }
}
