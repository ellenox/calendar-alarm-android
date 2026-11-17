package com.ellenox.calendaralarm.application

import com.ellenox.calendaralarm.domain.AlarmSettings
import com.ellenox.calendaralarm.domain.LeadTime
import com.ellenox.calendaralarm.domain.MeetingMode

enum class Appearance { SYSTEM, LIGHT, DARK }

enum class Destination { ALARMS, CALENDARS, SETTINGS }

enum class AlarmPreview { CLOSED, RINGING, SNOOZED }

data class PreviewState(
    val settings: AlarmSettings =
        AlarmSettings(
            mapOf(1L to MeetingMode.ALL_TIMED_EVENTS, 2L to MeetingMode.ALL_TIMED_EVENTS)
        ),
    val destination: Destination = Destination.ALARMS,
    val alarm: AlarmPreview = AlarmPreview.CLOSED,
    val healthVisible: Boolean = false,
    val appearance: Appearance = Appearance.SYSTEM
)

sealed interface PreviewAction {
    data class SetAppearance(val appearance: Appearance) : PreviewAction
    data class SetSettings(val settings: AlarmSettings) : PreviewAction
    data class ToggleCalendar(val id: Long) : PreviewAction
    data class SetMode(val id: Long, val mode: MeetingMode) : PreviewAction
    data class SetLeadTime(val leadTime: LeadTime) : PreviewAction
    data class Navigate(val destination: Destination) : PreviewAction
    data object ShowHealth : PreviewAction
    data object HideHealth : PreviewAction
    data object PreviewAlarm : PreviewAction
    data object Snooze : PreviewAction
    data object Dismiss : PreviewAction
}

fun reduce(state: PreviewState, action: PreviewAction): PreviewState = when (action) {
    is PreviewAction.SetAppearance -> state.copy(appearance = action.appearance)
    is PreviewAction.SetSettings -> state.copy(settings = action.settings)
    is PreviewAction.ToggleCalendar -> {
        val calendars = state.settings.calendars
        val updated = if (action.id in calendars) {
            calendars - action.id
        } else {
            calendars + (action.id to MeetingMode.ALL_TIMED_EVENTS)
        }
        state.copy(settings = state.settings.copy(calendars = updated))
    }
    is PreviewAction.SetMode -> {
        if (action.id !in state.settings.calendars) {
            state
        } else {
            state.copy(
                settings = state.settings.copy(
                    calendars = state.settings.calendars + (action.id to action.mode)
                )
            )
        }
    }
    is PreviewAction.SetLeadTime -> state.copy(
        settings = state.settings.copy(leadTimes = setOf(action.leadTime))
    )
    is PreviewAction.Navigate -> state.copy(destination = action.destination)
    PreviewAction.ShowHealth -> state.copy(healthVisible = true)
    PreviewAction.HideHealth -> state.copy(healthVisible = false)
    PreviewAction.PreviewAlarm -> state.copy(alarm = AlarmPreview.RINGING)
    PreviewAction.Snooze -> state.copy(alarm = AlarmPreview.SNOOZED)
    PreviewAction.Dismiss -> state.copy(alarm = AlarmPreview.CLOSED)
}
