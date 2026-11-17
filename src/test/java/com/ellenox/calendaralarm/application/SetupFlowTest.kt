package com.ellenox.calendaralarm.application

import com.ellenox.calendaralarm.domain.AlarmSettings
import com.ellenox.calendaralarm.domain.LeadTime
import com.ellenox.calendaralarm.domain.MeetingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupFlowTest {
    @Test fun `only complete and deferred setup leave onboarding`() {
        SetupStage.entries.forEach { stage ->
            assertEquals(
                stage != SetupStage.COMPLETE && stage != SetupStage.DEFERRED,
                stage.isActive
            )
        }
    }

    @Test fun `calendar selection requires access and an explicit choice`() {
        assertFalse(canContinueSetup(SetupStage.CALENDARS, AlarmAccess(), AlarmSettings()))
        assertFalse(
            canContinueSetup(SetupStage.CALENDARS, AlarmAccess(calendar = true), AlarmSettings())
        )
        val selected = setCalendarEnabled(AlarmSettings(), 7, true)
        assertTrue(canContinueSetup(SetupStage.CALENDARS, AlarmAccess(calendar = true), selected))
    }

    private val readyAccess = AlarmAccess(
        calendar = true,
        notifications = true,
        exact = true,
        unrestrictedBattery = true,
        backgroundActivity = BackgroundActivityAccess.NOT_RESTRICTED
    )

    @Test fun `battery and background restrictions block setup completion`() {
        val selected = setCalendarEnabled(AlarmSettings(), 7, true)
        assertFalse(
            canContinueSetup(
                SetupStage.PERMISSIONS,
                readyAccess.copy(unrestrictedBattery = false),
                selected
            )
        )
        assertFalse(
            canContinueSetup(
                SetupStage.PERMISSIONS,
                readyAccess.copy(backgroundActivity = BackgroundActivityAccess.RESTRICTED),
                selected
            )
        )
        assertTrue(
            canContinueSetup(
                SetupStage.PERMISSIONS,
                readyAccess.copy(backgroundActivity = BackgroundActivityAccess.UNKNOWN),
                selected
            )
        )
    }

    @Test fun `required permissions block completion but full screen is optional`() {
        val settings = setCalendarEnabled(AlarmSettings(), 7, true)
        listOf(
            readyAccess.copy(calendar = false),
            readyAccess.copy(notifications = false),
            readyAccess.copy(exact = false)
        ).forEach { assertFalse(canContinueSetup(SetupStage.PERMISSIONS, it, settings)) }
        assertTrue(
            canContinueSetup(SetupStage.PERMISSIONS, readyAccess, settings)
        )
        assertFalse(
            canContinueSetup(SetupStage.PERMISSIONS, readyAccess, AlarmSettings())
        )
    }

    @Test fun `setup progresses with guarded completion and can go back`() {
        val selected = setCalendarEnabled(AlarmSettings(), 7, true)
        assertEquals(
            SetupStage.CALENDARS,
            nextSetupStage(SetupStage.WELCOME, AlarmAccess(), selected)
        )
        assertEquals(
            SetupStage.CALENDARS,
            nextSetupStage(SetupStage.CALENDARS, AlarmAccess(), selected)
        )
        assertEquals(
            SetupStage.TIMING,
            nextSetupStage(SetupStage.CALENDARS, AlarmAccess(calendar = true), selected)
        )
        assertEquals(
            SetupStage.PERMISSIONS,
            nextSetupStage(SetupStage.TIMING, AlarmAccess(), selected)
        )
        assertEquals(
            SetupStage.COMPLETE,
            nextSetupStage(SetupStage.PERMISSIONS, readyAccess, selected)
        )
        assertEquals(
            SetupStage.PERMISSIONS,
            nextSetupStage(SetupStage.PERMISSIONS, AlarmAccess(), selected)
        )
        assertEquals(SetupStage.CALENDARS, previousSetupStage(SetupStage.TIMING))
        assertEquals(SetupStage.TIMING, previousSetupStage(SetupStage.PERMISSIONS))
        assertEquals(SetupStage.WELCOME, previousSetupStage(SetupStage.CALENDARS))
        assertEquals(SetupStage.WELCOME, previousSetupStage(SetupStage.WELCOME))
        assertEquals(
            SetupStage.DEFERRED,
            nextSetupStage(SetupStage.DEFERRED, AlarmAccess(), selected)
        )
        assertEquals(
            SetupStage.COMPLETE,
            nextSetupStage(SetupStage.COMPLETE, AlarmAccess(), selected)
        )
    }

    @Test fun `new calendars default to all timed events and preserve saved modes`() {
        val selected = setCalendarEnabled(AlarmSettings(), 7, true)
        assertEquals(MeetingMode.ALL_TIMED_EVENTS, selected.calendars[7])
        val meetingsOnly = setCalendarMode(selected, 7, MeetingMode.MEETINGS_ONLY)
        val disabled = setCalendarEnabled(meetingsOnly, 7, false)
        assertEquals(
            MeetingMode.MEETINGS_ONLY,
            setCalendarEnabled(disabled, 7, true).calendars[7]
        )
    }

    @Test fun `editing disabled calendar keeps it off and preserves rule and times`() {
        var settings = setCalendarMode(AlarmSettings(), 7, MeetingMode.ALL_TIMED_EVENTS)
        settings = settings.copy(calendarLeadTimes = mapOf(7L to setOf(LeadTime.DAY)))
        assertFalse(7L in settings.calendars)
        settings = setCalendarEnabled(settings, 7, true)
        assertEquals(MeetingMode.ALL_TIMED_EVENTS, settings.calendars[7])
        settings = setCalendarEnabled(settings, 7, false)
        assertFalse(7L in settings.calendars)
        assertEquals(setOf(LeadTime.DAY), settings.calendarLeadTimes[7])
        assertEquals(
            MeetingMode.ALL_TIMED_EVENTS,
            setCalendarEnabled(settings, 7, true).calendars[7]
        )
        val changed =
            setCalendarMode(setCalendarEnabled(settings, 7, true), 7, MeetingMode.MEETINGS_ONLY)
        assertEquals(MeetingMode.MEETINGS_ONLY, changed.calendars[7])
    }

    @Test fun `time picker supports multiple choices but retains the last choice`() {
        assertEquals(setOf(LeadTime.ONE), toggleAlarmTime(setOf(LeadTime.ONE), LeadTime.ONE))
        val multiple = toggleAlarmTime(setOf(LeadTime.ONE), LeadTime.TEN)
        assertEquals(setOf(LeadTime.ONE, LeadTime.TEN), multiple)
        assertEquals(setOf(LeadTime.TEN), toggleAlarmTime(multiple, LeadTime.ONE))
    }
}
