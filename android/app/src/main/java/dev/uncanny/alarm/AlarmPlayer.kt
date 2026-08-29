package dev.uncanny.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.VibrationEffect
import android.os.VibratorManager

/**
 * Plays the alarm on the alarm stream so it is audible through silent mode and
 * Do Not Disturb.
 *
 * The sound is the system alarm ringtone for now; the ramp, escalation and
 * schedule-picked sounds land with the sound library (E4.4/E4.5), which will
 * replace [start] without touching the guarantee around it.
 */
class AlarmPlayer(private val context: Context) {
    private var player: MediaPlayer? = null

    fun start() {
        if (player != null) return
        val uri = alarmUri() ?: return
        player =
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                isLooping = true
                setDataSource(context, uri)
                prepare()
                start()
            }
        vibrate()
    }

    fun stop() {
        player?.run {
            if (isPlaying) stop()
            release()
        }
        player = null
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator?.cancel()
    }

    private fun alarmUri(): Uri? =
        RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE)

    private fun vibrate() {
        val vibrator =
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator ?: return
        val pattern = longArrayOf(0, 500, 500)
        vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0))
    }
}
