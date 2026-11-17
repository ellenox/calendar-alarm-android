package com.ellenox.calendaralarm.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ellenox.calendaralarm.R
import com.ellenox.calendaralarm.application.AlarmTrigger
import com.ellenox.calendaralarm.application.TriggerKind
import com.ellenox.calendaralarm.domain.MeetingInstance
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun NextAlarmCard(
    alarm: AlarmTrigger,
    meeting: MeetingInstance,
    calendar: String,
    ready: Boolean,
    now: Long,
    details: () -> Unit
) {
    val dark = Paper.luminance() < 0.5f
    val cardLine = if (dark) Color(0xFF4C5143) else Color(0xFFCBC9C0)
    val cardInk = if (dark) Color(0xFFF0F0E7) else Ink
    val cardMuted = if (dark) Color(0xFFBFC4B2) else Color(0xFF62645B)
    val cardAccent = if (dark) Color(0xFFD2DAC0) else Color(0xFF53594A)
    val background = if (dark) {
        listOf(Color(0xFF35392F), Color(0xFF24271F))
    } else {
        listOf(Color(0xFFF6F5EF), Color(0xFFDFDDD5))
    }
    Surface(
        modifier = Modifier.clickable(role = Role.Button, onClick = details),
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, cardLine),
        color = Color.Transparent,
        shadowElevation = 3.dp
    ) {
        Column(
            Modifier.fillMaxWidth().background(Brush.linearGradient(background))
                .padding(start = 24.dp, top = 16.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (ready) "Next alarm" else "Permission needed",
                    color = cardAccent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.78.sp
                )
                IconButton(onClick = details, modifier = Modifier.size(44.dp)) {
                    Icon(
                        painterResource(R.drawable.ic_design_more),
                        contentDescription = "Alarm options for ${meeting.title}",
                        modifier = Modifier.size(22.dp),
                        tint = cardInk
                    )
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val clockSize = (maxWidth.value * 0.18f).coerceIn(40f, 64f).sp
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            displayTime(alarm.atMillis),
                            color = cardInk,
                            fontSize = clockSize,
                            lineHeight = clockSize * 1.05f,
                            fontWeight = FontWeight.Normal,
                            letterSpacing = clockSize * -0.035f,
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontFeatureSettings = "lnum, tnum"
                            )
                        )
                        Text(alarm.alertLabel, color = cardMuted, fontSize = 14.sp)
                    }
                    SignalDial(Modifier.size(80.dp), cardAccent)
                }
            }
            Column {
                HorizontalDivider(color = cardLine)
                Row(
                    Modifier.fillMaxWidth().padding(top = 18.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            meeting.title.ifBlank { "Calendar meeting" },
                            color = cardInk,
                            fontSize = 18.sp,
                            lineHeight = 25.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "${displayTime(meeting.beginMillis)}–" +
                                "${displayTime(meeting.endMillis)} · $calendar",
                            color = cardMuted,
                            fontSize = 14.sp
                        )
                    }
                    if (ready) {
                        Text(
                            "In ${Math.round((alarm.atMillis - now) / 60_000.0)} min",
                            Modifier.padding(top = 3.dp)
                                .background(MaterialTheme.colorScheme.surface, CircleShape)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            color = Ink,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AgendaRow(
    alarm: AlarmTrigger,
    meeting: MeetingInstance,
    calendar: String,
    off: Boolean = false,
    details: () -> Unit
) {
    val title = meeting.title.ifBlank { "Calendar meeting" }
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = details).padding(18.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.width(48.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                displayTime(alarm.atMillis),
                color = if (off) Muted else Ink,
                fontWeight = FontWeight.SemiBold
            )
            Text(if (off) "Off" else "Alarm", color = Muted, fontSize = 13.sp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                title,
                color = if (off) Muted else Ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text("$calendar · ${alarm.alertLabel}", color = Muted, fontSize = 14.sp)
        }
        Icon(
            painterResource(R.drawable.ic_design_chevron),
            contentDescription = null,
            modifier = Modifier.size(15.dp),
            tint = Muted
        )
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
    close: () -> Unit
) {
    AppDialog(
        meeting.title.ifBlank { "Calendar meeting" },
        close,
        showDone = false,
        headerLabel = if (off) "Alarm off" else "Alarm details",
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
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).background(
                        Brush.linearGradient(listOf(Raised, Low)),
                        RoundedCornerShape(12.dp)
                    ),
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
                if (off) {
                    ActionButton("Turn on this alarm", toggle)
                } else {
                    TextButton(
                        onClick = toggle,
                        modifier = Modifier.heightIn(min = 44.dp),
                        colors = ButtonDefaults.textButtonColors(contentColor = Ink),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                    ) {
                        Text(
                            "Turn off this alarm",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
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
