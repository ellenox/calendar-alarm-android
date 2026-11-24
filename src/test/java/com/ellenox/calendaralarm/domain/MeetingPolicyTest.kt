package com.ellenox.calendaralarm.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MeetingPolicyTest {
    private val now = 1_788_948_000_000L
    private val meeting = MeetingInstance(7, 1, now + 600_000, now + 3_600_000, "Sample meeting")
    private val settings = AlarmSettings(mapOf(1L to MeetingMode.MEETINGS_ONLY))

    @Test fun `only selected attendee backed future timed meetings qualify`() {
        assertTrue(qualifies(meeting, settings, now))
        assertFalse(qualifies(meeting.copy(calendarId = 2), settings, now))
        assertFalse(qualifies(meeting.copy(allDay = true), settings, now))
        assertFalse(qualifies(meeting.copy(cancelled = true), settings, now))
        assertFalse(qualifies(meeting.copy(declined = true), settings, now))
        assertFalse(qualifies(meeting.copy(hasAttendeeData = false), settings, now))
        assertFalse(qualifies(meeting.copy(beginMillis = now, endMillis = now + 1), settings, now))
        assertFalse(qualifies(meeting.copy(endMillis = now), settings, now))
        assertFalse(qualifies(meeting.copy(endMillis = meeting.beginMillis), settings, now))
    }

    @Test fun `all timed fallback still respects exclusions`() {
        val fallback = settings.copy(calendars = mapOf(1L to MeetingMode.ALL_TIMED_EVENTS))
        val event = meeting.copy(hasAttendeeData = false)
        assertTrue(qualifies(event, fallback, now))
        assertFalse(qualifies(event.copy(allDay = true), fallback, now))
        assertFalse(qualifies(event.copy(cancelled = true), fallback, now))
        assertFalse(qualifies(event.copy(declined = true), fallback, now))
    }

    @Test fun `lead time is owned by this app`() {
        LeadTime.entries.forEach { lead ->
            assertEquals(meeting.beginMillis - lead.minutes * 60_000L, alarmAt(meeting, lead))
        }
    }

    @Test fun `reconciliation is sorted deduplicated and idempotent`() {
        val later = meeting.copy(eventId = 8, beginMillis = meeting.beginMillis + 60_000)
        val rows = listOf(later, meeting, meeting)
        val first = reconcilePlan(rows, settings, now)
        assertEquals(listOf(meeting.key, later.key), first.map { it.key })
        assertEquals(first, reconcilePlan(rows, settings, now))
    }

    @Test fun `past trigger times and instances beyond horizon are not scheduled`() {
        val tooSoon = meeting.copy(beginMillis = now + 30_000)
        val atTrigger = meeting.copy(beginMillis = now + 60_000)
        val farFuture = meeting.copy(
            beginMillis = now + SCHEDULING_HORIZON_MILLIS + 1,
            endMillis = now + SCHEDULING_HORIZON_MILLIS + 3_600_000
        )
        val atHorizon = farFuture.copy(beginMillis = now + SCHEDULING_HORIZON_MILLIS)
        assertTrue(reconcilePlan(listOf(tooSoon, farFuture), settings, now).isEmpty())
        assertEquals(1, reconcilePlan(listOf(atTrigger), settings, now).size)
        assertEquals(1, reconcilePlan(listOf(atHorizon), settings, now).size)
    }

    @Test fun `only the latest armed checkpoint missed per occurrence is replayed`() {
        val leads = settings.copy(leadTimes = setOf(LeadTime.TEN, LeadTime.FIVE, LeadTime.ONE))
        val armed = listOf(LeadTime.TEN, LeadTime.FIVE, LeadTime.ONE).map {
            ScheduledAlarm(meeting.key, alarmAt(meeting, it), it)
        }
        // The phone was off from before the ten-minute alarm until after the five-minute one.
        val bootedAt = alarmAt(meeting, LeadTime.FIVE) + 1
        assertEquals(listOf(armed[1]), missedPlan(armed, listOf(meeting), leads, bootedAt))
        // A meeting in progress still alerts once; an ended one does not.
        assertEquals(
            listOf(armed[2]),
            missedPlan(armed, listOf(meeting), leads, meeting.beginMillis + 1)
        )
        assertTrue(missedPlan(armed, listOf(meeting), leads, meeting.endMillis).isEmpty())
        assertTrue(missedPlan(armed, listOf(meeting), leads, armed[0].atMillis).isEmpty())
    }

    @Test fun `missed checkpoints replay only while the occurrence still matches`() {
        val armed = listOf(ScheduledAlarm(meeting.key, alarmAt(meeting, LeadTime.ONE)))
        val late = meeting.beginMillis
        assertEquals(armed, missedPlan(armed, listOf(meeting), settings, late))
        assertTrue(missedPlan(armed, emptyList(), settings, late).isEmpty())
        listOf(meeting.copy(cancelled = true), meeting.copy(declined = true)).forEach {
            assertTrue(missedPlan(armed, listOf(it), settings, late).isEmpty())
        }
        assertTrue(missedPlan(armed, listOf(meeting), AlarmSettings(), late).isEmpty())
        val changedLead = settings.copy(leadTimes = setOf(LeadTime.FIVE))
        assertTrue(missedPlan(armed, listOf(meeting), changedLead, late).isEmpty())
    }

    @Test fun `before unlock a missed checkpoint replays only until its meeting starts`() {
        val armed = listOf(LeadTime.FIVE, LeadTime.ONE).map {
            ScheduledAlarm(meeting.key, alarmAt(meeting, it), it)
        }
        val late = alarmAt(meeting, LeadTime.ONE) + 1
        assertEquals(listOf(armed[1]), missedBeforeUnlock(armed, late))
        assertTrue(missedBeforeUnlock(armed, meeting.beginMillis).isEmpty())
        assertTrue(missedBeforeUnlock(armed, armed[0].atMillis).isEmpty())
    }

    @Test fun `identity preserves large IDs and recurring occurrences`() {
        val key = meeting.key
        assertEquals(key, meeting.copy(title = "Renamed sample").key)
        assertNotEquals(key, meeting.copy(eventId = meeting.eventId + (1L shl 32)).key)
        assertNotEquals(key, meeting.copy(beginMillis = meeting.beginMillis + 1).key)
        assertEquals("7:${meeting.beginMillis}", key.value)
    }

    @Test fun `moved cancelled declined deleted and deselected triggers are harmless`() {
        val trigger = ScheduledAlarm(meeting.key, alarmAt(meeting, settings.leadTime))
        val fireTime = trigger.atMillis
        assertTrue(validateTrigger(trigger, meeting, settings, fireTime))
        assertFalse(validateTrigger(trigger, null, settings, fireTime))
        assertFalse(
            validateTrigger(
                trigger,
                meeting.copy(beginMillis = meeting.beginMillis + 1),
                settings,
                fireTime
            )
        )
        assertFalse(validateTrigger(trigger, meeting.copy(cancelled = true), settings, fireTime))
        assertFalse(validateTrigger(trigger, meeting.copy(declined = true), settings, fireTime))
        assertFalse(validateTrigger(trigger, meeting, AlarmSettings(), fireTime))
        assertFalse(validateTrigger(trigger, meeting, settings, fireTime - 1))
        assertFalse(validateTrigger(trigger, meeting, settings, meeting.endMillis))
    }

    @Test fun `at start triggers work and changes in lead time invalidate old alarms`() {
        val atStart = settings.copy(leadTimes = setOf(LeadTime.AT_START))
        val trigger = ScheduledAlarm(meeting.key, meeting.beginMillis, LeadTime.AT_START)
        assertTrue(validateTrigger(trigger, meeting, atStart, meeting.beginMillis))
        assertFalse(validateTrigger(trigger, meeting, settings, meeting.beginMillis))
    }

    @Test fun `epoch calculations do not depend on daylight saving time`() {
        val dst = meeting.copy(beginMillis = 1_793_512_800_000L)
        assertEquals(
            1_793_512_740_000L,
            alarmAt(dst, LeadTime.ONE)
        )
    }
}
