package com.ellenox.calendaralarm.application

import com.ellenox.calendaralarm.domain.AlarmKey
import com.ellenox.calendaralarm.domain.LeadTime
import com.ellenox.calendaralarm.domain.MeetingInstance
import com.ellenox.calendaralarm.domain.SCHEDULING_HORIZON_MILLIS
import com.ellenox.calendaralarm.domain.ScheduledAlarm
import com.ellenox.calendaralarm.domain.alarmAt
import com.ellenox.calendaralarm.domain.excludedByCalendar
import com.ellenox.calendaralarm.domain.missedBeforeUnlock
import com.ellenox.calendaralarm.domain.missedPlan
import com.ellenox.calendaralarm.domain.reconcilePlan
import java.io.IOException
import java.time.Clock
import java.time.Duration
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val QUICK_RETENTION_MILLIS = Duration.ofHours(1).toMillis()
private val SNOOZE_MILLIS = Duration.ofMinutes(1).toMillis()
private const val RETENTION_DAYS = 3L
private const val TEST_DELAY_SECONDS = 5L
internal val RETENTION_MILLIS = Duration.ofDays(RETENTION_DAYS).toMillis()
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
    private val reconciliationMutex = Mutex()

    suspend fun saveQuick(original: AlarmTrigger?, due: Long?, label: String): QuickResult =
        mutex.withLock {
            var saved = false
            val issue = guardStorage {
                val current = store.read()
                val old = original?.let { current.quick(it) }
                if (original != null && old == null) return@guardStorage AlarmIssue.NONE
                if (due != null && due <= clock.millis()) return@guardStorage AlarmIssue.NONE
                val replacement = due?.let {
                    old?.copy(
                        atMillis = it,
                        label = label.trim(),
                        revision = old.revision + 1,
                        snoozed = false
                    )
                        ?: QuickAlarm(it, label.trim())
                }
                val result = store.update { it.replaceQuick(old, replacement) }
                saved = true
                old?.let { scheduler.cancel(it.trigger) }
                if (replacement == null || result.masterPaused ||
                    replacement.trigger.storageKey in result.skipped
                ) {
                    AlarmIssue.NONE
                } else {
                    scheduleQuickIfAllowed(scheduler, replacement.trigger, access())
                }
            }
            QuickResult(saved, issue)
        }

    suspend fun setMasterPaused(paused: Boolean): AlarmIssue = mutex.withLock {
        guardStorage {
            val settings = store.read()
            if (settings.masterPaused == paused) return@guardStorage AlarmIssue.NONE
            if (paused) {
                ringing.stopAll()
                store.update {
                    // Only a successful rearm may clear a canceled future checkpoint.
                    it.copy(
                        masterPaused = true,
                        canceled = it.canceled + it.armed.mapValues { (_, due) ->
                            maxOf(clock.millis(), due) + RETENTION_MILLIS
                        },
                        armed = emptyMap(),
                        testAlarmAtMillis = null
                    )
                }
                trackedTriggers(settings).forEach(scheduler::cancel)
                settings.quickAlarms.forEach { scheduler.cancel(it.trigger) }
                settings.testAlarmAtMillis?.let {
                    scheduler.cancel(AlarmTrigger(TEST_ALARM_KEY, it, TriggerKind.TEST))
                }
            } else {
                val now = clock.millis()
                store.update {
                    it.withoutExpiredQuick(now).copy(
                        masterPaused = false,
                        resumedAtMillis = now,
                        snoozes = it.snoozes.filterValues { due -> due > now }
                    )
                }
            }
            AlarmIssue.NONE
        }
    }

    suspend fun reconcile(): CalendarSnapshot = reconciliationMutex.withLock {
        var settings = StoredSettings()
        var quickIssue = AlarmIssue.NONE
        try {
            mutex.withLock {
                val now = clock.millis()
                settings = store.pruneQuick(now - QUICK_RETENTION_MILLIS)
                quickIssue = scheduleQuick(scheduler, settings, now, access().alarmIssue)
            }
            if (!access().calendar) {
                return@withLock CalendarSnapshot(
                    settings,
                    issue = AlarmIssue.CALENDAR_ACCESS,
                    quickIssue = quickIssue
                )
            }
            val sources = calendar.calendars()
            val now = clock.millis()
            val availableCalendars = sources.map { it.id }.toSet()
            val instances = calendar.instances(
                now,
                now + SCHEDULING_HORIZON_MILLIS,
                settings.alarms.calendars.keys.intersect(availableCalendars)
            )
            val trackedEvents = trackedTriggers(settings).map { it.key.eventId }.toSet()
            val eventCalendars = calendar.eventCalendars(trackedEvents)
            // Provider I/O must not hold the lock needed by dismiss, snooze, or skip.
            mutex.withLock {
                settings = store.read()
                val selectedCalendars = settings.alarms.calendars.keys.intersect(availableCalendars)
                val revokedEvents = trackedEvents.filterTo(mutableSetOf()) {
                    eventCalendars[it] !in selectedCalendars
                }
                val meetings = instances.filter {
                    it.calendarId in selectedCalendars && it.eventId !in revokedEvents
                }
                val revoked = trackedTriggers(settings).filter { it.key.eventId in revokedEvents }
                revoked.forEach(scheduler::cancel)
                // A broadcast that was already queued can arrive after cancellation.
                val revokedCheckpoints = revoked.associate {
                    it.storageKey to (maxOf(now, it.key.instanceBeginMillis) + RETENTION_MILLIS)
                }
                val canceledSnoozes =
                    cancelExcludedAlarms(scheduler, meetings, settings) + revokedCheckpoints.keys
                val withdrawn =
                    revokedCheckpoints + cancelMutedAlarms(scheduler, meetings, settings, now)
                var issue = access().alarmIssue
                var armed: Map<String, Long>? = null
                if (!settings.masterPaused && issue == AlarmIssue.NONE) {
                    val scheduled = scheduleMeetings(
                        scheduler,
                        meetings,
                        settings.copy(snoozes = settings.snoozes - canceledSnoozes),
                        clock.millis()
                    )
                    issue = scheduled.issue
                    armed = scheduled.armed
                }
                val saved = store.update {
                    it.withoutExpired(now).copy(
                        lastScan = now,
                        issue = issue.preservingPlaybackFailure(it.issue),
                        canceled = it.canceled.filterValues { expiry -> expiry > now } +
                            withdrawn - armed.orEmpty().keys,
                        snoozes = (it.snoozes - canceledSnoozes)
                            .filterValues { due -> due > now - RETENTION_MILLIS },
                        armed = armed ?: (settings.armed - withdrawn.keys)
                    )
                }
                CalendarSnapshot(saved, sources, meetings, issue, quickIssue)
            }
        } catch (failure: CalendarUnavailable) {
            CalendarSnapshot(settings, issue = failure.issue, quickIssue = quickIssue)
        } catch (_: IOException) {
            CalendarSnapshot(StoredSettings(), issue = AlarmIssue.STORAGE_UNAVAILABLE)
        }
    }

    /**
     * Re-arms the last reconciled checkpoints and snoozes without reading the calendar.
     *
     * AlarmManager forgets every alarm on reboot, and Calendar Provider stays locked until the
     * first unlock. Restoring the saved plan lets alarms ring before then; the next calendar
     * reconciliation cancels deleted events, occurrences reported as cancelled and occurrences
     * the calendar's event filters exclude.
     */
    suspend fun restoreArmed(): AlarmIssue = mutex.withLock {
        guardStorage {
            val access = access().alarmIssue
            if (access != AlarmIssue.NONE) return@guardStorage access
            val settings = store.read()
            if (settings.masterPaused) return@guardStorage AlarmIssue.NONE
            val now = clock.millis()
            var issue = scheduleQuick(scheduler, settings, now)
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
                val settings = store.read()
                if (settings.masterPaused || trigger.key != TEST_ALARM_KEY ||
                    settings.testAlarmAtMillis != trigger.atMillis
                ) {
                    return@withLock AlarmIssue.NONE
                }
                store.update { it.copy(testAlarmAtMillis = null) }
                ringing.start(RingingAlarm(trigger, "Test alarm", clock.millis(), settings.sound))
            }
        }
        mutex.withLock {
            val settings = store.read()
            if (settings.masterPaused || trigger.atMillis <= settings.resumedAtMillis) {
                return@withLock AlarmIssue.NONE
            }
            val key = trigger.storageKey
            if (trigger.kind == TriggerKind.QUICK) {
                return@withLock fireQuick(store, settings, trigger, ringing)
            }
            val pending = if (trigger.kind == TriggerKind.SNOOZE) {
                settings.snoozes[key] == trigger.atMillis
            } else {
                key !in settings.consumed && key !in settings.canceled
            }
            if (!pending || offScope(settings, trigger) != null) return@withLock AlarmIssue.NONE
            val begin = trigger.key.instanceBeginMillis
            store.update {
                it.copy(
                    consumed = it.consumed + (key to (begin + RETENTION_MILLIS)),
                    snoozes = it.snoozes - key
                )
            }
            ringing.start(RingingAlarm(trigger, "Calendar meeting", begin, settings.sound))
        }
    }

    suspend fun snooze(alarm: RingingAlarm): AlarmIssue = mutex.withLock {
        guardStorage {
            val settings = store.read()
            if (settings.masterPaused) return@guardStorage AlarmIssue.NONE
            val issue = access().alarmIssue
            if (issue != AlarmIssue.NONE) return@guardStorage issue
            if (alarm.trigger.kind == TriggerKind.TEST) {
                return@guardStorage scheduleTest(store, scheduler, clock.millis() + SNOOZE_MILLIS)
            }
            if (alarm.trigger.kind == TriggerKind.QUICK) {
                val quick = QuickAlarm(
                    clock.millis() + SNOOZE_MILLIS,
                    alarm.title,
                    alarm.trigger.key.eventId,
                    alarm.trigger.key.instanceBeginMillis + 1,
                    snoozed = true
                )
                store.update { it.copy(quickAlarms = it.quickAlarms + quick) }
                val result = scheduler.schedule(quick.trigger)
                if (result != AlarmIssue.NONE) {
                    store.update { it.copy(quickAlarms = it.quickAlarms - quick) }
                }
                return@guardStorage result
            }
            if (offScope(settings, alarm.trigger) != null) {
                return@guardStorage AlarmIssue.NONE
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
            if (alarm.trigger.kind in setOf(TriggerKind.TEST, TriggerKind.QUICK)) {
                return@guardStorage AlarmIssue.NONE
            }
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

    suspend fun skip(
        trigger: AlarmTrigger,
        scope: OffScope = OffScope.ALARM,
        seriesId: Long? = null
    ): AlarmIssue = mutex.withLock {
        guardStorage {
            if (scope != OffScope.ALARM) {
                return@guardStorage mute(
                    store,
                    scheduler,
                    AlarmOff(trigger, scope, seriesId),
                    clock.millis()
                )
            }
            if (trigger.kind == TriggerKind.QUICK) {
                if (store.read().quick(trigger) != null) {
                    store.update {
                        it.copy(
                            skipped = it.skipped + (trigger.storageKey to Long.MAX_VALUE)
                        )
                    }
                    scheduler.cancel(trigger)
                }
                return@guardStorage AlarmIssue.NONE
            }
            val expiry = trigger.key.instanceBeginMillis + RETENTION_MILLIS
            store.update {
                it.copy(
                    skipped = it.skipped + (trigger.storageKey to expiry),
                    // Keep a future snooze visible for Undo while delivery is blocked.
                    snoozes = it.snoozes.filterNot { (key, due) ->
                        key == trigger.storageKey && due <= clock.millis()
                    }
                )
            }
            scheduler.cancel(trigger.copy(kind = TriggerKind.MEETING))
            scheduler.cancel(trigger.copy(kind = TriggerKind.SNOOZE))
            AlarmIssue.NONE
        }
    }

    suspend fun restore(
        trigger: AlarmTrigger,
        scope: OffScope = OffScope.ALARM,
        seriesId: Long? = null
    ): AlarmIssue = mutex.withLock {
        guardStorage {
            if (scope != OffScope.ALARM) {
                return@guardStorage unmute(
                    store,
                    AlarmOff(trigger, scope, seriesId),
                    clock.millis()
                )
            }
            val key = trigger.storageKey
            if (trigger.kind == TriggerKind.QUICK) {
                val current = store.read()
                if (current.quick(trigger) == null) return@guardStorage AlarmIssue.NONE
                store.update { it.copy(skipped = it.skipped - key) }
                val ready = !current.masterPaused && trigger.atMillis > clock.millis()
                return@guardStorage if (ready) {
                    scheduleQuickIfAllowed(scheduler, trigger, access())
                } else {
                    AlarmIssue.NONE
                }
            }
            store.update {
                val due = it.snoozes[key]
                val expired = key in it.skipped && due != null && due <= clock.millis()
                it.copy(
                    skipped = it.skipped - key,
                    snoozes = if (expired) it.snoozes - key else it.snoozes
                )
            }
            AlarmIssue.NONE
        }
    }

    suspend fun testAlarm(): AlarmIssue = mutex.withLock {
        guardStorage {
            if (store.read().masterPaused) return@guardStorage AlarmIssue.NONE
            val issue = access().alarmIssue
            if (issue != AlarmIssue.NONE) return@guardStorage issue
            scheduleTest(store, scheduler, clock.millis() + TEST_DELAY_MILLIS)
        }
    }
}

private fun scheduleMeetings(
    scheduler: ExactAlarmScheduler,
    meetings: List<MeetingInstance>,
    settings: StoredSettings,
    now: Long
): Scheduled {
    var issue = AlarmIssue.NONE
    val armed = mutableMapOf<String, Long>()
    // A missed checkpoint keeps its past time, so AlarmManager delivers it immediately and
    // the consumed marker still guarantees a single ring.
    val missed = missedPlan(pendingArmed(settings), meetings, settings.alarms, now)
    val series = seriesLookup(meetings)
    (reconcilePlan(meetings, settings.alarms, now) + missed).forEach { alarm ->
        val trigger =
            AlarmTrigger(alarm.key, alarm.atMillis, TriggerKind.MEETING, alarm.leadTime)
        val omitted = trigger.atMillis <= settings.resumedAtMillis ||
            trigger.storageKey in settings.consumed ||
            offScope(settings, trigger, series(trigger.key)) != null
        if (!omitted) {
            val result = scheduler.schedule(trigger)
            if (result == AlarmIssue.NONE) {
                armed[trigger.storageKey] = trigger.atMillis
            } else {
                issue = result
            }
        }
    }
    val snoozeIssue = scheduleSnoozes(scheduler, settings, now, series)
    return Scheduled(if (snoozeIssue == AlarmIssue.NONE) issue else snoozeIssue, armed)
}

private suspend fun guardStorage(action: suspend () -> AlarmIssue): AlarmIssue = try {
    action()
} catch (failure: CalendarUnavailable) {
    failure.issue
} catch (_: IOException) {
    AlarmIssue.STORAGE_UNAVAILABLE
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

private fun cancelExcludedAlarms(
    scheduler: ExactAlarmScheduler,
    meetings: List<MeetingInstance>,
    settings: StoredSettings
): Set<String> = buildSet {
    val snoozes = settings.snoozes
    for (meeting in meetings) {
        if (!excludedByCalendar(meeting, settings.alarms)) continue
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
    now: Long,
    series: (AlarmKey) -> Long? = { it.eventId }
): AlarmIssue {
    var issue = AlarmIssue.NONE
    settings.snoozes.forEach { (key, due) ->
        val trigger = decodeSnooze(key, due)
        val on = trigger != null && offScope(settings, trigger, series(trigger.key)) == null
        if (trigger != null && on && due > now - SNOOZE_MILLIS) {
            val result = scheduler.schedule(trigger)
            if (result != AlarmIssue.NONE) issue = result
        }
    }
    return issue
}

internal fun trackedTriggers(settings: StoredSettings): List<AlarmTrigger> =
    settings.armed.mapNotNull { (key, due) -> decodeTrigger(key, due, TriggerKind.MEETING) } +
        settings.snoozes.mapNotNull { (key, due) -> decodeSnooze(key, due) }

/** Saved armed checkpoints that have not rung and were not skipped. */
private fun pendingArmed(settings: StoredSettings): List<ScheduledAlarm> =
    settings.armed.mapNotNull { (key, atMillis) ->
        if (key in settings.consumed) return@mapNotNull null
        decodeTrigger(key, atMillis, TriggerKind.MEETING)
            ?.takeIf { offScope(settings, it) == null }
            ?.let { ScheduledAlarm(it.key, it.atMillis, it.leadTime) }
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

private fun AlarmIssue.preservingPlaybackFailure(previous: AlarmIssue): AlarmIssue =
    if (this == AlarmIssue.NONE && previous == AlarmIssue.PLAYBACK_FAILED) previous else this
