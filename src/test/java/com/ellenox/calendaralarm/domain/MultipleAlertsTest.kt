package com.ellenox.calendaralarm.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class MultipleAlertsTest {
    private val now = 1_800_000_000_000L
    private val meeting = MeetingInstance(1, 1, now + 259_200_000, now + 262_800_000, "Sample")
    private val settings = AlarmSettings(
        calendars = mapOf(1L to MeetingMode.MEETINGS_ONLY),
        leadTimes = setOf(LeadTime.TEN, LeadTime.ONE, LeadTime.DAY, LeadTime.TWO_DAYS)
    )

    @Test fun `each selected offset schedules a distinct alarm in chronological order`() {
        val plan = reconcilePlan(listOf(meeting, meeting), settings, now)
        assertEquals(
            listOf(LeadTime.TWO_DAYS, LeadTime.DAY, LeadTime.TEN, LeadTime.ONE),
            plan.map {
                it.leadTime
            }
        )
        assertEquals(meeting.beginMillis - 172_800_000, plan.first().atMillis)
    }

    @Test fun `calendar override replaces global defaults`() {
        val custom = settings.copy(calendarLeadTimes = mapOf(1L to setOf(LeadTime.HOUR)))
        assertEquals(
            listOf(LeadTime.HOUR),
            reconcilePlan(listOf(meeting), custom, now).map { it.leadTime }
        )
    }

    @Test fun `removing one offset invalidates that trigger while keeping the other`() {
        val trigger = reconcilePlan(listOf(meeting), settings, now).first()
        val updated = settings.copy(leadTimes = setOf(LeadTime.ONE))
        assertFalse(validateTrigger(trigger, meeting, updated, trigger.atMillis))
        assertEquals(1, reconcilePlan(listOf(meeting), updated, now).size)
    }
}
