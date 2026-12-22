package app.sortbox.sms.ui.conversation

import app.sortbox.sms.ui.tr

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import app.sortbox.sms.ui.chrome.AppAlertDialog
import androidx.compose.material3.DatePicker
import app.sortbox.sms.ui.chrome.AppDatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Date

/** Quick choices for when to send, plus a date and time picker. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleDialog(onDismiss: () -> Unit, onPick: (Long) -> Unit, title: String = "Send later") {
    var step by remember { mutableStateOf(0) } // 0 quick choices, 1 date, 2 time
    var date by remember { mutableStateOf(LocalDate.now()) }
    val zone = ZoneId.systemDefault()
    val now = LocalDateTime.now()
    fun at(t: LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()

    when (step) {
        0 -> {
            val tonight = now.toLocalDate().atTime(21, 0)
            val tomorrow = now.toLocalDate().plusDays(1).atTime(9, 0)
            val choices = buildList {
                add("In 1 hour" to now.plusHours(1))
                if (now.isBefore(tonight)) add("Tonight, 9:00 PM" to tonight)
                add("Tomorrow, 9:00 AM" to tomorrow)
            }
            AppAlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(tr(title)) },
                text = {
                    Column {
                        choices.forEach { (label, time) ->
                            TextButton(onClick = { onPick(at(time)) }, modifier = Modifier.fillMaxWidth().testTag("schedule_option")) {
                                Text(label, modifier = Modifier.fillMaxWidth())
                            }
                        }
                        TextButton(onClick = { step = 1 }, modifier = Modifier.fillMaxWidth()) {
                            Text("Pick date and time", modifier = Modifier.fillMaxWidth())
                        }
                    }
                },
                confirmButton = {},
                dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
            )
        }
        1 -> {
            val state = rememberDatePickerState(
                initialSelectedDateMillis = LocalDate.now().atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
            )
            AppDatePickerDialog(
                onDismissRequest = onDismiss,
                confirmButton = {
                    TextButton(onClick = {
                        state.selectedDateMillis?.let {
                            date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                            step = 2
                        }
                    }) { Text(tr("Next")) }
                },
                dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
            ) { DatePicker(state = state, colors = androidx.compose.material3.DatePickerDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent)) }
        }
        else -> {
            val state = rememberTimePickerState(initialHour = (now.hour + 1) % 24, initialMinute = 0)
            AppAlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("Time") },
                text = { TimePicker(state = state) },
                confirmButton = {
                    TextButton(onClick = {
                        val time = date.atTime(LocalTime.of(state.hour, state.minute))
                        if (time.isAfter(LocalDateTime.now())) onPick(at(time))
                    }) { Text(tr("Schedule")) }
                },
                dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
            )
        }
    }
}

/** A queued message shown above the composer, with a way to cancel it. */
@Composable
fun ScheduledRow(body: String, sendAt: Long, onCancel: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).testTag("scheduled_row"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 12.dp)) {
            Column(modifier = Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(
                    "Scheduled for " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(sendAt)),
                    style = MaterialTheme.typography.labelMedium,
                )
                Text(body, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            }
            TextButton(onClick = onCancel) { Text(tr("Cancel")) }
        }
    }
}

internal fun copyText(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Message", text))
}
