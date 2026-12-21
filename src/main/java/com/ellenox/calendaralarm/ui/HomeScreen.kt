package com.ellenox.calendaralarm.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ellenox.calendaralarm.R
import com.ellenox.calendaralarm.application.AlarmIssue
import com.ellenox.calendaralarm.application.AlarmOff
import com.ellenox.calendaralarm.application.AlarmTrigger
import com.ellenox.calendaralarm.application.OffScope
import com.ellenox.calendaralarm.application.TriggerKind
import com.ellenox.calendaralarm.application.offScope
import com.ellenox.calendaralarm.application.quick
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
    openAutostart: () -> Unit = {},
    setMasterPaused: (Boolean) -> Unit = {},
    saveQuick: SaveQuick = { _, _, _, _ -> },
    permission: (PermissionStep) -> Unit = {},
    setOff: (AlarmOff, Boolean) -> Unit = { off, turnOff ->
        if (turnOff) skip(off.trigger) else restore(off.trigger)
    }
) {
    val all = upcomingAlerts(state.snapshot, now)
    val plan = all.filter { state.offScope(it) == null }
    val skipped = all.filter { state.offScope(it) != null }
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var showRestart by rememberSaveable { mutableStateOf(false) }
    val paused = state.snapshot.settings.masterPaused
    var adding by rememberSaveable { mutableStateOf(false) }
    AlarmsHeader(now, paused, setMasterPaused) { adding = true }
    val availability = state.quickAvailability()
    if (adding) {
        QuickAlarmDialog(null, false, availability, saveQuick, {}) { adding = false }
    }
    StatusStrip(state, setup, permission) { showRestart = true }
    if (showRestart) {
        RestartGuideDialog(
            state.restartGuide,
            state.snapshot.settings.restartCheck,
            openAutostart
        ) { showRestart = false }
    }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var focusTarget by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    fun toggle(alarm: AlarmTrigger) {
        if (alarm.storageKey in state.snapshot.settings.skipped) {
            restore(alarm)
        } else {
            expanded = true
            skip(alarm)
        }
    }
    val alarmSwitch: @Composable (AlarmTrigger, String) -> Unit = { alarm, title ->
        AlarmSwitchSlot(state, alarm, title, focusTarget, { focusTarget = it }, ::toggle)
    }
    val next = plan.firstOrNull()
    if (next != null) {
        NextAlarmCard(
            next,
            state.info(next),
            state.ready(next),
            alarmSwitch
        ) { selectedKey = next.storageKey }
    } else if (state.access.calendar) {
        val selected = state.snapshot.settings.alarms.calendars.isNotEmpty()
        EmptyAlarms(selected, manage)
    }
    plan.drop(1).groupBy { displayDate(it.atMillis) }.forEach { (date, alerts) ->
        SectionHeading(if (date == displayDate(now)) "Later today" else date)
        AgendaList(state, alerts, alarmSwitch) { selectedKey = it.storageKey }
    }
    if (skipped.isNotEmpty()) {
        TextButton(onClick = { expanded = !expanded }) {
            Text("Turned off (${skipped.size}) ${if (expanded) "⌃" else "⌄"}")
        }
        if (expanded) AgendaList(state, skipped, alarmSwitch) { selectedKey = it.storageKey }
    }
    all.find { it.storageKey == selectedKey }?.let { alarm ->
        SelectedAlarm(state, alarm, saveQuick, ::toggle, openCalendar, { off, turnOff ->
            expanded = true
            setOff(off, turnOff)
        }) { selectedKey = null }
    }
}

@Composable
private fun AlarmSwitchSlot(
    state: LiveState,
    alarm: AlarmTrigger,
    title: String,
    focusTarget: Pair<String, Boolean>?,
    setFocusTarget: (Pair<String, Boolean>?) -> Unit,
    toggle: (AlarmTrigger) -> Unit
) {
    val scope = state.offScope(alarm)
    if (scope == OffScope.OCCURRENCE || scope == OffScope.SERIES) {
        Text(
            if (scope == OffScope.SERIES) "Series off" else "Occurrence off",
            color = Muted,
            fontSize = 14.sp
        )
        return
    }
    val off = scope == OffScope.ALARM
    val focus = remember { FocusRequester() }
    val time = "${displayDate(alarm.atMillis)} ${displayTime(alarm.atMillis)}"
    Switch(
        checked = !off,
        onCheckedChange = {
            setFocusTarget(alarm.storageKey to !off)
            toggle(alarm)
        },
        modifier = Modifier.focusRequester(focus).semantics {
            contentDescription = "Alarm for $title, $time, ${state.info(alarm).timing}"
        },
        colors = alarmSwitchColors()
    )
    LaunchedEffect(alarm.storageKey, off, focusTarget) {
        if (focusTarget == (alarm.storageKey to off)) {
            focus.requestFocus()
            setFocusTarget(null)
        }
    }
}

private fun LiveState.seriesOf(alarm: AlarmTrigger): Long? =
    snapshot.meetings.find { it.key == alarm.key }?.seriesId

private fun LiveState.offScope(alarm: AlarmTrigger): OffScope? =
    offScope(snapshot.settings, alarm, seriesOf(alarm))

private val LiveState.quickIssue: AlarmIssue
    get() = access.alarmIssue.takeUnless { it == AlarmIssue.NONE } ?: snapshot.quickIssue

private fun LiveState.quickAvailability(): String = when {
    snapshot.settings.masterPaused -> "All alarms paused"
    quickIssue != AlarmIssue.NONE -> quickIssue.message
    else -> missingPermission(access, quick = true)?.explanation
        ?: "Rings once at the selected time."
}

private fun LiveState.ready(alarm: AlarmTrigger): Boolean = when {
    snapshot.settings.masterPaused -> false
    alarm.kind == TriggerKind.QUICK ->
        quickIssue == AlarmIssue.NONE && missingPermission(access, quick = true) == null
    else -> alarmsReady
}

@Composable
private fun SelectedAlarm(
    state: LiveState,
    alarm: AlarmTrigger,
    saveQuick: SaveQuick,
    toggle: (AlarmTrigger) -> Unit,
    openCalendar: (MeetingInstance) -> Unit,
    setOff: (AlarmOff, Boolean) -> Unit,
    close: () -> Unit
) {
    val off = alarm.storageKey in state.snapshot.settings.skipped
    val quick = state.snapshot.settings.quick(alarm)
    if (quick != null) {
        QuickAlarmDialog(
            quick,
            off,
            state.quickAvailability(),
            saveQuick,
            { toggle(alarm) }
        ) { close() }
        return
    }
    val meeting = state.snapshot.meetings.first { it.key == alarm.key }
    val series = meeting.seriesId
    var choosing by rememberSaveable(alarm.storageKey) { mutableStateOf(false) }
    if (choosing) {
        MuteScopeDialog(
            { scope ->
                setOff(AlarmOff(alarm, scope, series), true)
                close()
            },
            cancel = { choosing = false },
            close = close
        )
        return
    }
    val muted = state.offScope(alarm).takeIf { it != OffScope.ALARM }
    AlarmDetailsDialog(
        alarm,
        meeting,
        state.calendarName(meeting),
        off,
        toggle = {
            toggle(alarm)
            close()
        },
        openCalendar = { openCalendar(meeting) },
        close = close,
        muted = muted,
        chooseScope = if (series != null) ({ choosing = true }) else null,
        unmute = {
            muted?.let { setOff(AlarmOff(alarm, it, series), false) }
            close()
        }
    )
}

@Composable
private fun EmptyAlarms(selected: Boolean, manage: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, Line),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            Modifier.fillMaxWidth()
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

private fun LiveState.info(alarm: AlarmTrigger): AlarmInfo {
    snapshot.settings.quick(alarm)?.let {
        return AlarmInfo(it.title, if (it.snoozed) "Snoozed alert" else "Quick alarm")
    }
    val meeting = snapshot.meetings.first { it.key == alarm.key }
    val date = displayDate(meeting.beginMillis)
    val prefix = if (date == displayDate(alarm.atMillis)) "" else "$date · "
    val calendar = calendarName(meeting)
    val repeats = if (meeting.repeats) " · Repeats" else ""
    return AlarmInfo(
        meeting.title.ifBlank { "Calendar meeting" },
        alarm.alertLabel,
        "$prefix${displayTime(meeting.beginMillis)}–${displayTime(meeting.endMillis)} · " +
            "$calendar$repeats",
        "$calendar · ${alarm.alertLabel}$repeats"
    )
}

private fun LiveState.calendarName(meeting: MeetingInstance): String =
    snapshot.calendars.find { it.id == meeting.calendarId }?.name ?: "Calendar"

private val LiveState.alarmsReady: Boolean
    get() = !loading && missingPermission(access) == null &&
        snapshot.issue == AlarmIssue.NONE && snapshot.settings.issue == AlarmIssue.NONE

@Composable
private fun AgendaList(
    state: LiveState,
    alerts: List<AlarmTrigger>,
    alarmSwitch: @Composable (AlarmTrigger, String) -> Unit,
    details: (AlarmTrigger) -> Unit
) {
    Column {
        alerts.forEach { alarm ->
            HorizontalDivider(color = Line)
            AgendaRow(alarm, state.info(alarm), alarmSwitch) { details(alarm) }
        }
    }
}

@Composable
private fun AlarmsHeader(
    now: Long,
    paused: Boolean,
    setMasterPaused: (Boolean) -> Unit,
    add: () -> Unit
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            PageTitle(title = "Alarms", subtitle = displayDate(now))
        }
        OutlinedButton(onClick = add) { Text("Add alarm") }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("All alarms", Modifier.weight(1f))
        Switch(
            checked = !paused,
            onCheckedChange = { setMasterPaused(!it) },
            modifier = Modifier.semantics { contentDescription = "All alarms" },
            colors = alarmSwitchColors()
        )
    }
    if (paused) {
        OutlineNote("All alarms paused", "You can still turn individual alarms on or off.")
    }
}
