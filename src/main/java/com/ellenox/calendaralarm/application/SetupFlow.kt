package com.ellenox.calendaralarm.application

import com.ellenox.calendaralarm.domain.AlarmSettings
import com.ellenox.calendaralarm.domain.EventFilter
import com.ellenox.calendaralarm.domain.LeadTime
import com.ellenox.calendaralarm.domain.MeetingMode
import com.ellenox.calendaralarm.domain.Rsvp

enum class SetupAction { NEXT, BACK, DEFER, RESUME }

enum class SetupStage { WELCOME, CALENDARS, TIMING, PERMISSIONS, COMPLETE, DEFERRED }

val SetupStage.isActive: Boolean
    get() = this !in setOf(SetupStage.COMPLETE, SetupStage.DEFERRED)

fun canContinueSetup(stage: SetupStage, access: AlarmAccess, settings: AlarmSettings): Boolean =
    when (stage) {
        SetupStage.CALENDARS -> access.calendar && settings.calendars.isNotEmpty()
        SetupStage.PERMISSIONS ->
            access.calendar && access.notifications && access.exact && access.unrestrictedBattery &&
                access.backgroundActivity != BackgroundActivityAccess.RESTRICTED &&
                settings.calendars.isNotEmpty()
        else -> true
    }

fun nextSetupStage(stage: SetupStage, access: AlarmAccess, settings: AlarmSettings): SetupStage {
    if (!canContinueSetup(stage, access, settings)) return stage
    return when (stage) {
        SetupStage.WELCOME -> SetupStage.CALENDARS
        SetupStage.CALENDARS -> SetupStage.TIMING
        SetupStage.TIMING -> SetupStage.PERMISSIONS
        SetupStage.PERMISSIONS -> SetupStage.COMPLETE
        else -> stage
    }
}

fun previousSetupStage(stage: SetupStage): SetupStage = when (stage) {
    SetupStage.PERMISSIONS -> SetupStage.TIMING
    SetupStage.TIMING -> SetupStage.CALENDARS
    else -> SetupStage.WELCOME
}

fun setCalendarEnabled(settings: AlarmSettings, id: Long, enabled: Boolean): AlarmSettings {
    val mode = settings.calendars[id] ?: settings.calendarModes[id] ?: MeetingMode.ALL_TIMED_EVENTS
    return settings.copy(
        calendars = if (enabled) settings.calendars + (id to mode) else settings.calendars - id,
        calendarModes = settings.calendarModes + (id to mode)
    )
}

fun setCalendarMode(settings: AlarmSettings, id: Long, mode: MeetingMode): AlarmSettings =
    settings.copy(
        calendars = if (id in settings.calendars) {
            settings.calendars + (id to mode)
        } else {
            settings.calendars
        },
        calendarModes = settings.calendarModes + (id to mode)
    )

fun toggleAlarmTime(selected: Set<LeadTime>, time: LeadTime): Set<LeadTime> = when {
    time !in selected -> selected + time
    selected.size > 1 -> selected - time
    else -> selected
}

fun setEventFilter(settings: AlarmSettings, id: Long, filter: EventFilter): AlarmSettings =
    settings.copy(
        eventFilters = if (filter == EventFilter()) {
            settings.eventFilters - id
        } else {
            settings.eventFilters + (id to filter)
        }
    )

fun toggleResponse(selected: Set<Rsvp>, response: Rsvp): Set<Rsvp> = when {
    response !in selected -> selected + response
    selected.size > 1 -> selected - response
    else -> selected
}
