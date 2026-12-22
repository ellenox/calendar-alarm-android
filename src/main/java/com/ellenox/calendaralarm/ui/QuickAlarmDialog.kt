package com.ellenox.calendaralarm.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.ellenox.calendaralarm.application.AlarmTrigger
import com.ellenox.calendaralarm.application.QuickAlarm
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

typealias SaveQuick = (AlarmTrigger?, Long?, String, (String?) -> Unit) -> Unit

@Composable
fun QuickAlarmDialog(
    alarm: QuickAlarm?,
    off: Boolean,
    availability: String,
    save: SaveQuick,
    toggle: () -> Unit,
    close: () -> Unit
) {
    var editing by rememberSaveable { mutableStateOf(alarm == null) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var label by rememberSaveable { mutableStateOf(alarm?.label.orEmpty()) }
    var draft by rememberSaveable { mutableStateOf(initialTime(alarm).toString()) }
    val time = LocalDateTime.parse(draft)
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    fun submit(due: Long?) {
        if (saving) return
        saving = true
        save(alarm?.trigger, due, label) {
            saving = false
            error = it
            if (it == null) close()
        }
    }
    val title = when {
        alarm == null -> "Quick alarm"
        editing -> "Edit quick alarm"
        off -> "Alarm off"
        else -> "Alarm details"
    }
    AppDialog(title, close, showDone = false, showClose = true) {
        if (editing) {
            QuickTime(time) { draft = it.toString() }
            OutlinedTextField(
                label,
                { label = it },
                Modifier.fillMaxWidth(),
                label = { Text("Label (optional)") },
                singleLine = true
            )
            Text(availability, color = Muted)
            ActionButton("Save alarm", {
                val local = time.atZone(ZoneId.systemDefault())
                if (local.toLocalDateTime() != time) {
                    error = "This time does not exist in your time zone."
                } else {
                    submit(local.toInstant().toEpochMilli())
                }
            }, enabled = !saving)
        } else if (alarm != null) {
            Text(alarm.title, style = MaterialTheme.typography.headlineSmall)
            Text(time.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy · HH:mm")))
            Text(availability, color = Muted)
            ActionButton(if (off) "Turn on this alarm" else "Turn off this alarm", {
                toggle()
                close()
            })
            OutlinedButton({ editing = true }, Modifier.fillMaxWidth()) { Text("Edit alarm") }
            TextButton({ deleting = true }, Modifier.fillMaxWidth()) {
                Text("Delete alarm", color = MaterialTheme.colorScheme.error)
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("Delete quick alarm?") },
            confirmButton = {
                TextButton({
                    deleting = false
                    submit(null)
                }) { Text("Delete alarm") }
            },
            dismissButton = { TextButton({ deleting = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun QuickTime(time: LocalDateTime, change: (LocalDateTime) -> Unit) {
    val context = LocalContext.current
    OutlinedButton({
        DatePickerDialog(context, { _, year, month, day ->
            change(LocalDateTime.of(year, month + 1, day, time.hour, time.minute))
        }, time.year, time.monthValue - 1, time.dayOfMonth).show()
    }, Modifier.fillMaxWidth()) {
        Text(time.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy")))
    }
    OutlinedButton({
        TimePickerDialog(context, { _, hour, minute ->
            change(time.withHour(hour).withMinute(minute))
        }, time.hour, time.minute, true).show()
    }, Modifier.fillMaxWidth()) {
        Text(time.format(DateTimeFormatter.ofPattern("HH:mm")))
    }
}

private fun initialTime(alarm: QuickAlarm?): LocalDateTime {
    val instant = alarm?.let { Instant.ofEpochMilli(it.atMillis) }
        ?: Instant.now().plusSeconds(300)
    return LocalDateTime.ofInstant(instant, ZoneId.systemDefault()).withSecond(0).withNano(0)
}
