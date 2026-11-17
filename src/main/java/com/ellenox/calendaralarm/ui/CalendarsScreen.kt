package com.ellenox.calendaralarm.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.ellenox.calendaralarm.application.CalendarSource
import com.ellenox.calendaralarm.domain.AlarmSettings

@Composable
fun CalendarsScreen(
    calendars: List<CalendarSource>,
    settings: AlarmSettings,
    calendarAccess: Boolean,
    change: ((AlarmSettings) -> AlarmSettings) -> Unit,
    allow: () -> Unit
) {
    PageTitle(title = "Calendars", subtitle = "Manage alarms for each calendar.")
    if (calendarAccess) {
        val count = settings.calendars.size
        Eyebrow("$count ${if (count == 1) "calendar" else "calendars"} on")
        CalendarList(calendars, settings, change)
        if (calendars.isEmpty()) {
            OutlineNote(
                "No device calendars found",
                "Add or sync a calendar in your calendar app."
            )
        }
        Text("Missing a calendar? Check that it’s synced in your calendar app.", color = Muted)
    } else {
        CalendarAccessCard(onboarding = false, allow = allow)
    }
}
