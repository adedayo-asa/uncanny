package dev.uncanny

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import dev.uncanny.alarm.AlarmEntry
import dev.uncanny.alarm.AlarmScheduler
import dev.uncanny.alarm.AlarmService
import dev.uncanny.alarm.AlarmStore
import dev.uncanny.alarm.Deadline
import dev.uncanny.alarm.SLEEP_DEADLINE_ID
import dev.uncanny.alarm.deleteAlarm
import dev.uncanny.alarm.nextAlarmId
import dev.uncanny.alarm.setAlarmEnabled
import dev.uncanny.alarm.timeUntilLabel
import dev.uncanny.alarm.upsertAlarm
import dev.uncanny.capture.SleepForegroundService
import dev.uncanny.data.SessionRecovery
import dev.uncanny.data.UncannyDatabase
import dev.uncanny.ui.AlarmList
import dev.uncanny.ui.MicPermissionPrefs
import dev.uncanny.ui.MicPermissionStep
import dev.uncanny.ui.TomorrowSection
import dev.uncanny.ui.micPermissionStep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        reconcilePreviousSession()
        // Registrations can be gone without the list knowing: a force-stop cancels
        // an app's alarms. Re-arming on every start keeps AlarmManager and the list
        // in agreement instead of showing an alarm that will never ring.
        AlarmScheduler.sync(applicationContext)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    SleepScreen(coreVersion = CoreBridge.coreVersion())
                }
            }
        }
    }

    /**
     * Only runs while nothing is capturing: a session left open then means the
     * previous night's service was killed before it could close it.
     */
    private fun reconcilePreviousSession() {
        if (SleepForegroundService.captureState.value.running) return
        val context = applicationContext
        lifecycleScope.launch(Dispatchers.IO) {
            SessionRecovery.reconcile(context, UncannyDatabase.get(context).sleepDao())
        }
    }
}

private fun Context.micGranted(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED

private fun Context.notificationsGranted(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

private fun Context.batteryOptimised(): Boolean {
    val power = getSystemService(Context.POWER_SERVICE) as PowerManager
    return !power.isIgnoringBatteryOptimizations(packageName)
}

@Composable
private fun SleepScreen(coreVersion: String) {
    val context = LocalContext.current
    val activity = context as ComponentActivity
    val capture by SleepForegroundService.captureState.collectAsState()
    var granted by remember { mutableStateOf(context.micGranted()) }
    var requested by remember { mutableStateOf(MicPermissionPrefs.requested(context)) }
    var showBatteryHint by remember { mutableStateOf(false) }
    var alarms by remember { mutableStateOf(AlarmStore.alarms(context)) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    val ringing by AlarmService.alarmRinging.collectAsState()
    var notifications by remember { mutableStateOf(context.notificationsGranted()) }

    LaunchedEffect(capture.running) {
        showBatteryHint = SessionRecovery.killObserved(context) && context.batteryOptimised()
    }

    // The next-ring countdown is derived from `now`, so without a ticker a screen
    // left open keeps counting down towards an alarm that has already rung.
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000L)
            now = System.currentTimeMillis()
        }
    }

    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            MicPermissionPrefs.markRequested(context)
            requested = true
            granted = context.micGranted()
        }

    // An alarm with notifications denied can ring with no full-screen UI and no
    // way to dismiss it, so the permission is asked for when an alarm is switched
    // on rather than only alongside the microphone.
    val notificationLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            notifications = context.notificationsGranted()
        }

    val step =
        micPermissionStep(
            granted = granted,
            requestedBefore = requested,
            shouldShowRationale =
                ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    Manifest.permission.RECORD_AUDIO,
                ),
        )

    val addAlarm = {
        alarms =
            AlarmStore.update(context) { current ->
                upsertAlarm(
                    current,
                    AlarmEntry(
                        id = nextAlarmId(current),
                        time = Deadline(hour = 7, minute = 30),
                        label = context.getString(R.string.alarm_new_label),
                        enabled = true,
                    ),
                )
            }
        if (!context.notificationsGranted()) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    Scaffold(
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = addAlarm) {
                Text(text = stringResource(R.string.alarm_add))
            }
        },
    ) { insets ->
        Column(
            modifier =
                Modifier.fillMaxSize()
                    .padding(insets)
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            SleepScreenBody(
                coreVersion = coreVersion,
                alarms = alarms,
                now = now,
                ringing = ringing,
                notificationsBlocked = !notifications && alarms.any { it.enabled },
                step = step,
                capture = capture,
                showBatteryHint = showBatteryHint,
                onToggle = { alarm, enabled ->
                    alarms = AlarmStore.update(context) { setAlarmEnabled(it, alarm.id, enabled) }
                    if (enabled && !context.notificationsGranted()) {
                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
                onEditTime = { alarm, time ->
                    alarms = AlarmStore.update(context) { upsertAlarm(it, alarm.copy(time = time)) }
                },
                onDelete = { alarm ->
                    alarms = AlarmStore.update(context) { deleteAlarm(it, alarm.id) }
                },
                onRequestMic = {
                    launcher.launch(
                        arrayOf(
                            Manifest.permission.RECORD_AUDIO,
                            Manifest.permission.POST_NOTIFICATIONS,
                        ),
                    )
                },
                onStartCapture = {
                    // Arm before capture starts: the guaranteed alarm must not depend
                    // on the microphone path coming up successfully.
                    alarms =
                        AlarmStore.update(context) {
                            setAlarmEnabled(it, SLEEP_DEADLINE_ID, true)
                        }
                    SleepForegroundService.start(context)
                },
            )
        }
    }
}

@Composable
private fun SleepScreenBody(
    coreVersion: String,
    alarms: List<AlarmEntry>,
    now: Long,
    ringing: Boolean,
    notificationsBlocked: Boolean,
    step: MicPermissionStep,
    capture: SleepForegroundService.CaptureState,
    showBatteryHint: Boolean,
    onToggle: (AlarmEntry, Boolean) -> Unit,
    onEditTime: (AlarmEntry, Deadline) -> Unit,
    onDelete: (AlarmEntry) -> Unit,
    onRequestMic: () -> Unit,
    onStartCapture: () -> Unit,
) {
    val context = LocalContext.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = "Uncanny", style = MaterialTheme.typography.headlineMedium)
        Text(text = "signal core v$coreVersion", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(24.dp))

        // The ring can outlive its notification, or never have one when
        // notifications are denied, so the app itself always offers a way to
        // stop it rather than leaving the alarm sounding with no control.
        if (ringing) {
            Text(
                text = stringResource(R.string.alarm_ringing),
                style = MaterialTheme.typography.titleMedium,
            )
            Button(onClick = { AlarmService.dismiss(context) }) {
                Text(text = stringResource(R.string.alarm_dismiss))
            }
            Spacer(Modifier.height(24.dp))
        }

        AlarmList(
            alarms = alarms,
            nextTriggerLabel = { alarm ->
                AlarmScheduler.nextTrigger(alarm, nowMillis = now)?.let {
                    timeUntilLabel(it, now)
                }
            },
            onToggle = onToggle,
            onEditTime = onEditTime,
            onDelete = onDelete,
        )
        Spacer(Modifier.height(24.dp))

        when (step) {
            MicPermissionStep.EXPLAIN ->
                Explanation(
                    body = stringResource(R.string.mic_rationale),
                    action = stringResource(R.string.mic_allow),
                    onAction = onRequestMic,
                )

            MicPermissionStep.BLOCKED ->
                Explanation(
                    body = stringResource(R.string.mic_blocked),
                    action = stringResource(R.string.mic_open_settings),
                    onAction = { context.startActivity(appSettingsIntent(context)) },
                )

            MicPermissionStep.GRANTED ->
                CaptureControls(
                    running = capture.running,
                    epochs = capture.epochs,
                    onStart = onStartCapture,
                    // Stopping a session leaves the list alone: an alarm the user can
                    // see switched on has to ring whether or not anything is recording.
                    onStop = { SleepForegroundService.stop(context) },
                )
        }

        if (notificationsBlocked) {
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.notifications_blocked),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
            TextButton(onClick = { context.startActivity(appSettingsIntent(context)) }) {
                Text(text = stringResource(R.string.notifications_open_settings))
            }
        }

        Spacer(Modifier.height(32.dp))
        TomorrowSection()

        if (showBatteryHint) {
            Spacer(Modifier.height(24.dp))
            Text(
                text = stringResource(R.string.battery_hint),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
            TextButton(onClick = { context.startActivity(batteryOptimizationIntent()) }) {
                Text(text = stringResource(R.string.battery_action))
            }
        }
    }
}

@Composable
private fun Explanation(
    body: String,
    action: String,
    onAction: () -> Unit,
) {
    Text(text = body, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    Spacer(Modifier.height(16.dp))
    Button(onClick = onAction) { Text(text = action) }
}

@Composable
private fun CaptureControls(
    running: Boolean,
    epochs: Int,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    Text(
        text =
            if (running) {
                stringResource(R.string.capture_running, epochs)
            } else {
                stringResource(R.string.capture_idle)
            },
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(16.dp))
    Button(onClick = if (running) onStop else onStart) {
        Text(
            text =
                if (running) {
                    stringResource(R.string.stop_sleep)
                } else {
                    stringResource(R.string.start_sleep)
                },
        )
    }
}

private fun appSettingsIntent(context: Context): Intent =
    Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null),
    )

private fun batteryOptimizationIntent(): Intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)

@Preview
@Composable
private fun SleepScreenPreview() {
    MaterialTheme {
        CaptureControls(running = false, epochs = 0, onStart = {}, onStop = {})
    }
}
