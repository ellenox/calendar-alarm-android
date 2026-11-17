package com.ellenox.calendaralarm.application

import com.ellenox.calendaralarm.domain.AlarmKey
import com.ellenox.calendaralarm.domain.LeadTime
import com.ellenox.calendaralarm.domain.MeetingInstance
import com.ellenox.calendaralarm.domain.SCHEDULING_HORIZON_MILLIS
import com.ellenox.calendaralarm.domain.ScheduledAlarm
import com.ellenox.calendaralarm.domain.alarmAt
import com.ellenox.calendaralarm.domain.reconcilePlan
import com.ellenox.calendaralarm.domain.validateTrigger
import java.io.IOException
import java.time.Clock
import java.time.Duration
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val SNOOZE_MILLIS = Duration.ofMinutes(1).toMillis()
private const val RETENTION_DAYS = 3L
private const val TEST_DELAY_SECONDS = 5L
private val RETENTION_MILLIS = Duration.ofDays(RETENTION_DAYS).toMillis()
private val TEST_DELAY_MILLIS = Duration.ofSeconds(TEST_DELAY_SECONDS).toMillis()
private val TEST_ALARM_KEY = AlarmKey(0, 0)

class AlarmOperations(
    private val store: AlarmSettingsStore,
    private val calendar: CalendarReader,
    private val scheduler: ExactAlarmScheduler,
    private val access: () -> AlarmAccess,
    private val ringing: RingingOutput,
    private val clock: Clock
) {
    private val mutex = Mutex()

    suspend fun reconcile(): CalendarSnapshot {
        var settings = StoredSettings()
        return try {
            settings = store.read()
            if (!access().calendar) {
                return CalendarSnapshot(
                    settings,
                    issue = AlarmIssue.CALENDAR_ACCESS
                )
            }
            val sources = calendar.calendars()
            val now = clock.millis()
            val meetings = calendar.instances(
                now,
                now + SCHEDULING_HORIZON_MILLIS,
                settings.alarms.calendars.keys
            )
            // Provider I/O must not hold the lock needed by dismiss, snooze, or skip.
            mutex.withLock {
                settings = store.read()
                var issue = access().alarmIssue
                if (issue == AlarmIssue.NONE) {
                    issue = scheduleMeetings(meetings, settings, clock.millis())
                }
                val saved = store.update {
                    it.copy(
                        lastScan = now,
                        issue = if (
                            issue == AlarmIssue.NONE && it.issue == AlarmIssue.PLAYBACK_FAILED
                        ) {
                            it.issue
                        } else {
                            issue
                        },
                        consumed = it.consumed.filterValues { expiry -> expiry > now },
                        snoozes = it.snoozes.filterValues { due -> due > now - RETENTION_MILLIS },
                        skipped = it.skipped.filterValues { expiry -> expiry > now }
                    )
                }
                CalendarSnapshot(saved, sources, meetings, issue)
            }
        } catch (failure: CalendarUnavailable) {
            CalendarSnapshot(settings, issue = failure.issue)
        } catch (_: IOException) {
            CalendarSnapshot(StoredSettings(), issue = AlarmIssue.STORAGE_UNAVAILABLE)
        }
    }

    private fun scheduleMeetings(
        meetings: List<MeetingInstance>,
        settings: StoredSettings,
        now: Long
    ): AlarmIssue {
        var issue = AlarmIssue.NONE
        reconcilePlan(meetings, settings.alarms, now).forEach { alarm ->
            val trigger =
                AlarmTrigger(alarm.key, alarm.atMillis, TriggerKind.MEETING, alarm.leadTime)
            val omitted = trigger.storageKey in settings.consumed ||
                trigger.storageKey in settings.skipped
            if (!omitted) {
                val result = scheduler.schedule(trigger)
                if (result != AlarmIssue.NONE) issue = result
            }
        }
        settings.snoozes.forEach { (key, due) ->
            val trigger = decodeSnooze(key, due)
            if (trigger != null && key !in settings.skipped && due > now - SNOOZE_MILLIS) {
                val result = scheduler.schedule(trigger)
                if (result != AlarmIssue.NONE) issue = result
            }
        }
        return issue
    }

    suspend fun fire(trigger: AlarmTrigger): AlarmIssue = guardStorage {
        val permissions = access()
        if (permissions.alarmIssue != AlarmIssue.NONE) {
            return@guardStorage permissions.alarmIssue
        }
        if (clock.millis() < trigger.atMillis) return@guardStorage AlarmIssue.NONE
        if (trigger.kind == TriggerKind.TEST) {
            return@guardStorage mutex.withLock {
                if (trigger.key != TEST_ALARM_KEY ||
                    store.read().testAlarmAtMillis != trigger.atMillis
                ) {
                    return@withLock AlarmIssue.NONE
                }
                store.update { it.copy(testAlarmAtMillis = null) }
                ringing.start(RingingAlarm(trigger, "Test alarm", clock.millis()))
            }
        }
        if (!permissions.calendar) return@guardStorage AlarmIssue.CALENDAR_ACCESS
        val selected = store.read().alarms.calendars.keys
        val current = calendar.instances(
            trigger.key.instanceBeginMillis,
            trigger.key.instanceBeginMillis + 1,
            selected
        ).firstOrNull { it.key == trigger.key }
        mutex.withLock {
            val settings = store.read()
            if (!valid(trigger, current, settings)) return@withLock AlarmIssue.NONE
            val meeting = requireNotNull(current)
            store.update {
                it.copy(
                    consumed = it.consumed +
                        (trigger.storageKey to (meeting.endMillis + RETENTION_MILLIS)),
                    snoozes = it.snoozes - trigger.storageKey
                )
            }
            ringing.start(
                RingingAlarm(
                    trigger,
                    meeting.title.ifBlank {
                        "Calendar meeting"
                    },
                    meeting.beginMillis
                )
            )
        }
    }

    private fun valid(
        trigger: AlarmTrigger,
        meeting: MeetingInstance?,
        settings: StoredSettings
    ): Boolean {
        if (meeting == null || trigger.storageKey in settings.skipped) return false
        return if (trigger.kind == TriggerKind.SNOOZE) {
            settings.snoozes[trigger.storageKey] == trigger.atMillis &&
                validateTrigger(
                    ScheduledAlarm(
                        meeting.key, alarmAt(meeting, trigger.leadTime), trigger.leadTime
                    ),
                    meeting, settings.alarms, clock.millis()
                )
        } else {
            trigger.storageKey !in settings.consumed && validateTrigger(
                ScheduledAlarm(trigger.key, trigger.atMillis, trigger.leadTime),
                meeting, settings.alarms, clock.millis()
            )
        }
    }

    suspend fun snooze(alarm: RingingAlarm): AlarmIssue = mutex.withLock {
        guardStorage {
            val issue = access().alarmIssue
            if (issue != AlarmIssue.NONE) return@guardStorage issue
            if (alarm.trigger.kind == TriggerKind.TEST) {
                return@guardStorage scheduleTest(store, scheduler, clock.millis() + SNOOZE_MILLIS)
            }
            val trigger = alarm.trigger.copy(
                kind = TriggerKind.SNOOZE,
                atMillis = clock.millis() + SNOOZE_MILLIS
            )
            store.update {
                it.copy(
                    consumed = it.consumed +
                        (trigger.storageKey to (alarm.beginMillis + RETENTION_MILLIS)),
                    snoozes = it.snoozes + (trigger.storageKey to trigger.atMillis)
                )
            }
            val result = scheduler.schedule(trigger)
            if (result != AlarmIssue.NONE) {
                store.update { it.copy(snoozes = it.snoozes - trigger.storageKey) }
            }
            result
        }
    }

    suspend fun dismiss(alarm: RingingAlarm): AlarmIssue = mutex.withLock {
        guardStorage {
            // The active test was already consumed; an older action must not cancel a new test.
            if (alarm.trigger.kind == TriggerKind.TEST) return@guardStorage AlarmIssue.NONE
            store.update {
                it.copy(
                    consumed = it.consumed +
                        (alarm.trigger.storageKey to (alarm.beginMillis + RETENTION_MILLIS)),
                    snoozes = it.snoozes - alarm.trigger.storageKey
                )
            }
            scheduler.cancel(alarm.trigger.copy(kind = TriggerKind.SNOOZE))
            AlarmIssue.NONE
        }
    }

    suspend fun skip(trigger: AlarmTrigger): AlarmIssue = mutex.withLock {
        guardStorage {
            val expiry = trigger.key.instanceBeginMillis + RETENTION_MILLIS
            store.update {
                it.copy(
                    skipped = it.skipped + (trigger.storageKey to expiry),
                    snoozes = it.snoozes - trigger.storageKey
                )
            }
            scheduler.cancel(trigger.copy(kind = TriggerKind.MEETING))
            scheduler.cancel(trigger.copy(kind = TriggerKind.SNOOZE))
            AlarmIssue.NONE
        }
    }

    suspend fun restore(trigger: AlarmTrigger): AlarmIssue = mutex.withLock {
        guardStorage {
            store.update { it.copy(skipped = it.skipped - trigger.storageKey) }
            AlarmIssue.NONE
        }
    }

    suspend fun testAlarm(): AlarmIssue = mutex.withLock {
        guardStorage {
            val issue = access().alarmIssue
            if (issue != AlarmIssue.NONE) return@guardStorage issue
            scheduleTest(store, scheduler, clock.millis() + TEST_DELAY_MILLIS)
        }
    }

    private suspend fun guardStorage(action: suspend () -> AlarmIssue): AlarmIssue = try {
        action()
    } catch (failure: CalendarUnavailable) {
        failure.issue
    } catch (_: IOException) {
        AlarmIssue.STORAGE_UNAVAILABLE
    }
}

private suspend fun scheduleTest(
    store: AlarmSettingsStore,
    scheduler: ExactAlarmScheduler,
    atMillis: Long
): AlarmIssue {
    val trigger = AlarmTrigger(TEST_ALARM_KEY, atMillis, TriggerKind.TEST)
    // One stable PendingIntent slot plus a persisted due token makes old test broadcasts safe.
    store.update { it.copy(testAlarmAtMillis = atMillis) }
    val result = scheduler.schedule(trigger)
    if (result != AlarmIssue.NONE) {
        store.update { it.copy(testAlarmAtMillis = null) }
        scheduler.cancel(trigger)
    }
    return result
}

fun decodeSnooze(key: String, due: Long): AlarmTrigger? {
    val parts = key.split(':').map { it.toLongOrNull() }
    if (parts.size != ALARM_KEY_PARTS) return null
    val event = parts[0]
    val begin = parts[1]
    val lead = LeadTime.entries.find { it.minutes.toLong() == parts[2] }
    return if (event == null || begin == null || lead == null) {
        null
    } else {
        AlarmTrigger(AlarmKey(event, begin), due, TriggerKind.SNOOZE, lead)
    }
}
