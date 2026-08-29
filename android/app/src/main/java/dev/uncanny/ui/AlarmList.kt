package dev.uncanny.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.uncanny.R
import dev.uncanny.alarm.AlarmEntry
import dev.uncanny.alarm.Deadline
import dev.uncanny.alarm.sortedAlarms

/**
 * The alarm list as an alarm clock app draws it: one card per alarm showing the
 * time large, a quieter label and next-ring line, and a switch on the right.
 * Tapping a card opens the time picker.
 *
 * The must-be-up-by card is pinned to the top and has no delete action — it is
 * the guaranteed alarm the smart wake window is measured against, not a
 * preference.
 */
@Composable
fun AlarmList(
    alarms: List<AlarmEntry>,
    nextTriggerLabel: (AlarmEntry) -> String?,
    onToggle: (AlarmEntry, Boolean) -> Unit,
    onEditTime: (AlarmEntry, Deadline) -> Unit,
    onDelete: (AlarmEntry) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.alarms_heading),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        sortedAlarms(alarms).forEach { alarm ->
            AlarmCard(
                alarm = alarm,
                nextTrigger = nextTriggerLabel(alarm),
                onToggle = { enabled -> onToggle(alarm, enabled) },
                onEditTime = { time -> onEditTime(alarm, time) },
                onDelete = { onDelete(alarm) },
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun AlarmCard(
    alarm: AlarmEntry,
    nextTrigger: String?,
    onToggle: (Boolean) -> Unit,
    onEditTime: (Deadline) -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier =
            Modifier.fillMaxWidth().clickable {
                TimePickerDialog(
                    context,
                    { _, hour, minute -> onEditTime(Deadline(hour = hour, minute = minute)) },
                    alarm.time.hour,
                    alarm.time.minute,
                    true,
                ).show()
            },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = alarm.time.toString(),
                    style = MaterialTheme.typography.displaySmall,
                )
                Text(
                    text =
                        when {
                            alarm.sleepDeadline -> stringResource(R.string.deadline_label)
                            alarm.label.isBlank() -> stringResource(R.string.alarm_default_label)
                            else -> alarm.label
                        },
                    style = MaterialTheme.typography.bodyMedium,
                    color = muted,
                )
                nextTrigger?.let {
                    Text(
                        text = stringResource(R.string.alarm_next_ring, it),
                        style = MaterialTheme.typography.bodySmall,
                        color = muted,
                    )
                }
                if (!alarm.sleepDeadline) {
                    TextButton(onClick = onDelete) {
                        Text(
                            text = stringResource(R.string.alarm_delete),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Switch(checked = alarm.enabled, onCheckedChange = onToggle)
                if (alarm.sleepDeadline) {
                    Text(
                        text = stringResource(R.string.alarm_guaranteed),
                        style = MaterialTheme.typography.labelSmall,
                        color = muted,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
