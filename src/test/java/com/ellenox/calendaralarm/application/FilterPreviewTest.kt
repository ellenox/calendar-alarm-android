package com.ellenox.calendaralarm.application

import com.ellenox.calendaralarm.domain.AlarmSettings
import com.ellenox.calendaralarm.domain.EventFilter
import com.ellenox.calendaralarm.domain.LeadTime
import com.ellenox.calendaralarm.domain.MeetingInstance
import com.ellenox.calendaralarm.domain.MeetingMode
import com.ellenox.calendaralarm.domain.SCHEDULING_HORIZON_MILLIS
import com.ellenox.calendaralarm.domain.TitleEffect
import com.ellenox.calendaralarm.domain.TitleMatch
import com.ellenox.calendaralarm.domain.TitleRule
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FilterPreviewTest {
    private val now = 1_800_000_000_000L
    private val hour = 3_600_000L

    private fun event(id: Long, hours: Long, title: String = "Invented $id", calendar: Long = 5) =
        MeetingInstance(id, calendar, now + hours * hour, now + hours * hour + hour, title)

    private val on = AlarmSettings(
        mapOf(5L to MeetingMode.ALL_TIMED_EVENTS),
        leadTimes = setOf(LeadTime.ONE, LeadTime.TEN)
    )

    @Test fun `each occurrence counts once and the soonest three are shown`() {
        val events = listOf(event(4, 4), event(1, 1), event(5, 5), event(2, 2), event(3, 3))
        val result = filterPreview(events + events.first(), on, 5, EventFilter(), now)
        assertEquals(5, result.count)
        assertEquals(listOf(1L, 2L, 3L), result.next.map { it.eventId })
    }

    @Test fun `the unsaved draft is used instead of the saved filter`() {
        val lunch = TitleRule(TitleEffect.EXCLUDE, TitleMatch.CONTAINS, "lunch")
        val saved = on.copy(eventFilters = mapOf(5L to EventFilter(titleRules = listOf(lunch))))
        val events = listOf(event(1, 1, "Team lunch"), event(2, 2, "Standup"))
        assertEquals(2, filterPreview(events, saved, 5, EventFilter(), now).count)
        val onlyStandup = EventFilter(
            titleRules = listOf(TitleRule(TitleEffect.INCLUDE, TitleMatch.EXACT, "standup"))
        )
        assertEquals(1, filterPreview(events, on, 5, onlyStandup, now).count)
    }

    @Test fun `a calendar that is off previews with its saved rule and stays off`() {
        val off = AlarmSettings(calendarModes = mapOf(5L to MeetingMode.MEETINGS_ONLY))
        val events = listOf(event(1, 1), event(2, 2).copy(hasAttendeeData = false))
        val result = filterPreview(events, off, 5, EventFilter(), now)
        assertEquals(listOf(1L), result.next.map { it.eventId })
        assertTrue(off.calendars.isEmpty())
    }

    @Test fun `no matches is an explicit zero and other calendars never count`() {
        val events = listOf(event(1, 1, calendar = 6), event(2, -2))
        assertEquals(
            PreviewOutcome.Matches(0, emptyList()),
            filterPreview(events, on, 5, EventFilter(), now)
        )
    }

    @Test fun `only the previewed calendar is read across the planning window`() = runTest {
        val reader = PreviewCalendar(listOf(event(1, 1)))
        val result = previewEventFilter(reader, AlarmSettings(), 5, EventFilter(), now)
        assertEquals(1, (result as PreviewOutcome.Matches).count)
        assertEquals(Triple(now, now + SCHEDULING_HORIZON_MILLIS, setOf(5L)), reader.requested)
    }

    @Test fun `an unreadable calendar is reported instead of an empty preview`() = runTest {
        val reader = PreviewCalendar(emptyList(), AlarmIssue.CALENDAR_ACCESS)
        assertEquals(
            PreviewOutcome.Unavailable(AlarmIssue.CALENDAR_ACCESS),
            previewEventFilter(reader, on, 5, EventFilter(), now)
        )
    }
}

private class PreviewCalendar(
    private val rows: List<MeetingInstance>,
    private val failure: AlarmIssue? = null
) : CalendarReader {
    var requested: Triple<Long, Long, Set<Long>>? = null
    override suspend fun eventCalendars(eventIds: Set<Long>): Map<Long, Long> = emptyMap()
    override suspend fun calendars(): List<CalendarSource> = emptyList()
    override suspend fun instances(
        fromMillis: Long,
        untilMillis: Long,
        calendarIds: Set<Long>
    ): List<MeetingInstance> {
        failure?.let { throw CalendarUnavailable(it) }
        requested = Triple(fromMillis, untilMillis, calendarIds)
        return rows.filter { it.calendarId in calendarIds }
    }
}
