package com.ellenox.calendaralarm.application

import com.ellenox.calendaralarm.domain.AlarmSettings
import com.ellenox.calendaralarm.domain.LeadTime
import com.ellenox.calendaralarm.domain.MeetingInstance
import com.ellenox.calendaralarm.domain.MeetingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UpcomingAlertsTest {
    private val now = 1_800_000_000_000L
    private val meeting = MeetingInstance(9, 5, now + 600_000, now + 3_600_000, "Invented meeting")
    private val trigger = AlarmTrigger(meeting.key, now, TriggerKind.MEETING, LeadTime.TEN)
    private val settings = StoredSettings(
        AlarmSettings(
            mapOf(5L to MeetingMode.MEETINGS_ONLY),
            setOf(LeadTime.TEN, LeadTime.ONE)
        )
    )

    @Test fun `skipped checkpoints remain available for undo while consumed ones disappear`() {
        val snapshot =
            CalendarSnapshot(
                settings.copy(skipped = mapOf(trigger.storageKey to meeting.endMillis)),
                meetings = listOf(meeting)
            )
        assertEquals(2, upcomingAlerts(snapshot, now).size)
        val consumed = snapshot.copy(
            settings = settings.copy(consumed = mapOf(trigger.storageKey to meeting.endMillis))
        )
        assertEquals(LeadTime.ONE, upcomingAlerts(consumed, now).single().leadTime)
    }

    @Test fun `upcoming snoozes are visible alongside later checkpoints`() {
        val snapshot = CalendarSnapshot(
            settings.copy(
                consumed = mapOf(trigger.storageKey to meeting.endMillis),
                snoozes = mapOf(trigger.storageKey to now + 60_000, "bad" to now)
            ),
            meetings = listOf(meeting)
        )
        val alerts = upcomingAlerts(snapshot, now)
        assertEquals(listOf(TriggerKind.SNOOZE, TriggerKind.MEETING), alerts.map { it.kind })
        assertTrue(upcomingAlerts(snapshot.copy(meetings = emptyList()), now).isEmpty())
        assertTrue(upcomingAlerts(snapshot, now + 3_600_000).isEmpty())
    }
}
