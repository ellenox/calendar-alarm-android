package com.ellenox.calendaralarm.application

import com.ellenox.calendaralarm.domain.AlarmSettings
import com.ellenox.calendaralarm.domain.LeadTime
import com.ellenox.calendaralarm.domain.MeetingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewStateTest {
    @Test fun `shared fixture screens can edit settings and appearance`() {
        val settings = AlarmSettings(leadTimes = setOf(LeadTime.TEN, LeadTime.ONE))
        val state = reduce(PreviewState(), PreviewAction.SetSettings(settings))
        assertEquals(settings, state.settings)
        assertEquals(
            Appearance.DARK,
            reduce(state, PreviewAction.SetAppearance(Appearance.DARK)).appearance
        )
    }

    @Test fun `calendar selection toggles and defaults to all timed events`() {
        val initial = PreviewState(settings = AlarmSettings())
        val selected = reduce(initial, PreviewAction.ToggleCalendar(1))
        assertEquals(MeetingMode.ALL_TIMED_EVENTS, selected.settings.calendars[1])
        assertFalse(
            reduce(selected, PreviewAction.ToggleCalendar(1)).settings.calendars.containsKey(1)
        )
    }

    @Test fun `policy can only change a selected calendar`() {
        val initial = PreviewState(settings = AlarmSettings())
        assertEquals(
            initial,
            reduce(initial, PreviewAction.SetMode(1, MeetingMode.MEETINGS_ONLY))
        )
        val selected = reduce(initial, PreviewAction.ToggleCalendar(1))
        val changed = reduce(selected, PreviewAction.SetMode(1, MeetingMode.MEETINGS_ONLY))
        assertEquals(MeetingMode.MEETINGS_ONLY, changed.settings.calendars[1])
    }

    @Test fun `lead time and navigation are explicit state changes`() {
        val state = reduce(PreviewState(), PreviewAction.SetLeadTime(LeadTime.FIVE))
        assertEquals(LeadTime.FIVE, state.settings.leadTime)
        assertEquals(
            Destination.CALENDARS,
            reduce(state, PreviewAction.Navigate(Destination.CALENDARS)).destination
        )
        assertTrue(reduce(state, PreviewAction.ShowHealth).healthVisible)
        assertFalse(
            reduce(state.copy(healthVisible = true), PreviewAction.HideHealth).healthVisible
        )
    }

    @Test fun `alarm preview supports dismiss snooze and restart without scheduling real alarms`() {
        val ringing = reduce(PreviewState(), PreviewAction.PreviewAlarm)
        assertEquals(AlarmPreview.RINGING, ringing.alarm)
        assertEquals(AlarmPreview.SNOOZED, reduce(ringing, PreviewAction.Snooze).alarm)
        val dismissed = reduce(ringing, PreviewAction.Dismiss)
        assertEquals(AlarmPreview.CLOSED, dismissed.alarm)
        assertEquals(AlarmPreview.RINGING, reduce(dismissed, PreviewAction.PreviewAlarm).alarm)
    }
}
