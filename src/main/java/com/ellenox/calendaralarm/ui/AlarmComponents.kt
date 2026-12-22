package com.ellenox.calendaralarm.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ellenox.calendaralarm.R
import com.ellenox.calendaralarm.application.AlarmTrigger
import com.ellenox.calendaralarm.application.OffScope
import com.ellenox.calendaralarm.application.TriggerKind
import com.ellenox.calendaralarm.domain.MeetingInstance
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun NextAlarmCard(
    alarm: AlarmTrigger,
    info: AlarmInfo,
    ready: Boolean,
    alarmSwitch: @Composable (AlarmTrigger, String) -> Unit,
    details: () -> Unit
) {
    val title = info.title
    val date = displayDate(alarm.atMillis)
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primaryContainer) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (ready) "Next alarm" else "Planned alarm",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium
                )
                IconButton(onClick = details) {
                    Icon(
                        painterResource(R.drawable.ic_design_more),
                        contentDescription = "Alarm options for $title",
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            BoxWithConstraints(
                Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = details)
            ) {
                val limit = with(LocalDensity.current) { (maxWidth / 2.6f).toSp() }
                val size = minOf(64f, limit.value).sp
                Text(
                    displayTime(alarm.atMillis),
                    fontSize = size,
                    lineHeight = size * 1.1f,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = size * -0.035f,
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontFeatureSettings = "lnum, tnum"
                    )
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "$date · ${info.timing}",
                    Modifier.weight(1f),
                    color = Muted,
                    fontSize = 14.sp
                )
                alarmSwitch(alarm, info.title)
            }
            HorizontalDivider(color = Line)
            Column(
                Modifier.fillMaxWidth().clickable(
                    role = Role.Button,
                    onClick = details
                ).padding(top = 12.dp)
            ) {
                Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                info.detail?.let { Text(it, color = Muted, fontSize = 14.sp) }
            }
        }
    }
}

@Composable
fun AgendaRow(
    alarm: AlarmTrigger,
    info: AlarmInfo,
    alarmSwitch: @Composable (AlarmTrigger, String) -> Unit,
    details: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BoxWithConstraints(
            Modifier.weight(
                1f
            ).clickable(role = Role.Button, onClick = details).padding(vertical = 12.dp)
        ) {
            val time: @Composable () -> Unit = {
                Text(
                    displayTime(alarm.atMillis),
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontFeatureSettings = "lnum, tnum"
                    )
                )
            }
            val description: @Composable () -> Unit = {
                Column {
                    Text(
                        info.title,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "${displayDate(alarm.atMillis)} · ${info.rowTiming}",
                        color = Muted,
                        fontSize = 14.sp
                    )
                }
            }
            if (maxWidth < 220.dp || LocalDensity.current.fontScale > 1.3f) {
                Column {
                    time()
                    description()
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    time()
                    description()
                }
            }
        }
        alarmSwitch(alarm, info.title)
    }
}

@Composable
fun AlarmDetailsDialog(
    alarm: AlarmTrigger,
    meeting: MeetingInstance,
    calendar: String,
    off: Boolean,
    toggle: () -> Unit,
    openCalendar: () -> Unit,
    close: () -> Unit,
    muted: OffScope? = null,
    chooseScope: (() -> Unit)? = null,
    unmute: () -> Unit = {}
) {
    val header = when {
        muted == OffScope.SERIES -> "Series off"
        muted == OffScope.OCCURRENCE -> "Occurrence off"
        off -> "Alarm off"
        else -> "Alarm details"
    }
    AppDialog(
        meeting.title.ifBlank { "Calendar meeting" },
        close,
        showDone = false,
        headerLabel = header,
        showClose = true
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                AlarmDetailRow("Alarm", displayTime(alarm.atMillis))
                AlarmDetailRow(
                    "Meeting",
                    "${displayDate(meeting.beginMillis)} · ${displayTime(meeting.beginMillis)}"
                )
                AlarmDetailRow("Calendar", calendar)
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                OutlinedButton(
                    onClick = openCalendar,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Line),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color.Transparent,
                        contentColor = Ink
                    ),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    Text("Open in calendar", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
                when {
                    muted == OffScope.SERIES -> ActionButton("Turn on the series", unmute)
                    muted == OffScope.OCCURRENCE -> ActionButton("Turn on this occurrence", unmute)
                    off -> {
                        ActionButton("Turn on this alarm", toggle)
                        chooseScope?.let { TextAction("Turn off occurrence or series", it) }
                    }
                    else -> TextAction("Turn off this alarm", chooseScope ?: toggle)
                }
            }
        }
    }
}

@Composable
fun MuteScopeDialog(turnOff: (OffScope) -> Unit, cancel: () -> Unit, close: () -> Unit = cancel) {
    var scope by rememberSaveable { mutableStateOf(OffScope.OCCURRENCE) }
    AppDialog("Turn off repeating alarm", close, showDone = false, showClose = true) {
        Column {
            ChoiceRow(
                "This occurrence",
                "Turn off all alarm times for this event only.",
                selected = scope == OffScope.OCCURRENCE
            ) { scope = OffScope.OCCURRENCE }
            ChoiceRow(
                "Entire series",
                "Turn off alarms for every occurrence of this event.",
                selected = scope == OffScope.SERIES
            ) { scope = OffScope.SERIES }
        }
        ActionButton("Turn off", { turnOff(scope) })
        TextAction("Cancel", cancel)
    }
}

@Composable
private fun AlarmDetailRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Text(label, Modifier.weight(1f), color = Ink)
        Text(
            value,
            Modifier.weight(1f),
            color = Muted,
            fontSize = 14.sp,
            textAlign = TextAlign.End
        )
    }
}

val AlarmTrigger.alertLabel: String
    get() = if (kind == TriggerKind.SNOOZE) "Snoozed alert" else leadTime.alertLabel

fun displayTime(millis: Long): String = DateTimeFormatter.ofPattern("HH:mm")
    .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(millis))
fun displayDate(millis: Long): String = DateTimeFormatter.ofPattern("EEEE, d MMMM")
    .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(millis))
