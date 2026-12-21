package com.ellenox.calendaralarm.domain

enum class MeetingMode { MEETINGS_ONLY, ALL_TIMED_EVENTS }

enum class LeadTime(val minutes: Int) {
    AT_START(0),
    ONE(1),
    TWO(2),
    FIVE(5),
    TEN(10),
    THIRTY(30),
    HOUR(60),
    DAY(1440),
    TWO_DAYS(2880)
}

data class AlarmSettings(
    val calendars: Map<Long, MeetingMode> = emptyMap(),
    val leadTimes: Set<LeadTime> = setOf(LeadTime.ONE),
    val calendarLeadTimes: Map<Long, Set<LeadTime>> = emptyMap(),
    val calendarModes: Map<Long, MeetingMode> = emptyMap(),
    val eventFilters: Map<Long, EventFilter> = emptyMap()
) {
    val leadTime: LeadTime get() = leadTimes.minBy { it.minutes }
}

fun alertTimes(settings: AlarmSettings, calendarId: Long): Set<LeadTime> =
    settings.calendarLeadTimes[calendarId] ?: settings.leadTimes

data class MeetingInstance(
    val eventId: Long,
    val calendarId: Long,
    val beginMillis: Long,
    val endMillis: Long,
    val title: String,
    val allDay: Boolean = false,
    val cancelled: Boolean = false,
    val response: Rsvp = Rsvp.NO_REPLY,
    val hasAttendeeData: Boolean = true,
    val seriesId: Long? = null
) {
    val key: AlarmKey get() = AlarmKey(eventId, beginMillis)
    val repeats: Boolean get() = seriesId != null
}

data class AlarmKey(val eventId: Long, val instanceBeginMillis: Long) {
    val value: String get() = "$eventId:$instanceBeginMillis"
}

data class ScheduledAlarm(
    val key: AlarmKey,
    val atMillis: Long,
    val leadTime: LeadTime = LeadTime.ONE
)

private const val MILLIS_PER_MINUTE = 60_000L
const val SCHEDULING_HORIZON_MILLIS: Long = 7L * 24 * 60 * MILLIS_PER_MINUTE

fun qualifies(meeting: MeetingInstance, settings: AlarmSettings, nowMillis: Long): Boolean =
    meeting.beginMillis > nowMillis && eligible(meeting, settings, nowMillis)

private fun eligible(meeting: MeetingInstance, settings: AlarmSettings, nowMillis: Long): Boolean {
    val mode = settings.calendars[meeting.calendarId] ?: return false
    return !meeting.allDay && !meeting.cancelled &&
        meeting.endMillis > nowMillis && meeting.endMillis > meeting.beginMillis &&
        (mode == MeetingMode.ALL_TIMED_EVENTS || meeting.hasAttendeeData) &&
        passesEventFilter(meeting, eventFilter(settings, meeting.calendarId))
}

fun alarmAt(meeting: MeetingInstance, leadTime: LeadTime): Long =
    meeting.beginMillis - leadTime.minutes * MILLIS_PER_MINUTE

fun reconcilePlan(
    meetings: List<MeetingInstance>,
    settings: AlarmSettings,
    nowMillis: Long
): List<ScheduledAlarm> = meetings.asSequence()
    .filter { qualifies(it, settings, nowMillis) }
    .filter { it.beginMillis <= nowMillis + SCHEDULING_HORIZON_MILLIS }
    .flatMap { meeting ->
        alertTimes(settings, meeting.calendarId).map { lead ->
            ScheduledAlarm(meeting.key, alarmAt(meeting, lead), lead)
        }
    }
    .filter { it.atMillis >= nowMillis }
    .distinctBy { it.key to it.leadTime }
    .sortedWith(compareBy<ScheduledAlarm> { it.atMillis }.thenBy { it.key.eventId })
    .toList()

/**
 * Armed checkpoints whose time passed without delivery, such as while the phone was off or the
 * OS kept the app from starting after a reboot. Only the most recent one per occurrence replays,
 * so a long outage does not ring a burst of stale alerts. Checkpoints never armed are not
 * replayed: adding a lead time that has already passed does not ring.
 */
fun missedPlan(
    armed: List<ScheduledAlarm>,
    meetings: List<MeetingInstance>,
    settings: AlarmSettings,
    nowMillis: Long
): List<ScheduledAlarm> = latestPerOccurrence(
    armed.filter { alarm ->
        alarm.atMillis < nowMillis && meetings.any { meeting ->
            meeting.key == alarm.key && eligible(meeting, settings, nowMillis) &&
                alarm.leadTime in alertTimes(settings, meeting.calendarId) &&
                alarmAt(meeting, alarm.leadTime) == alarm.atMillis
        }
    }
)

/**
 * The locked-device form of [missedPlan]. The calendar is unreadable before first unlock, so a
 * missed checkpoint replays only while its occurrence has not started yet.
 */
fun missedBeforeUnlock(armed: List<ScheduledAlarm>, nowMillis: Long): List<ScheduledAlarm> =
    latestPerOccurrence(
        armed.filter { it.atMillis < nowMillis && it.key.instanceBeginMillis > nowMillis }
    )

private fun latestPerOccurrence(alarms: List<ScheduledAlarm>): List<ScheduledAlarm> =
    alarms.groupBy { it.key }.values.map { checkpoints -> checkpoints.maxBy { it.atMillis } }
        .sortedWith(compareBy<ScheduledAlarm> { it.atMillis }.thenBy { it.key.eventId })

fun validateTrigger(
    trigger: ScheduledAlarm,
    current: MeetingInstance?,
    settings: AlarmSettings,
    nowMillis: Long
): Boolean {
    if (current == null || current.key != trigger.key) return false
    return eligible(current, settings, nowMillis) &&
        trigger.leadTime in alertTimes(settings, current.calendarId) &&
        alarmAt(current, trigger.leadTime) == trigger.atMillis && nowMillis >= trigger.atMillis
}
