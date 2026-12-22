package com.ellenox.calendaralarm.platform

import android.database.MatrixCursor
import android.provider.CalendarContract
import androidx.test.platform.app.InstrumentationRegistry
import com.ellenox.calendaralarm.application.AlarmTrigger
import com.ellenox.calendaralarm.application.TriggerKind
import com.ellenox.calendaralarm.domain.AlarmKey
import com.ellenox.calendaralarm.domain.LeadTime
import com.ellenox.calendaralarm.domain.Rsvp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarBoundaryTest {
    @Test
    fun providerColumnsMapToMeetingPolicy() {
        MatrixCursor(instanceColumns).use { cursor ->
            cursor.addRow(
                arrayOf<Any?>(
                    1L, 2L, 3L, 4L, "Invented fixture", 0, CalendarContract.Events.STATUS_CANCELED,
                    CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED, 1,
                    null, null, 99L, null
                )
            )
            cursor.moveToFirst()
            val meeting = readInstance(cursor)
            assertEquals(1L, meeting.eventId)
            assertEquals(2L, meeting.calendarId)
            assertTrue(meeting.cancelled)
            assertEquals(Rsvp.DECLINED, meeting.response)
            assertTrue(meeting.repeats)
            assertTrue(meeting.hasAttendeeData)
            assertFalse(meeting.allDay)
        }
    }

    @Test
    fun absentAttendeeMetadataIsConservative() {
        MatrixCursor(instanceColumns).use { cursor ->
            cursor.addRow(
                arrayOf<Any?>(1L, 2L, 3L, 4L, null, 1, null, null, null, null, null, null, null)
            )
            cursor.moveToFirst()
            val meeting = readInstance(cursor)
            assertTrue(meeting.allDay)
            assertFalse(meeting.hasAttendeeData)
            assertEquals("", meeting.title)
            assertEquals(Rsvp.NO_REPLY, meeting.response)
            assertFalse(meeting.repeats)
        }
    }

    @Test
    fun pendingIntentsDistinguishOffsetsOccurrencesAndLargeIds() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val scheduler = DeviceAlarms(context)
        val trigger =
            AlarmTrigger(
                AlarmKey(999_000_000L, 4_000_000_000_000L),
                4_000_000_000_000L,
                TriggerKind.MEETING
            )
        val original = scheduler.pending(trigger)
        val variants = listOf(
            trigger.copy(key = trigger.key.copy(eventId = trigger.key.eventId + (1L shl 32))),
            trigger.copy(
                key = trigger.key.copy(instanceBeginMillis = trigger.key.instanceBeginMillis + 1)
            ),
            trigger.copy(leadTime = LeadTime.TEN),
            trigger.copy(kind = TriggerKind.SNOOZE)
        ).map { scheduler.pending(it) }
        try {
            assertEquals(original, scheduler.pending(trigger))
            assertEquals(original, scheduler.pending(trigger.copy(atMillis = trigger.atMillis + 1)))
            variants.forEach { assertNotEquals(original, it) }
        } finally {
            original.cancel()
            variants.forEach { it.cancel() }
        }
    }
}
