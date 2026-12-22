package com.ellenox.calendaralarm.ui

import androidx.compose.runtime.Composable
import com.ellenox.calendaralarm.application.CalendarSource
import com.ellenox.calendaralarm.domain.AlarmSettings

@Composable
fun CalendarsScreen(
    calendars: List<CalendarSource>,
    settings: AlarmSettings,
    calendarAccess: Boolean,
    change: ((AlarmSettings) -> AlarmSettings) -> Unit,
    allow: () -> Unit,
    previewFilter: PreviewFilter
) {
    PageTitle(title = "Calendars", subtitle = "Manage alarms for each calendar.")
    if (calendarAccess) {
        val count = settings.calendars.size
        SectionHeading("$count ${if (count == 1) "calendar" else "calendars"} on")
        CalendarList(calendars, settings, change, previewFilter = previewFilter)
        if (calendars.isEmpty()) {
            OutlineNote(
                "No device calendars found",
                "Add or sync a calendar in your calendar app."
            )
        }
    } else {
        CalendarAccessCard(onboarding = false, allow = allow)
    }
}
