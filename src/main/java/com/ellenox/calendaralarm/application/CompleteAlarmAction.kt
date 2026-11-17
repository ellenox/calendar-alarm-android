package com.ellenox.calendaralarm.application

// Both controls mean "stop the noise now". A failed snooze must be reported, not keep ringing.
suspend fun completeAlarmAction(
    alarm: RingingAlarm,
    snooze: Boolean,
    operations: AlarmOperations,
    stop: suspend (RingingAlarm) -> Boolean
): AlarmIssue {
    if (!stop(alarm)) return AlarmIssue.NONE
    return if (snooze) operations.snooze(alarm) else operations.dismiss(alarm)
}
