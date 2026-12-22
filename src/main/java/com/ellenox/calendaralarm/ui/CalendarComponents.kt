package com.ellenox.calendaralarm.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ellenox.calendaralarm.R
import com.ellenox.calendaralarm.application.CalendarSource
import com.ellenox.calendaralarm.application.setCalendarEnabled
import com.ellenox.calendaralarm.application.setCalendarMode
import com.ellenox.calendaralarm.application.setEventFilter
import com.ellenox.calendaralarm.domain.AlarmSettings
import com.ellenox.calendaralarm.domain.MeetingMode
import com.ellenox.calendaralarm.domain.alertTimes
import com.ellenox.calendaralarm.domain.eventFilter

@Composable
fun CalendarAccessCard(onboarding: Boolean = true, allow: () -> Unit) {
    FlatPanel {
        Icon(
            painter = painterResource(R.drawable.ic_design_calendar),
            contentDescription = null,
            modifier = Modifier.size(32.dp),
            tint = Ink
        )
        Text(
            if (onboarding) "Read your calendars" else "Allow calendar access",
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            if (onboarding) {
                "Allow access to find meetings on this phone. Your events won’t be changed."
            } else {
                "Read calendars on this phone. Your events won’t be changed."
            },
            color = Muted
        )
        ActionButton("Allow calendar access", allow)
    }
}

@Composable
fun CalendarList(
    calendars: List<CalendarSource>,
    settings: AlarmSettings,
    change: ((AlarmSettings) -> AlarmSettings) -> Unit,
    compact: Boolean = false,
    previewFilter: PreviewFilter? = null
) {
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var filtering by rememberSaveable { mutableStateOf(false) }
    Column {
        calendars.forEachIndexed { index, calendar ->
            if (index > 0) HorizontalDivider(color = Line)
            CalendarCard(
                calendar,
                settings,
                { enabled -> change { setCalendarEnabled(it, calendar.id, enabled) } },
                if (compact) {
                    null
                } else {
                    { editing = calendar.id }
                }
            )
        }
    }
    calendars.find { it.id == editing }?.let { calendar ->
        if (filtering) {
            EventFilterDialog(
                calendar,
                eventFilter(settings, calendar.id),
                save = { filter ->
                    change { setEventFilter(it, calendar.id, filter) }
                    filtering = false
                },
                back = { filtering = false },
                preview = previewFilter?.let { read -> { draft -> read(calendar.id, draft) } },
                close = {
                    filtering = false
                    editing = null
                }
            )
        } else {
            CalendarSettingsDialog(calendar, settings, change, { filtering = true }) {
                editing = null
            }
        }
    }
}

@Composable
fun CalendarCard(
    calendar: CalendarSource,
    settings: AlarmSettings,
    toggle: (Boolean) -> Unit,
    edit: (() -> Unit)?
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CalendarBadge()
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(calendar.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    calendar.account,
                    color = Muted,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Switch(
                calendar.id in settings.calendars,
                toggle,
                Modifier.semantics {
                    contentDescription = "Alarms for ${calendar.name}"
                },
                colors = alarmSwitchColors()
            )
        }
        if (edit != null) {
            CalendarAlarmSettingsRow(timingSummary(alertTimes(settings, calendar.id)), edit)
        }
    }
}

@Composable
private fun CalendarAlarmSettingsRow(timing: String, edit: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = edit)
            .heightIn(min = 48.dp).padding(top = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            painterResource(R.drawable.ic_design_settings),
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = Muted
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("Alarm settings", fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(timing, color = Muted, style = MaterialTheme.typography.bodySmall)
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
fun CalendarSettingsDialog(
    calendar: CalendarSource,
    settings: AlarmSettings,
    change: ((AlarmSettings) -> AlarmSettings) -> Unit,
    editFilters: () -> Unit,
    close: () -> Unit
) {
    AppDialog(calendar.name, close, headerLabel = "Alarm settings") {
        Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, Line),
                color = MaterialTheme.colorScheme.surface
            ) {
                Row(
                    Modifier.fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Alarms", fontWeight = FontWeight.SemiBold)
                        Text(
                            if (calendar.id in settings.calendars) "Enabled" else "Disabled",
                            color = Muted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Switch(
                        calendar.id in settings.calendars,
                        { enabled -> change { setCalendarEnabled(it, calendar.id, enabled) } },
                        Modifier.semantics { contentDescription = "Alarms for ${calendar.name}" },
                        colors = alarmSwitchColors()
                    )
                }
            }
            val custom = settings.calendarLeadTimes[calendar.id]
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column {
                    HorizontalDivider(color = Line)
                    Row(
                        Modifier.fillMaxWidth().padding(top = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Column(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text("Use default times", fontWeight = FontWeight.SemiBold)
                            Text(
                                timingSummary(settings.leadTimes),
                                color = Muted,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Switch(
                            custom == null,
                            { useDefaults ->
                                change {
                                    it.copy(
                                        calendarLeadTimes = if (useDefaults) {
                                            it.calendarLeadTimes - calendar.id
                                        } else {
                                            it.calendarLeadTimes + (calendar.id to it.leadTimes)
                                        }
                                    )
                                }
                            },
                            Modifier.semantics { contentDescription = "Use default alarm times" },
                            colors = alarmSwitchColors()
                        )
                    }
                }
                LeadTimePicker(custom ?: settings.leadTimes) { times ->
                    change {
                        it.copy(calendarLeadTimes = it.calendarLeadTimes + (calendar.id to times))
                    }
                }
            }
            Column {
                Text(
                    "Events to include",
                    color = Muted,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                val mode = settings.calendars[calendar.id] ?: settings.calendarModes[calendar.id]
                    ?: MeetingMode.ALL_TIMED_EVENTS
                MeetingMode.entries.forEach { option ->
                    ChoiceRow(
                        if (option == MeetingMode.MEETINGS_ONLY) {
                            "Meetings only"
                        } else {
                            "All timed events"
                        },
                        if (option == MeetingMode.MEETINGS_ONLY) {
                            "Meetings with attendees."
                        } else {
                            "Meetings and appointments."
                        },
                        selected = mode == option
                    ) { change { setCalendarMode(it, calendar.id, option) } }
                }
            }
            Text(
                "All-day and cancelled events won’t ring.",
                color = Muted,
                style = MaterialTheme.typography.bodySmall
            )
            LinkRow("Event filters", "Title, RSVP, repeats", editFilters)
        }
    }
}

@Composable
fun alarmSwitchColors(): SwitchColors = SwitchDefaults.colors(
    checkedThumbColor = MaterialTheme.colorScheme.onSecondary,
    checkedTrackColor = MaterialTheme.colorScheme.secondary,
    checkedBorderColor = MaterialTheme.colorScheme.secondary,
    uncheckedThumbColor = Muted,
    uncheckedTrackColor = Low,
    uncheckedBorderColor = MaterialTheme.colorScheme.outline
)
