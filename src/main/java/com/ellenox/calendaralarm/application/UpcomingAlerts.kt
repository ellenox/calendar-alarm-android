package com.ellenox.calendaralarm.application

import com.ellenox.calendaralarm.domain.reconcilePlan

// Include skipped checkpoints so the user can undo a skip while it is still in the future.
fun upcomingAlerts(snapshot: CalendarSnapshot, now: Long): List<AlarmTrigger> {
    val settings = snapshot.settings
    val meetings = reconcilePlan(snapshot.meetings, settings.alarms, now).map {
        AlarmTrigger(it.key, it.atMillis, TriggerKind.MEETING, it.leadTime)
    }.filter { it.storageKey !in settings.consumed }
    val snoozes = settings.snoozes.mapNotNull { (key, due) -> decodeSnooze(key, due) }
        .filter { alarm ->
            alarm.atMillis >= now && snapshot.meetings.any { it.key == alarm.key }
        }
    val quick = settings.quickAlarms.filter { it.atMillis > now }.map { it.trigger }
    return (meetings + snoozes + quick).sortedWith(compareBy({ it.atMillis }, { it.storageKey }))
}
