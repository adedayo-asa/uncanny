package dev.uncanny.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.uncanny.R
import dev.uncanny.alarm.Deadline

@Composable
fun DeadlineRow(
    deadline: Deadline,
    onChange: (Deadline) -> Unit,
) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(R.string.deadline_label, deadline.toString()),
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.width(8.dp))
        TextButton(onClick = {
            TimePickerDialog(
                context,
                { _, hour, minute -> onChange(Deadline(hour = hour, minute = minute)) },
                deadline.hour,
                deadline.minute,
                true,
            ).show()
        }) {
            Text(text = stringResource(R.string.deadline_change))
        }
    }
}
