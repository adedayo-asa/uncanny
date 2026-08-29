package dev.uncanny.capture

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.SensorManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.uncanny.MainActivity
import dev.uncanny.R
import dev.uncanny.data.EpochEntity
import dev.uncanny.data.SessionEntity
import dev.uncanny.data.UncannyDatabase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlin.concurrent.thread

/**
 * Captures the night: microphone -> shared C++ extractor -> encrypted epoch
 * rows. Audio is never written to disk; only [EpochEntity] rows survive a read.
 *
 * A `microphone` foreground service can only be started while the app is
 * visible (Android's while-in-use permission rule), so it is started from the
 * "Start sleep" tap and never from a broadcast or an alarm.
 */
class SleepForegroundService : Service() {
    private var captureThread: Thread? = null
    private var wakeLock: PowerManager.WakeLock? = null

    @Volatile
    private var capturing = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopCapture()
                return START_NOT_STICKY
            }
            else -> startCapture()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopCapture()
        super.onDestroy()
    }

    private fun startCapture() {
        if (capturing) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "start requested without RECORD_AUDIO")
            stopSelf()
            return
        }

        createChannel()
        val started = SystemClock.elapsedRealtime()
        startForeground(
            NOTIFICATION_ID,
            notification(elapsedMillis = 0),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
        )

        wakeLock =
            (getSystemService(Context.POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)
                .apply { acquire() }

        capturing = true
        state.value = CaptureState(running = true, epochs = 0)
        captureThread = thread(name = "uncanny-capture") { captureLoop(started) }
    }

    private fun stopCapture() {
        capturing = false
        captureThread?.join(CAPTURE_JOIN_TIMEOUT_MS)
        captureThread = null
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        state.value = CaptureState(running = false, epochs = state.value.epochs)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /**
     * Runs on its own thread for the whole night. `AudioRecord`'s internal
     * buffer is the ring buffer: it is sized for two seconds so a scheduling
     * hiccup drops nothing, and the extractor keeps up easily because all it
     * does per sample is three biquad cascades.
     */
    private fun captureLoop(startedAtElapsed: Long) {
        val database = UncannyDatabase.get(this)
        val dao = database.sleepDao()
        val sessionId = runBlocking { dao.insertSession(SessionEntity(startedAt = wallClock())) }

        // Inserted on this thread rather than a coroutine: it happens about
        // once a minute, and AudioRecord's two-second buffer absorbs it.
        val batcher = EpochBatcher { batch -> runBlocking { dao.insertEpochs(batch) } }
        val movement = MovementSensor(getSystemService(Context.SENSOR_SERVICE) as? SensorManager)
        movement.start()

        val minBuffer =
            AudioRecord.getMinBufferSize(SAMPLE_RATE_HZ, CHANNEL_CONFIG, AUDIO_ENCODING)
        val bufferBytes = maxOf(minBuffer, SAMPLE_RATE_HZ * BYTES_PER_SAMPLE * BUFFER_SECONDS)
        val recorder =
            AudioRecord(
                MediaRecorder.AudioSource.UNPROCESSED,
                SAMPLE_RATE_HZ,
                CHANNEL_CONFIG,
                AUDIO_ENCODING,
                bufferBytes,
            ).takeIf { it.state == AudioRecord.STATE_INITIALIZED }
                ?: AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    SAMPLE_RATE_HZ,
                    CHANNEL_CONFIG,
                    AUDIO_ENCODING,
                    bufferBytes,
                )

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            Log.e(TAG, "AudioRecord did not initialise")
            movement.stop()
            recorder.release()
            capturing = false
            return
        }

        val samples = ShortArray(READ_SAMPLES)
        var epochs = state.value.epochs
        FeatureExtractor().use { extractor ->
            recorder.startRecording()
            while (capturing) {
                val read = recorder.read(samples, 0, samples.size)
                if (read <= 0) {
                    if (read < 0) Log.e(TAG, "AudioRecord.read failed: $read")
                    continue
                }
                extractor.push(samples, read) { features ->
                    epochs += 1
                    batcher.add(
                        epoch = features.toEntity(sessionId, movement.consumeEnergy()),
                        nowMillis = wallClock(),
                    )
                    state.value = CaptureState(running = true, epochs = epochs)
                    updateNotification(SystemClock.elapsedRealtime() - startedAtElapsed)
                }
            }
            recorder.stop()
            recorder.release()
        }

        movement.stop()
        batcher.flush(wallClock())
        runBlocking { dao.closeSession(sessionId, wallClock()) }
    }

    private fun EpochFeatures.toEntity(
        sessionId: Long,
        motionEnergy: Double,
    ): EpochEntity =
        EpochEntity(
            sessionId = sessionId,
            startedAt = wallClock() - EPOCH_MILLIS,
            rateBpm = rateBpm,
            confidence = confidence,
            variability = variability,
            envelopeEntropy = envelopeEntropy,
            ambientDbfs = ambientDbfs,
            movementEnergy = movementEnergy,
            motionEnergy = motionEnergy,
            snoreDensity = snoreDensity,
            snore = snore,
            disturbance = disturbance,
        )

    private fun wallClock(): Long = System.currentTimeMillis()

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel =
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.capture_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply { setShowBadge(false) }
        manager.createNotificationChannel(channel)
    }

    private fun updateNotification(elapsedMillis: Long) {
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, notification(elapsedMillis))
    }

    private fun notification(elapsedMillis: Long): Notification {
        val open =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE,
            )
        val stop =
            PendingIntent.getService(
                this,
                1,
                Intent(this, SleepForegroundService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE,
            )
        val hours = elapsedMillis / 3_600_000L
        val minutes = (elapsedMillis / 60_000L) % 60L
        return NotificationCompat
            .Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(getString(R.string.capture_title))
            .setContentText(getString(R.string.capture_elapsed, hours, minutes))
            .setContentIntent(open)
            .addAction(0, getString(R.string.capture_stop), stop)
            .setOngoing(true)
            .setShowWhen(false)
            .build()
    }

    data class CaptureState(
        val running: Boolean,
        val epochs: Int,
    )

    companion object {
        const val ACTION_STOP = "dev.uncanny.action.STOP_SLEEP"

        private const val TAG = "SleepCapture"
        private const val CHANNEL_ID = "sleep_capture"
        private const val NOTIFICATION_ID = 1
        private const val WAKE_LOCK_TAG = "uncanny:capture"
        private const val SAMPLE_RATE_HZ = 16_000
        private const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        private const val AUDIO_ENCODING = AudioFormat.ENCODING_PCM_16BIT
        private const val BYTES_PER_SAMPLE = 2
        private const val BUFFER_SECONDS = 2
        private const val READ_SAMPLES = 3_200
        private const val EPOCH_MILLIS = 30_000L
        private const val CAPTURE_JOIN_TIMEOUT_MS = 5_000L

        private val state = MutableStateFlow(CaptureState(running = false, epochs = 0))

        /** Observed by the UI; survives the service so the tile can be restored. */
        val captureState: StateFlow<CaptureState> = state.asStateFlow()

        fun start(context: Context) {
            context.startForegroundService(Intent(context, SleepForegroundService::class.java))
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, SleepForegroundService::class.java).setAction(ACTION_STOP),
            )
        }
    }
}
