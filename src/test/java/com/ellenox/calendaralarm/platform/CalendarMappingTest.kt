package com.ellenox.calendaralarm.platform

import android.provider.CalendarContract.Attendees
import com.ellenox.calendaralarm.domain.DEFAULT_RESPONSES
import com.ellenox.calendaralarm.domain.EventFilter
import com.ellenox.calendaralarm.domain.RepeatFilter
import com.ellenox.calendaralarm.domain.Rsvp
import com.ellenox.calendaralarm.domain.TitleEffect
import com.ellenox.calendaralarm.domain.TitleMatch
import com.ellenox.calendaralarm.domain.TitleMode
import com.ellenox.calendaralarm.domain.TitleRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarMappingTest {
    @Test fun `provider replies map to rsvp choices`() {
        assertEquals(Rsvp.ACCEPTED, rsvpFor(Attendees.ATTENDEE_STATUS_ACCEPTED.toLong()))
        assertEquals(Rsvp.TENTATIVE, rsvpFor(Attendees.ATTENDEE_STATUS_TENTATIVE.toLong()))
        assertEquals(Rsvp.DECLINED, rsvpFor(Attendees.ATTENDEE_STATUS_DECLINED.toLong()))
    }

    @Test fun `missing invited and unknown replies count as no reply`() {
        assertEquals(Rsvp.NO_REPLY, rsvpFor(Attendees.ATTENDEE_STATUS_INVITED.toLong()))
        assertEquals(Rsvp.NO_REPLY, rsvpFor(Attendees.ATTENDEE_STATUS_NONE.toLong()))
        assertEquals(Rsvp.NO_REPLY, rsvpFor(null))
        assertEquals(Rsvp.NO_REPLY, rsvpFor(99))
    }

    @Test fun `series and their moved exceptions repeat`() {
        assertTrue(isRepeating("FREQ=WEEKLY", null, null, null))
        assertTrue(isRepeating(null, "20261216T090000Z", null, null))
        assertTrue(isRepeating(null, null, 42, null))
        assertTrue(isRepeating(null, null, null, "remote-series"))
        assertFalse(isRepeating(null, null, null, null))
        assertFalse(isRepeating("", " ", null, ""))
    }

    @Test fun `occurrences and moved exceptions share their series id`() {
        assertEquals(9L, seriesId(true, 9, null))
        assertEquals(9L, seriesId(true, 20, 9))
        assertNull(seriesId(false, 9, null))
    }

    @Test fun `event filters round trip and tolerate unknown or damaged records`() {
        val filter = EventFilter(setOf(Rsvp.ACCEPTED, Rsvp.DECLINED), RepeatFilter.ONE_TIME)
        assertEquals(7L to filter, decodeEventFilter(encodeEventFilter(7, filter)))
        assertEquals(
            7L to EventFilter(setOf(Rsvp.TENTATIVE)),
            decodeEventFilter("7:TENTATIVE,MAYBE|SOMETIMES")
        )
        assertEquals(7L to EventFilter(DEFAULT_RESPONSES), decodeEventFilter("7:|ANY"))
        assertNull(decodeEventFilter("calendar:ACCEPTED|ANY"))
    }

    @Test fun `title rules keep their order and any typed characters`() {
        val rules = listOf(
            TitleRule(TitleEffect.INCLUDE, TitleMatch.REGEX, "^a|b:c;d,e\\s+ é 📅"),
            TitleRule(TitleEffect.EXCLUDE, TitleMatch.EXACT, "Lunch | break"),
            TitleRule(TitleEffect.INCLUDE, TitleMatch.CONTAINS, "  review ")
        )
        val filter = EventFilter(titleMode = TitleMode.ALL, titleRules = rules)
        assertEquals(7L to filter, decodeEventFilter(encodeEventFilter(7, filter)))
    }

    @Test fun `filters saved before title rules and damaged rules still decode`() {
        assertEquals(
            7L to EventFilter(repeat = RepeatFilter.REPEATING),
            decodeEventFilter("7:ACCEPTED,TENTATIVE,NO_REPLY|REPEATING")
        )
        val damaged = "7:ACCEPTED|ANY|ALL|INCLUDE,REGEX,%%%;SOMETIMES,EXACT,eA;EXCLUDE,EXACT,eA"
        assertEquals(
            listOf(TitleRule(TitleEffect.EXCLUDE, TitleMatch.EXACT, "x")),
            decodeEventFilter(damaged)?.second?.titleRules
        )
    }
}
