package com.ellenox.calendaralarm.application

import com.ellenox.calendaralarm.domain.AlarmSettings
import com.ellenox.calendaralarm.domain.EventFilter
import com.ellenox.calendaralarm.domain.MeetingInstance
import com.ellenox.calendaralarm.domain.MeetingMode
import com.ellenox.calendaralarm.domain.SCHEDULING_HORIZON_MILLIS
import com.ellenox.calendaralarm.domain.reconcilePlan

const val PREVIEW_SHOWN = 3

sealed interface PreviewOutcome {
    data class Matches(val count: Int, val next: List<MeetingInstance>) : PreviewOutcome

    data class Unavailable(val issue: AlarmIssue) : PreviewOutcome
}

fun filterPreview(
    meetings: List<MeetingInstance>,
    settings: AlarmSettings,
    calendarId: Long,
    draft: EventFilter,
    now: Long
): PreviewOutcome.Matches {
    val mode = settings.calendars[calendarId] ?: settings.calendarModes[calendarId]
        ?: MeetingMode.ALL_TIMED_EVENTS
    val trial = settings.copy(
        calendars = mapOf(calendarId to mode),
        eventFilters = mapOf(calendarId to draft)
    )
    val ringing = reconcilePlan(meetings, trial, now).map { it.key }.toSet()
    val matches = meetings.filter { it.key in ringing }.distinctBy { it.key }
        .sortedBy { it.beginMillis }
    return PreviewOutcome.Matches(matches.size, matches.take(PREVIEW_SHOWN))
}

suspend fun previewEventFilter(
    reader: CalendarReader,
    settings: AlarmSettings,
    calendarId: Long,
    draft: EventFilter,
    now: Long
): PreviewOutcome = try {
    val meetings = reader.instances(now, now + SCHEDULING_HORIZON_MILLIS, setOf(calendarId))
    filterPreview(meetings, settings, calendarId, draft, now)
} catch (failure: CalendarUnavailable) {
    PreviewOutcome.Unavailable(failure.issue)
}
