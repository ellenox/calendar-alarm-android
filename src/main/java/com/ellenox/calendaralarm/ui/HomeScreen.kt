package com.ellenox.calendaralarm.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ellenox.calendaralarm.R
import com.ellenox.calendaralarm.application.AlarmIssue
import com.ellenox.calendaralarm.application.AlarmTrigger
import com.ellenox.calendaralarm.application.upcomingAlerts
import com.ellenox.calendaralarm.domain.MeetingInstance

@Composable
fun ConnectedHome(
    state: LiveState,
    skip: (AlarmTrigger) -> Unit,
    restore: (AlarmTrigger) -> Unit,
    manage: () -> Unit,
    setup: () -> Unit,
    openCalendar: (MeetingInstance) -> Unit,
    now: Long = System.currentTimeMillis(),
    openAutostart: () -> Unit = {}
) {
    val all = upcomingAlerts(state.snapshot, now)
    val plan = all.filter { it.storageKey !in state.snapshot.settings.skipped }
    val skipped = all.filter { it.storageKey in state.snapshot.settings.skipped }
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var showRestart by rememberSaveable { mutableStateOf(false) }
    PageTitle(title = "Alarms", subtitle = displayDate(now))
    StatusStrip(state, setup, manage) { showRestart = true }
    if (showRestart) {
        RestartGuideDialog(
            state.restartGuide,
            state.snapshot.settings.restartCheck,
            openAutostart
        ) { showRestart = false }
    }
    val next = plan.firstOrNull()
    if (next != null) {
        val meeting = state.snapshot.meetings.first { it.key == next.key }
        NextAlarmCard(
            next,
            meeting,
            state.calendarName(meeting),
            state.alarmsReady,
            now
        ) { selectedKey = next.storageKey }
    } else {
        val selected = state.snapshot.settings.alarms.calendars.isNotEmpty()
        EmptyAlarms(selected, manage)
    }
    plan.drop(1).groupBy { displayDate(it.atMillis) }.forEach { (date, alerts) ->
        SectionHeading(if (date == displayDate(now)) "Later today" else date)
        AgendaList(state, alerts) { selectedKey = it.storageKey }
    }
    TurnedOffAlerts(state, skipped) { selectedKey = it.storageKey }
    all.find { it.storageKey == selectedKey }?.let { alarm ->
        val meeting = state.snapshot.meetings.first { it.key == alarm.key }
        val off = alarm.storageKey in state.snapshot.settings.skipped
        AlarmDetailsDialog(
            alarm,
            meeting,
            state.calendarName(meeting),
            off,
            toggle = {
                if (off) restore(alarm) else skip(alarm)
                selectedKey = null
            },
            openCalendar = { openCalendar(meeting) },
            close = { selectedKey = null }
        )
    }
}

@Composable
private fun EmptyAlarms(selected: Boolean, manage: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, Line),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 3.dp
    ) {
        Column(
            Modifier.fillMaxWidth()
                .background(Brush.linearGradient(listOf(Raised, MaterialTheme.colorScheme.surface)))
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                painterResource(R.drawable.ic_design_calendar),
                contentDescription = null,
                modifier = Modifier.padding(bottom = 4.dp).size(36.dp),
                tint = Ink
            )
            Text(
                if (selected) "No upcoming alarms" else "Choose your calendars",
                textAlign = TextAlign.Center,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                if (selected) {
                    "Meetings from your selected calendars will appear here."
                } else {
                    "Turn on a calendar to get alarms for its meetings."
                },
                color = Muted,
                fontSize = 15.sp,
                lineHeight = 24.sp,
                textAlign = TextAlign.Center
            )
            ActionButton(
                if (selected) "View calendars" else "Choose calendars",
                manage,
                Modifier.padding(top = 4.dp)
            )
        }
    }
}

private fun LiveState.calendarName(meeting: MeetingInstance): String =
    snapshot.calendars.find { it.id == meeting.calendarId }?.name ?: "Calendar"

private val LiveState.alarmsReady: Boolean
    get() = !loading && missingPermission(access) == null &&
        snapshot.issue == AlarmIssue.NONE && snapshot.settings.issue == AlarmIssue.NONE

@Composable
private fun TurnedOffAlerts(
    state: LiveState,
    skipped: List<AlarmTrigger>,
    details: (AlarmTrigger) -> Unit
) {
    if (skipped.isEmpty()) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }) {
        Text("Turned off (${skipped.size}) ${if (expanded) "⌃" else "⌄"}")
    }
    if (expanded) {
        AgendaList(state, skipped, off = true, details = details)
    }
}

@Composable
private fun AgendaList(
    state: LiveState,
    alerts: List<AlarmTrigger>,
    off: Boolean = false,
    details: (AlarmTrigger) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Line),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 3.dp
    ) {
        Column {
            alerts.forEachIndexed { index, alarm ->
                if (index > 0) HorizontalDivider(color = Line)
                val meeting = state.snapshot.meetings.first { it.key == alarm.key }
                AgendaRow(alarm, meeting, state.calendarName(meeting), off) { details(alarm) }
            }
        }
    }
}
