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
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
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
import dev.uncanny.alarm.DeadlineAlarm
import dev.uncanny.capture.SleepForegroundService
import dev.uncanny.data.SessionRecovery
import dev.uncanny.data.UncannyDatabase
import dev.uncanny.ui.DeadlineRow
import dev.uncanny.ui.MicPermissionStep
import dev.uncanny.ui.TomorrowSection
import dev.uncanny.ui.micPermissionStep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        reconcilePreviousSession()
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
    var requested by remember { mutableStateOf(false) }
    var showBatteryHint by remember { mutableStateOf(false) }
    var deadline by remember { mutableStateOf(DeadlineAlarm.deadline(context)) }
    var armedAt by remember { mutableStateOf(DeadlineAlarm.armedAt(context)) }

    LaunchedEffect(capture.running) {
        showBatteryHint = SessionRecovery.killObserved(context) && context.batteryOptimised()
    }

    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            requested = true
            granted = context.micGranted()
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

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = "Uncanny", style = MaterialTheme.typography.headlineMedium)
        Text(text = "signal core v$coreVersion", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(24.dp))

        DeadlineRow(
            deadline = deadline,
            onChange = { picked ->
                deadline = picked
                DeadlineAlarm.setDeadline(context, picked)
                // Re-arm immediately when a session is already running, otherwise the
                // night would keep the deadline the user just changed away from.
                if (capture.running) armedAt = DeadlineAlarm.arm(context)
            },
        )
        armedAt?.let { at ->
            Text(
                text = stringResource(R.string.deadline_armed, clockTimeOf(at)),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(24.dp))

        when (step) {
            MicPermissionStep.EXPLAIN ->
                Explanation(
                    body = stringResource(R.string.mic_rationale),
                    action = stringResource(R.string.mic_allow),
                    onAction = {
                        launcher.launch(
                            arrayOf(
                                Manifest.permission.RECORD_AUDIO,
                                Manifest.permission.POST_NOTIFICATIONS,
                            ),
                        )
                    },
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
                    onStart = {
                        // Arm before capture starts: the guaranteed alarm must not
                        // depend on the microphone path coming up successfully.
                        armedAt = DeadlineAlarm.arm(context)
                        SleepForegroundService.start(context)
                    },
                    onStop = {
                        SleepForegroundService.stop(context)
                        DeadlineAlarm.cancel(context)
                        armedAt = null
                    },
                )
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

private fun clockTimeOf(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault())
        .let { "%02d:%02d".format(it.hour, it.minute) }

@Preview
@Composable
private fun SleepScreenPreview() {
    MaterialTheme {
        CaptureControls(running = false, epochs = 0, onStart = {}, onStop = {})
    }
}
