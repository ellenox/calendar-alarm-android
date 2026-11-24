package com.ellenox.calendaralarm.application

import com.ellenox.calendaralarm.domain.AlarmKey
import com.ellenox.calendaralarm.domain.LeadTime
import com.ellenox.calendaralarm.domain.MeetingInstance
import com.ellenox.calendaralarm.domain.SCHEDULING_HORIZON_MILLIS
import com.ellenox.calendaralarm.domain.ScheduledAlarm
import com.ellenox.calendaralarm.domain.alarmAt
import com.ellenox.calendaralarm.domain.missedBeforeUnlock
import com.ellenox.calendaralarm.domain.missedPlan
import com.ellenox.calendaralarm.domain.reconcilePlan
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
                val canceledSnoozes =
                    cancelCanceledOrDeclinedAlarms(scheduler, meetings, settings.snoozes)
                var issue = access().alarmIssue
                var armed: Map<String, Long>? = null
                if (issue == AlarmIssue.NONE) {
                    val scheduled = scheduleMeetings(
                        meetings,
                        settings.copy(snoozes = settings.snoozes - canceledSnoozes),
                        clock.millis()
                    )
                    issue = scheduled.issue
                    armed = scheduled.armed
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
                        snoozes = (it.snoozes - canceledSnoozes)
                            .filterValues { due -> due > now - RETENTION_MILLIS },
                        skipped = it.skipped.filterValues { expiry -> expiry > now },
                        armed = armed ?: it.armed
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
    ): Scheduled {
        var issue = AlarmIssue.NONE
        val armed = mutableMapOf<String, Long>()
        // A missed checkpoint keeps its past time, so AlarmManager delivers it immediately and
        // the consumed marker still guarantees a single ring.
        val missed = missedPlan(pendingArmed(settings), meetings, settings.alarms, now)
        (reconcilePlan(meetings, settings.alarms, now) + missed).forEach { alarm ->
            val trigger =
                AlarmTrigger(alarm.key, alarm.atMillis, TriggerKind.MEETING, alarm.leadTime)
            val omitted = trigger.storageKey in settings.consumed ||
                trigger.storageKey in settings.skipped
            if (!omitted) {
                val result = scheduler.schedule(trigger)
                if (result == AlarmIssue.NONE) {
                    armed[trigger.storageKey] = trigger.atMillis
                } else {
                    issue = result
                }
            }
        }
        val snoozeIssue = scheduleSnoozes(scheduler, settings, now)
        return Scheduled(if (snoozeIssue == AlarmIssue.NONE) issue else snoozeIssue, armed)
    }

    /**
     * Re-arms the last reconciled checkpoints and snoozes without reading the calendar.
     *
     * AlarmManager forgets every alarm on reboot, and Calendar Provider stays locked until the
     * first unlock. Restoring the saved plan lets alarms ring before then; the next calendar
     * reconciliation still cancels anything that was moved, cancelled, or declined meanwhile.
     */
    suspend fun restoreArmed(): AlarmIssue = mutex.withLock {
        guardStorage {
            val access = access().alarmIssue
            if (access != AlarmIssue.NONE) return@guardStorage access
            val settings = store.read()
            val now = clock.millis()
            var issue = AlarmIssue.NONE
            val pending = pendingArmed(settings)
            (pending.filter { it.atMillis >= now } + missedBeforeUnlock(pending, now)).forEach {
                val trigger = AlarmTrigger(it.key, it.atMillis, TriggerKind.MEETING, it.leadTime)
                val result = scheduler.schedule(trigger)
                if (result != AlarmIssue.NONE) issue = result
            }
            val snoozeIssue = scheduleSnoozes(scheduler, settings, now)
            if (snoozeIssue == AlarmIssue.NONE) issue else snoozeIssue
        }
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
        mutex.withLock {
            val settings = store.read()
            val key = trigger.storageKey
            val pending = if (trigger.kind == TriggerKind.SNOOZE) {
                settings.snoozes[key] == trigger.atMillis
            } else {
                key !in settings.consumed
            }
            if (!pending || key in settings.skipped) return@withLock AlarmIssue.NONE
            val begin = trigger.key.instanceBeginMillis
            store.update {
                it.copy(
                    consumed = it.consumed + (key to (begin + RETENTION_MILLIS)),
                    snoozes = it.snoozes - key
                )
            }
            ringing.start(RingingAlarm(trigger, "Calendar meeting", begin))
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

private fun cancelCanceledOrDeclinedAlarms(
    scheduler: ExactAlarmScheduler,
    meetings: List<MeetingInstance>,
    snoozes: Map<String, Long>
): Set<String> = buildSet {
    for (meeting in meetings) {
        if (!meeting.cancelled && !meeting.declined) continue
        // A checkpoint can still be armed with a lead time that was since changed.
        for (lead in LeadTime.entries) {
            val trigger = AlarmTrigger(
                meeting.key,
                alarmAt(meeting, lead),
                TriggerKind.MEETING,
                lead
            )
            scheduler.cancel(trigger)
            val due = snoozes[trigger.storageKey] ?: continue
            scheduler.cancel(trigger.copy(kind = TriggerKind.SNOOZE, atMillis = due))
            add(trigger.storageKey)
        }
    }
}

private fun scheduleSnoozes(
    scheduler: ExactAlarmScheduler,
    settings: StoredSettings,
    now: Long
): AlarmIssue {
    var issue = AlarmIssue.NONE
    settings.snoozes.forEach { (key, due) ->
        val trigger = decodeSnooze(key, due)
        if (trigger != null && key !in settings.skipped && due > now - SNOOZE_MILLIS) {
            val result = scheduler.schedule(trigger)
            if (result != AlarmIssue.NONE) issue = result
        }
    }
    return issue
}

/** Saved armed checkpoints that have not rung and were not skipped. */
private fun pendingArmed(settings: StoredSettings): List<ScheduledAlarm> =
    settings.armed.mapNotNull { (key, atMillis) ->
        if (key in settings.consumed || key in settings.skipped) return@mapNotNull null
        decodeTrigger(key, atMillis, TriggerKind.MEETING)?.let {
            ScheduledAlarm(it.key, it.atMillis, it.leadTime)
        }
    }

private data class Scheduled(val issue: AlarmIssue, val armed: Map<String, Long>)

fun decodeSnooze(key: String, due: Long): AlarmTrigger? =
    decodeTrigger(key, due, TriggerKind.SNOOZE)

private fun decodeTrigger(key: String, atMillis: Long, kind: TriggerKind): AlarmTrigger? {
    val parts = key.split(':').map { it.toLongOrNull() }
    if (parts.size != ALARM_KEY_PARTS) return null
    val event = parts[0]
    val begin = parts[1]
    val lead = LeadTime.entries.find { it.minutes.toLong() == parts[2] }
    return if (event == null || begin == null || lead == null) {
        null
    } else {
        AlarmTrigger(AlarmKey(event, begin), atMillis, kind, lead)
    }
}
