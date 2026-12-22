package com.ellenox.calendaralarm.application

import com.ellenox.calendaralarm.domain.AlarmKey
import com.ellenox.calendaralarm.domain.AlarmSettings
import com.ellenox.calendaralarm.domain.EventFilter
import com.ellenox.calendaralarm.domain.LeadTime
import com.ellenox.calendaralarm.domain.MeetingInstance
import com.ellenox.calendaralarm.domain.MeetingMode
import com.ellenox.calendaralarm.domain.RepeatFilter
import com.ellenox.calendaralarm.domain.Rsvp
import com.ellenox.calendaralarm.domain.Rsvp.DECLINED
import com.ellenox.calendaralarm.domain.TitleEffect
import com.ellenox.calendaralarm.domain.TitleMatch
import com.ellenox.calendaralarm.domain.TitleRule
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmOperationsTest {
    private val now = 1_800_000_000_000L
    private val meeting = MeetingInstance(9, 5, now + 60_000, now + 3_600_000, "Invented meeting")
    private val store = MemorySettings()
    private val reader = MemoryCalendar()
    private val scheduler = MemoryScheduler()
    private val rings = mutableListOf<RingingAlarm>()
    private var access = AlarmAccess(true, true, true, true)
    private var clockMillis = now
    private val clock = object : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = Clock.fixed(instant(), zone)
        override fun instant(): Instant = Instant.ofEpochMilli(clockMillis)
    }
    private val engine = AlarmOperations(
        store,
        reader,
        scheduler,
        { access },
        object : RingingOutput {
            override suspend fun stopAll() = rings.clear()
            override suspend fun start(alarm: RingingAlarm): AlarmIssue {
                rings += alarm
                return AlarmIssue.NONE
            }
        },
        clock
    )

    private fun selected() {
        store.value = StoredSettings(AlarmSettings(mapOf(5L to MeetingMode.MEETINGS_ONLY)))
        reader.rows = listOf(meeting)
    }

    @Test fun `resume excludes checkpoints due through resume and keeps later alarms`() = runTest {
        selected()
        reader.rows = listOf(meeting, meeting.copy(eventId = 10, beginMillis = now + 120_000))
        engine.reconcile()
        val missed = scheduler.scheduled.values.first()
        engine.setMasterPaused(true)
        engine.setMasterPaused(false)
        engine.setMasterPaused(false)
        engine.reconcile()
        engine.fire(missed)
        assertTrue(rings.isEmpty())
        assertEquals(10L, scheduler.scheduled.values.single().key.eventId)
    }

    @Test fun `canceled future broadcast stays invalid unless rearmed on resume`() = runTest {
        selected()
        reader.rows = listOf(meeting.copy(beginMillis = now + 120_000))
        engine.reconcile()
        val old = scheduler.scheduled.values.single()
        engine.setMasterPaused(true)
        reader.rows = emptyList()
        engine.setMasterPaused(false)
        engine.reconcile()
        clockMillis = old.atMillis
        engine.fire(old)
        assertTrue(rings.isEmpty())
    }

    @Test fun `master pause preserves skips and edits across scans and boot`() = runTest {
        selected()
        reader.rows = (1L..3L).map { meeting.copy(eventId = it, beginMillis = now + 120_000) }
        engine.reconcile()
        val (first, second, third) = scheduler.scheduled.values.sortedBy { it.key.eventId }
        engine.skip(first)
        engine.skip(second)
        engine.testAlarm()
        engine.setMasterPaused(true)
        engine.setMasterPaused(true)
        engine.restore(second)
        engine.skip(third)
        assertTrue(engine.reconcile().settings.masterPaused)
        engine.restoreArmed()
        engine.testAlarm()
        assertTrue(scheduler.scheduled.isEmpty())
        engine.setMasterPaused(false)
        engine.reconcile()
        assertEquals(listOf(second), scheduler.scheduled.values.toList())
        assertEquals(setOf(first.storageKey, third.storageKey), store.value.skipped.keys)
    }

    @Test fun `pause silences alarms and blocks late delivery after resume`() = runTest {
        selected()
        engine.reconcile()
        val trigger = scheduler.scheduled.values.single()
        engine.fire(trigger)
        val active = rings.single()
        engine.snooze(active)
        val snooze = scheduler.scheduled.values.first { it.kind == TriggerKind.SNOOZE }
        engine.testAlarm()
        val test = scheduler.scheduled.values.first { it.kind == TriggerKind.TEST }
        engine.setMasterPaused(true)
        assertTrue(rings.isEmpty())
        engine.snooze(active)
        assertTrue(scheduler.scheduled.isEmpty())
        clockMillis = snooze.atMillis + 1
        val stale = trigger.copy(key = meeting.copy(eventId = 55).key)
        engine.fire(stale)
        engine.fire(snooze)
        engine.fire(test)
        assertTrue(rings.isEmpty())
        engine.setMasterPaused(false)
        engine.reconcile()
        engine.fire(stale)
        engine.fire(snooze)
        engine.fire(test)
        assertTrue(rings.isEmpty())
        assertTrue(scheduler.scheduled.isEmpty())
    }

    @Test fun `future snooze can be restored while paused`() = runTest {
        selected()
        engine.reconcile()
        engine.fire(scheduler.scheduled.values.single())
        engine.snooze(rings.single())
        val snooze = scheduler.scheduled.values.first { it.kind == TriggerKind.SNOOZE }
        engine.skip(snooze)
        engine.setMasterPaused(true)
        engine.restore(snooze)
        engine.reconcile()
        assertTrue(scheduler.scheduled.isEmpty())
        engine.setMasterPaused(false)
        engine.reconcile()
        assertEquals(snooze, scheduler.scheduled.values.single())
    }

    @Test fun `reconcile records armed checkpoints except consumed and skipped ones`() = runTest {
        selected()
        val later = meeting.copy(eventId = 10, beginMillis = now + 120_000)
        val skipped = meeting.copy(eventId = 11, beginMillis = now + 180_000)
        reader.rows = listOf(meeting, later, skipped)
        val consumedKey = AlarmTrigger(later.key, now + 60_000, TriggerKind.MEETING).storageKey
        val skippedKey = AlarmTrigger(skipped.key, now + 120_000, TriggerKind.MEETING).storageKey
        store.value = store.value.copy(
            consumed = mapOf(consumedKey to now + 1_000_000),
            skipped = mapOf(skippedKey to now + 1_000_000)
        )
        engine.reconcile()
        val armedKey = AlarmTrigger(meeting.key, now, TriggerKind.MEETING).storageKey
        assertEquals(mapOf(armedKey to now), store.value.armed)
    }

    @Test fun `restore re-arms saved checkpoints and snoozes without the calendar`() = runTest {
        selected()
        engine.reconcile()
        val snoozeKey = "12:${now + 600_000}:1"
        val consumedKey = "13:${now + 600_000}:1"
        store.value = store.value.copy(
            armed = store.value.armed + mapOf(
                consumedKey to now + 540_000,
                // Already started: the locked calendar cannot tell whether it is still running.
                "14:${now - 1}:1" to now - 60_001
            ),
            consumed = mapOf(consumedKey to now + 1_000_000),
            snoozes = mapOf(snoozeKey to now + 60_000)
        )
        // A reboot drops every AlarmManager alarm and the provider is locked until unlock.
        scheduler.scheduled.clear()
        reader.failure = true
        assertEquals(AlarmIssue.NONE, engine.restoreArmed())
        assertEquals(
            setOf(
                AlarmTrigger(meeting.key, now, TriggerKind.MEETING),
                decodeSnooze(snoozeKey, now + 60_000)
            ),
            scheduler.scheduled.values.toSet()
        )
    }

    @Test fun `restore reports unavailable exact alarms instead of arming`() = runTest {
        selected()
        engine.reconcile()
        scheduler.scheduled.clear()
        access = access.copy(exact = false)
        assertEquals(AlarmIssue.EXACT_ALARMS, engine.restoreArmed())
        assertTrue(scheduler.scheduled.isEmpty())
    }

    @Test fun `an armed alarm missed while the app could not run rings once late`() = runTest {
        selected()
        engine.reconcile()
        val trigger = AlarmTrigger(meeting.key, now, TriggerKind.MEETING)
        // Reboot: AlarmManager forgot the alarm and the app only runs again after it was due.
        scheduler.scheduled.clear()
        clockMillis = now + 30_000
        engine.reconcile()
        assertEquals(trigger, scheduler.scheduled[trigger.identity])
        assertEquals(AlarmIssue.NONE, engine.fire(trigger))
        assertEquals(1, rings.size)
        scheduler.scheduled.clear()
        engine.reconcile()
        assertNull(scheduler.scheduled[trigger.identity])
    }

    @Test fun `a lead time added after it passed is not replayed`() = runTest {
        selected()
        clockMillis = now + 30_000
        store.value = store.value.copy(
            alarms = store.value.alarms.copy(leadTimes = setOf(LeadTime.ONE, LeadTime.AT_START))
        )
        engine.reconcile()
        assertEquals(
            setOf(meeting.beginMillis),
            scheduler.scheduled.values.map { it.atMillis }.toSet()
        )
    }

    @Test fun `restore before unlock replays a missed alarm until its meeting starts`() = runTest {
        selected()
        engine.reconcile()
        val trigger = AlarmTrigger(meeting.key, now, TriggerKind.MEETING)
        scheduler.scheduled.clear()
        reader.failure = true
        clockMillis = now + 30_000
        assertEquals(AlarmIssue.NONE, engine.restoreArmed())
        assertEquals(trigger, scheduler.scheduled[trigger.identity])
        scheduler.scheduled.clear()
        clockMillis = meeting.beginMillis
        assertEquals(AlarmIssue.NONE, engine.restoreArmed())
        assertTrue(scheduler.scheduled.isEmpty())
    }

    @Test fun `snooze silences the current alarm even when scheduling fails`() = runTest {
        selected()
        scheduler.issue = AlarmIssue.SCHEDULING_FAILED
        val alarm = RingingAlarm(
            AlarmTrigger(meeting.key, now, TriggerKind.MEETING),
            meeting.title,
            meeting.beginMillis
        )
        var stopped = false
        val result = completeAlarmAction(alarm, true, engine) {
            stopped = true
            true
        }
        assertTrue(stopped)
        assertEquals(AlarmIssue.SCHEDULING_FAILED, result)
        assertTrue(store.value.snoozes.isEmpty())
    }

    @Test fun `snooze stops before scheduling and ignores a second tap`() = runTest {
        selected()
        val alarm = RingingAlarm(
            AlarmTrigger(meeting.key, now, TriggerKind.MEETING),
            meeting.title,
            meeting.beginMillis
        )
        assertEquals(
            AlarmIssue.NONE,
            completeAlarmAction(alarm, true, engine) {
                assertTrue(scheduler.scheduled.isEmpty())
                true
            }
        )
        scheduler.scheduled.clear()
        assertEquals(AlarmIssue.NONE, completeAlarmAction(alarm, true, engine) { false })
        assertTrue(scheduler.scheduled.isEmpty())
    }

    @Test fun `dismiss uses the same immediate stop path`() = runTest {
        selected()
        val alarm = RingingAlarm(
            AlarmTrigger(meeting.key, now, TriggerKind.MEETING),
            meeting.title,
            meeting.beginMillis
        )
        var stopped = false
        assertEquals(
            AlarmIssue.NONE,
            completeAlarmAction(alarm, false, engine) {
                stopped = true
                true
            }
        )
        assertTrue(stopped)
        assertTrue(alarm.trigger.storageKey in store.value.consumed)
    }

    @Test fun `skip persists without skipping other checkpoints`() = runTest {
        selected()
        store.value = store.value.copy(
            alarms = store.value.alarms.copy(leadTimes = setOf(LeadTime.ONE, LeadTime.AT_START))
        )
        val trigger = AlarmTrigger(meeting.key, now, TriggerKind.MEETING)
        engine.reconcile()
        assertEquals(AlarmIssue.NONE, engine.skip(trigger))
        engine.reconcile()
        engine.fire(trigger)
        assertTrue(rings.isEmpty())
        assertEquals(LeadTime.AT_START, scheduler.scheduled.values.single().leadTime)
        assertTrue(trigger.storageKey in store.value.skipped)
        assertFalse(store.value.toString().contains(meeting.title))
        assertEquals(AlarmIssue.NONE, engine.restore(trigger))
        engine.reconcile()
        assertEquals(2, scheduler.scheduled.size)
    }

    @Test fun `skipping a snooze cancels it and prevents its stale delivery`() = runTest {
        selected()
        val trigger = AlarmTrigger(meeting.key, now, TriggerKind.SNOOZE)
        store.value = store.value.copy(snoozes = mapOf(trigger.storageKey to now))
        engine.reconcile()
        engine.skip(trigger)
        engine.fire(trigger)
        assertTrue(rings.isEmpty())
        assertTrue(store.value.snoozes.isEmpty())
        assertTrue(scheduler.scheduled.isEmpty())
    }

    @Test fun `undo re-arms only a future skipped snooze and stale actions cannot replace it`() =
        runTest {
            selected()
            val trigger = AlarmTrigger(meeting.key, now, TriggerKind.MEETING)
            val alarm = RingingAlarm(trigger, meeting.title, meeting.beginMillis)
            engine.snooze(alarm)
            val pending = scheduler.scheduled.values.single()
            engine.skip(pending)
            engine.snooze(alarm)
            val snapshot = engine.reconcile()
            assertTrue(scheduler.scheduled.isEmpty())
            assertEquals(listOf(pending), upcomingAlerts(snapshot, now))
            engine.restore(pending)
            engine.reconcile()
            assertEquals(pending, scheduler.scheduled.values.single())
            engine.skip(pending)
            clockMillis = pending.atMillis + 1
            engine.restore(pending)
            engine.reconcile()
            engine.fire(pending)
            assertTrue(rings.isEmpty())
        }

    @Test fun `slow calendar scan does not block dismiss or snooze`() = runTest {
        selected()
        val blocked = CompletableDeferred<Unit>()
        reader.gate = blocked
        val scan = launch { engine.reconcile() }
        yield()
        val alarm =
            RingingAlarm(
                AlarmTrigger(meeting.key, now, TriggerKind.MEETING),
                meeting.title,
                meeting.beginMillis
            )
        var finished = false
        val action = launch {
            assertEquals(AlarmIssue.NONE, engine.snooze(alarm))
            assertEquals(AlarmIssue.NONE, engine.dismiss(alarm))
            finished = true
        }
        yield()
        try {
            assertTrue("Alarm controls must not wait for calendar queries", finished)
        } finally {
            blocked.complete(Unit)
            scan.join()
            action.join()
        }
    }

    @Test fun `new installation selects no calendars and schedules nothing`() = runTest {
        reader.rows = listOf(meeting)
        assertTrue(engine.reconcile().settings.alarms.calendars.isEmpty())
        assertTrue(scheduler.scheduled.isEmpty())
    }

    @Test fun `only selected calendars are queried and scheduling is idempotent`() = runTest {
        selected()
        engine.reconcile()
        engine.reconcile()
        assertEquals(setOf(5L), reader.requested)
        assertEquals(1, scheduler.scheduled.size)
        assertEquals(now, scheduler.scheduled.values.single().atMillis)
    }

    @Test fun `scan cancels alarms and snoozes for canceled or declined meetings`() = runTest {
        for (changed in listOf(meeting.copy(cancelled = true), meeting.copy(response = DECLINED))) {
            selected()
            val other = meeting.copy(eventId = 10)
            reader.rows = listOf(meeting, other)
            store.value = store.value.copy(
                alarms = store.value.alarms.copy(
                    leadTimes = setOf(LeadTime.ONE, LeadTime.AT_START)
                )
            )
            engine.reconcile()
            val trigger = scheduler.scheduled.values.first { it.key == meeting.key }
            engine.snooze(RingingAlarm(trigger, meeting.title, meeting.beginMillis))
            assertEquals(5, scheduler.scheduled.size)

            reader.rows = listOf(changed, other)
            engine.reconcile()
            val remaining = scheduler.scheduled.values.map { it.key }
            assertEquals(listOf(other.key, other.key), remaining)
            assertTrue(store.value.snoozes.isEmpty())
        }
    }

    @Test fun `deleted events lose alarms and snoozes`() = runTest {
        selected()
        val other = meeting.copy(eventId = 10)
        reader.rows = listOf(meeting, other)
        store.value = store.value.copy(
            alarms = store.value.alarms.copy(leadTimes = setOf(LeadTime.ONE, LeadTime.AT_START))
        )
        engine.reconcile()
        val trigger = AlarmTrigger(meeting.key, now, TriggerKind.MEETING)
        engine.snooze(RingingAlarm(trigger, meeting.title, meeting.beginMillis))
        val deletedTriggers = scheduler.scheduled.values.filter { it.key == meeting.key }
        assertEquals(3, deletedTriggers.size)

        reader.rows = listOf(other)
        reader.deletedEventIds = setOf(meeting.eventId)
        repeat(2) { assertEquals(AlarmIssue.NONE, engine.reconcile().issue) }

        assertEquals(listOf(other.key, other.key), scheduler.scheduled.values.map { it.key })
        assertEquals(2, store.value.armed.size)
        assertTrue(store.value.snoozes.isEmpty())
        clockMillis = meeting.beginMillis
        deletedTriggers.forEach { engine.fire(it) }
        assertTrue(rings.isEmpty())
    }

    @Test fun `lost calendar access clears only that calendar and allows rearming`() = runTest {
        selected()
        val other = meeting.copy(eventId = 10, calendarId = 6)
        reader.rows = listOf(meeting, other)
        val bothCalendars = mapOf(5L to MeetingMode.MEETINGS_ONLY, 6L to MeetingMode.MEETINGS_ONLY)
        store.value = store.value.copy(alarms = AlarmSettings(bothCalendars))
        engine.reconcile()
        val trigger = AlarmTrigger(meeting.key, now, TriggerKind.MEETING)
        reader.sources = listOf(CalendarSource(6, "Other", "Local"))

        engine.reconcile()
        assertEquals(other.key, scheduler.scheduled.values.single().key)
        engine.fire(trigger)
        assertTrue(rings.isEmpty())

        reader.sources = listOf(CalendarSource(5, "Example", "Local"), reader.sources.single())
        engine.reconcile()
        assertEquals(
            setOf(meeting.key, other.key),
            scheduler.scheduled.values.map { it.key }.toSet()
        )
        engine.snooze(RingingAlarm(trigger, meeting.title, meeting.beginMillis))

        store.value = store.value.copy(alarms = AlarmSettings(bothCalendars - 5L))
        engine.reconcile()
        assertEquals(other.key, scheduler.scheduled.values.single().key)
        assertTrue(store.value.snoozes.isEmpty())
    }

    @Test fun `an armed meeting rings once when its calendar instance is gone`() = runTest {
        selected()
        engine.reconcile()
        val trigger = scheduler.scheduled.values.single()
        reader.rows = emptyList()
        engine.fire(trigger)
        engine.fire(trigger)
        assertEquals(trigger, rings.single().trigger)
    }

    @Test fun `permission and provider failures are actionable and do not schedule`() = runTest {
        selected()
        access = access.copy(calendar = false)
        assertEquals(AlarmIssue.CALENDAR_ACCESS, engine.reconcile().issue)
        access = access.copy(calendar = true, notifications = false)
        assertEquals(AlarmIssue.NOTIFICATIONS, engine.reconcile().issue)
        access = access.copy(notifications = true, exact = false)
        assertEquals(AlarmIssue.EXACT_ALARMS, engine.reconcile().issue)
        access = access.copy(exact = true)
        reader.failure = true
        assertEquals(AlarmIssue.PROVIDER_UNAVAILABLE, engine.reconcile().issue)
        assertTrue(scheduler.scheduled.isEmpty())
    }

    @Test fun `scheduling and storage failures never claim armed alarms`() = runTest {
        selected()
        scheduler.issue = AlarmIssue.SCHEDULING_FAILED
        assertEquals(AlarmIssue.SCHEDULING_FAILED, engine.reconcile().issue)
        store.failure = true
        assertEquals(AlarmIssue.STORAGE_UNAVAILABLE, engine.reconcile().issue)
    }

    @Test fun `snooze replaces its single pending trigger and survives another scan`() = runTest {
        selected()
        val alarm =
            RingingAlarm(
                AlarmTrigger(meeting.key, now, TriggerKind.MEETING),
                meeting.title,
                meeting.beginMillis
            )
        assertEquals(AlarmIssue.NONE, engine.snooze(alarm))
        assertEquals(AlarmIssue.NONE, engine.snooze(alarm))
        assertEquals(1, scheduler.scheduled.size)
        assertEquals(TriggerKind.SNOOZE, scheduler.scheduled.values.single().kind)
        assertEquals(now + 60_000, scheduler.scheduled.values.single().atMillis)
        engine.reconcile()
        assertEquals(1, scheduler.scheduled.size)
        assertTrue(store.value.consumed.containsKey(alarm.trigger.storageKey))
    }

    @Test fun `early and unregistered snooze triggers do not ring`() = runTest {
        selected()
        engine.fire(AlarmTrigger(meeting.key, now + 60_000, TriggerKind.SNOOZE))
        engine.fire(AlarmTrigger(meeting.key, now, TriggerKind.SNOOZE))
        assertTrue(rings.isEmpty())
    }

    @Test fun `meeting and snooze use the sound selected at delivery`() = runTest {
        selected()
        store.update { it.copy(sound = AlarmSound.BELL) }
        engine.fire(AlarmTrigger(meeting.key, now, TriggerKind.MEETING))
        assertEquals(AlarmSound.BELL, rings.single().sound)
        engine.snooze(rings.single())
        val snooze = scheduler.scheduled.values.single { it.kind == TriggerKind.SNOOZE }
        store.update { it.copy(sound = AlarmSound.CHIME) }
        clockMillis = snooze.atMillis
        engine.fire(snooze)
        assertEquals(AlarmSound.CHIME, rings.last().sound)
    }

    @Test fun `test alarm uses exact path without needing calendar access`() = runTest {
        access = access.copy(calendar = false)
        assertEquals(AlarmIssue.NONE, engine.testAlarm())
        val trigger = scheduler.scheduled.values.single()
        assertEquals(TriggerKind.TEST, trigger.kind)
        assertTrue(trigger.atMillis > now)
        store.update { it.copy(sound = AlarmSound.BELL) }
        clockMillis = trigger.atMillis
        engine.fire(trigger)
        engine.fire(trigger)
        assertEquals("Test alarm", rings.single().title)
        assertEquals(AlarmSound.BELL, rings.single().sound)
    }

    @Test fun `repeated test requests replace one pending alarm`() = runTest {
        assertEquals(AlarmIssue.NONE, engine.testAlarm())
        clockMillis += 200
        assertEquals(AlarmIssue.NONE, engine.testAlarm())
        assertEquals(1, scheduler.scheduled.size)
        assertEquals(clockMillis + 5_000, scheduler.scheduled.values.single().atMillis)
    }

    @Test fun `replaced and legacy test broadcasts are harmless`() = runTest {
        engine.testAlarm()
        val previous = scheduler.scheduled.values.single()
        clockMillis += 200
        engine.testAlarm()
        val replacement = scheduler.scheduled.values.single()
        clockMillis = replacement.atMillis
        engine.fire(previous)
        engine.fire(previous.copy(key = AlarmKey(0, now)))
        assertTrue(rings.isEmpty())
        engine.fire(replacement)
        engine.fire(replacement)
        assertEquals(1, rings.size)
    }

    @Test fun `failed test reschedule clears its slot and ignores old broadcasts`() = runTest {
        engine.testAlarm()
        val previous = scheduler.scheduled.values.single()
        scheduler.issue = AlarmIssue.SCHEDULING_FAILED
        clockMillis += 200
        assertEquals(AlarmIssue.SCHEDULING_FAILED, engine.testAlarm())
        clockMillis = previous.atMillis + 200
        engine.fire(previous)
        assertTrue(rings.isEmpty())
        assertTrue(scheduler.scheduled.isEmpty())
    }

    @Test fun `test snooze has one replacement and stale dismiss cannot cancel it`() = runTest {
        engine.testAlarm()
        val trigger = scheduler.scheduled.values.single()
        clockMillis = trigger.atMillis
        engine.fire(trigger)
        val alarm = rings.single()
        engine.snooze(alarm)
        val snoozed = scheduler.scheduled.values.single()
        assertEquals(clockMillis + 60_000, snoozed.atMillis)
        engine.dismiss(alarm)
        engine.fire(trigger)
        assertEquals(1, rings.size)
        clockMillis = snoozed.atMillis
        engine.fire(snoozed)
        engine.fire(snoozed)
        assertEquals(2, rings.size)
    }

    @Test fun `duplicate meeting broadcasts delivered concurrently ring once`() = runTest {
        selected()
        val trigger = AlarmTrigger(meeting.key, now, TriggerKind.MEETING)
        repeat(8) { launch { engine.fire(trigger) } }
        yield()
        assertEquals(1, rings.size)
    }

    @Test fun `failed snooze does not leave a pending retry`() = runTest {
        selected()
        scheduler.issue = AlarmIssue.SCHEDULING_FAILED
        val alarm = RingingAlarm(
            AlarmTrigger(meeting.key, now, TriggerKind.MEETING),
            meeting.title,
            meeting.beginMillis
        )
        assertEquals(AlarmIssue.SCHEDULING_FAILED, engine.snooze(alarm))
        assertTrue(store.value.snoozes.isEmpty())
    }

    @Test fun `pending snooze rings once without a calendar instance`() = runTest {
        selected()
        val trigger = AlarmTrigger(meeting.key, now, TriggerKind.SNOOZE)
        store.value = store.value.copy(snoozes = mapOf(trigger.storageKey to now))
        reader.rows = emptyList()
        engine.fire(trigger)
        engine.fire(trigger)
        assertEquals(1, rings.size)
    }

    @Test fun `one delivered checkpoint does not suppress the next checkpoint`() = runTest {
        selected()
        val later = meeting.copy(beginMillis = now + 600_000)
        reader.rows = listOf(later)
        store.value = store.value.copy(
            alarms = store.value.alarms.copy(leadTimes = setOf(LeadTime.TEN, LeadTime.ONE))
        )
        engine.fire(AlarmTrigger(later.key, now, TriggerKind.MEETING, LeadTime.TEN))
        engine.reconcile()
        assertEquals(1, rings.size)
        assertEquals(LeadTime.ONE, scheduler.scheduled.values.single().leadTime)
    }

    @Test fun `malformed snooze records are rejected`() {
        listOf("", "1", "1:2", "x:2:1", "1:x:1", "1:2:99", "1:2:1:4").forEach {
            assertNull(decodeSnooze(it, now))
        }
    }

    @Test fun `successful scan does not erase a playback failure`() = runTest {
        selected()
        store.value = store.value.copy(issue = AlarmIssue.PLAYBACK_FAILED)
        assertEquals(AlarmIssue.PLAYBACK_FAILED, engine.reconcile().settings.issue)
    }

    @Test fun `dismiss clears a pending snooze and retains no meeting content`() = runTest {
        selected()
        val alarm =
            RingingAlarm(
                AlarmTrigger(meeting.key, now, TriggerKind.MEETING),
                meeting.title,
                meeting.beginMillis
            )
        engine.snooze(alarm)
        engine.dismiss(alarm)
        assertTrue(store.value.snoozes.isEmpty())
        assertFalse(store.value.toString().contains(meeting.title))
        assertTrue(scheduler.scheduled.isEmpty())
    }
}

private class MemorySettings : AlarmSettingsStore {
    var value = StoredSettings()
    var failure = false
    override suspend fun read(): StoredSettings {
        if (failure) throw IOException()
        return value
    }
    override suspend fun update(transform: (StoredSettings) -> StoredSettings): StoredSettings {
        value = transform(read())
        return value
    }
}

private class MemoryCalendar : CalendarReader {
    var gate: CompletableDeferred<Unit>? = null
    var rows = emptyList<MeetingInstance>()
    var sources = listOf(CalendarSource(5, "Example", "Local"))
    var requested = emptySet<Long>()
    var deletedEventIds = emptySet<Long>()
    override suspend fun eventCalendars(eventIds: Set<Long>): Map<Long, Long> =
        rows.filter { it.eventId in eventIds && it.eventId !in deletedEventIds }
            .associate { it.eventId to it.calendarId }

    var failure = false
    override suspend fun calendars(): List<CalendarSource> {
        gate?.await()
        if (failure) throw CalendarUnavailable(AlarmIssue.PROVIDER_UNAVAILABLE)
        return sources
    }
    override suspend fun instances(
        fromMillis: Long,
        untilMillis: Long,
        calendarIds: Set<Long>
    ): List<MeetingInstance> {
        requested = calendarIds
        return rows.filter { it.calendarId in calendarIds }
    }
}

private class MemoryScheduler : ExactAlarmScheduler {
    val scheduled = mutableMapOf<String, AlarmTrigger>()
    var issue = AlarmIssue.NONE
    override fun schedule(trigger: AlarmTrigger): AlarmIssue {
        if (issue == AlarmIssue.NONE) scheduled[trigger.identity] = trigger
        return issue
    }
    override fun cancel(trigger: AlarmTrigger) {
        scheduled.remove(trigger.identity)
    }
}

class QuickAlarmTest {
    private val now = 1_800_000_000_000L
    private val store = MemorySettings()
    private val reader = MemoryCalendar()
    private val scheduler = MemoryScheduler()
    private val rings = mutableListOf<RingingAlarm>()
    private var access = AlarmAccess(true, true, true, true)
    private var clockMillis = now
    private val clock = object : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = Clock.fixed(instant(), zone)
        override fun instant(): Instant = Instant.ofEpochMilli(clockMillis)
    }
    private val engine = AlarmOperations(
        store,
        reader,
        scheduler,
        { access },
        object : RingingOutput {
            override suspend fun stopAll() = rings.clear()
            override suspend fun start(alarm: RingingAlarm): AlarmIssue {
                rings += alarm
                return AlarmIssue.NONE
            }
        },
        clock
    )

    @Test fun `quick edits preserve off state and reject stale triggers`() = runTest {
        access = access.copy(calendar = false)
        val due = now + 60_000
        assertFalse(engine.saveQuick(null, now, "").saved)
        assertTrue(engine.saveQuick(null, due, " First ").saved)
        val original = scheduler.scheduled.values.single()
        engine.skip(original)
        assertTrue(scheduler.scheduled.isEmpty())
        engine.saveQuick(original, due, " Second ")
        val edited = upcomingAlerts(engine.reconcile(), now).single()
        assertEquals(original.storageKey, edited.storageKey)
        assertTrue(edited.storageKey in store.value.skipped)
        engine.restore(edited)
        engine.setMasterPaused(true)
        assertTrue(scheduler.scheduled.isEmpty())
        engine.setMasterPaused(false)
        engine.reconcile()
        assertEquals(edited, scheduler.scheduled.values.single())
        clockMillis = due
        engine.fire(original)
        assertTrue(rings.isEmpty())
        engine.fire(edited)
        engine.fire(edited)
        assertEquals("Second", rings.single().title)
        engine.snooze(rings.single())
        val snooze = upcomingAlerts(engine.reconcile(), due).single()
        assertEquals(due + 60_000, snooze.atMillis)
        engine.skip(snooze)
        engine.saveQuick(snooze, null, "")
        engine.restore(snooze)
        assertTrue(store.value.skipped.isEmpty())
        assertTrue(store.value.quickAlarms.isEmpty())
        clockMillis = snooze.atMillis
        engine.fire(snooze)
        assertEquals(1, rings.size)
    }

    @Test fun `quick and calendar alerts share a timeline but not delivery access`() = runTest {
        store.value = StoredSettings(AlarmSettings(mapOf(5L to MeetingMode.ALL_TIMED_EVENTS)))
        reader.rows = listOf(MeetingInstance(9, 5, now + 120_000, now + 900_000, "Example"))
        engine.saveQuick(null, now + 80_000, "")
        engine.saveQuick(null, now + 30_000, "")
        val plan = upcomingAlerts(engine.reconcile(), now)
        assertEquals(listOf(30_000L, 60_000L, 80_000L), plan.map { it.atMillis - now })
        assertEquals(3, alarmsLeftToday(store.value, now, ZoneOffset.UTC))
        reader.failure = true
        scheduler.scheduled.clear()
        val snapshot = engine.reconcile()
        assertEquals(AlarmIssue.PROVIDER_UNAVAILABLE, snapshot.issue)
        assertEquals(2, scheduler.scheduled.size)
        assertEquals(2, upcomingAlerts(snapshot, now).size)
    }

    @Test fun `blocked delivery keeps a single saved alarm for retry`() = runTest {
        store.failure = true
        assertFalse(engine.saveQuick(null, now + 1, "").saved)
        store.failure = false
        access = access.copy(exact = false)
        val result = engine.saveQuick(null, now + 1, "")
        assertTrue(result.saved)
        assertEquals(AlarmIssue.EXACT_ALARMS, result.issue)
        assertEquals(AlarmIssue.EXACT_ALARMS, engine.reconcile().quickIssue)
        assertTrue(scheduler.scheduled.isEmpty())
        access = access.copy(exact = true)
        scheduler.issue = AlarmIssue.SCHEDULING_FAILED
        assertEquals(AlarmIssue.SCHEDULING_FAILED, engine.reconcile().quickIssue)
        scheduler.issue = AlarmIssue.NONE
        engine.reconcile()
        engine.reconcile()
        val trigger = scheduler.scheduled.values.single()
        engine.skip(trigger)
        clockMillis += 3_600_001
        engine.reconcile()
        assertTrue(store.value.skipped.isEmpty())
        assertTrue(store.value.quickAlarms.isEmpty())
    }

    @Test fun `quick records round trip labels and snooze state`() {
        val alarm = QuickAlarm(now, "A:B=🌅", snoozed = true)
        assertEquals(alarm, decodeQuick(alarm.encode()))
        assertNull(decodeQuick("bad"))
        assertNull(decodeQuick("bad:0:1:true:"))
        assertNull(decodeQuick("1:0:x:true:"))
    }

    @Test fun `expired alarms stay silent on resume and boot`() = runTest {
        engine.setMasterPaused(true)
        engine.saveQuick(null, now + 1, "")
        engine.saveQuick(null, now + 900_000_000, "")
        assertTrue(scheduler.scheduled.isEmpty())
        clockMillis++
        engine.setMasterPaused(false)
        engine.restoreArmed()
        val future = scheduler.scheduled.values.single()
        assertEquals(now + 900_000_000, future.atMillis)
        clockMillis = future.atMillis
        engine.fire(future)
        assertEquals("Quick alarm", rings.single().title)
        engine.dismiss(rings.single())
        assertTrue(store.value.quickAlarms.isEmpty())
    }
}

class EventFilterScanTest {
    private val now = 1_800_000_000_000L
    private val meeting = MeetingInstance(9, 5, now + 60_000, now + 3_600_000, "Invented meeting")
    private val store = MemorySettings()
    private val reader = MemoryCalendar()
    private val scheduler = MemoryScheduler()
    private val clock = Clock.fixed(Instant.ofEpochMilli(now), ZoneOffset.UTC)
    private val engine = AlarmOperations(
        store,
        reader,
        scheduler,
        { AlarmAccess(true, true, true, true) },
        object : RingingOutput {
            override suspend fun stopAll() = Unit
            override suspend fun start(alarm: RingingAlarm): AlarmIssue = AlarmIssue.NONE
        },
        clock
    )

    private fun selected() {
        store.value = StoredSettings(AlarmSettings(mapOf(5L to MeetingMode.MEETINGS_ONLY)))
        reader.rows = listOf(meeting)
    }

    @Test fun `a saved filter cancels the alarms and snoozes it excludes`() = runTest {
        selected()
        val series = meeting.copy(eventId = 10, seriesId = 10)
        reader.rows = listOf(meeting, series)
        engine.reconcile()
        val trigger = scheduler.scheduled.values.first { it.key == meeting.key }
        engine.snooze(RingingAlarm(trigger, meeting.title, meeting.beginMillis))

        store.value = store.value.copy(
            alarms = setEventFilter(
                store.value.alarms,
                5,
                EventFilter(repeat = RepeatFilter.REPEATING)
            )
        )
        engine.reconcile()
        assertEquals(listOf(series.key), scheduler.scheduled.values.map { it.key })
        assertTrue(store.value.snoozes.isEmpty())
        val armed = AlarmTrigger(series.key, now, TriggerKind.MEETING).storageKey
        assertEquals(setOf(armed), store.value.armed.keys)
    }

    @Test fun `declined meetings ring only when their calendar opts in`() = runTest {
        selected()
        reader.rows = listOf(meeting.copy(response = Rsvp.DECLINED))
        engine.reconcile()
        assertTrue(scheduler.scheduled.isEmpty())

        store.value = store.value.copy(
            alarms = setEventFilter(store.value.alarms, 5, EventFilter(setOf(Rsvp.DECLINED)))
        )
        engine.reconcile()
        assertEquals(listOf(meeting.key), scheduler.scheduled.values.map { it.key })
    }

    @Test fun `a title exclusion cancels that meeting's alarm on the next scan`() = runTest {
        selected()
        val lunch = meeting.copy(eventId = 10, title = "Team lunch")
        reader.rows = listOf(meeting, lunch)
        engine.reconcile()
        assertEquals(2, scheduler.scheduled.size)

        val exclusion = TitleRule(TitleEffect.EXCLUDE, TitleMatch.CONTAINS, "LUNCH")
        val filter = EventFilter(titleRules = listOf(exclusion))
        store.value = store.value.copy(alarms = setEventFilter(store.value.alarms, 5, filter))
        engine.reconcile()
        assertEquals(listOf(meeting.key), scheduler.scheduled.values.map { it.key })
    }
}

class MutingTest {
    private val now = 1_800_000_000_000L
    private val day = 86_400_000L
    private val first =
        MeetingInstance(9, 5, now + 600_000, now + 3_600_000, "Invented", seriesId = 9)
    private val second = first.copy(
        beginMillis = first.beginMillis + day,
        endMillis = first.endMillis + day
    )

    private val moved = first.copy(
        eventId = 20,
        beginMillis = first.beginMillis + 2 * day,
        endMillis = first.endMillis + 2 * day
    )
    private val store = MemorySettings()
    private val reader = MemoryCalendar()
    private val scheduler = MemoryScheduler()
    private val rings = mutableListOf<RingingAlarm>()
    private var clockMillis = now
    private val clock = object : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = Clock.fixed(instant(), zone)
        override fun instant(): Instant = Instant.ofEpochMilli(clockMillis)
    }
    private val engine = AlarmOperations(
        store,
        reader,
        scheduler,
        { AlarmAccess(true, true, true, true) },
        object : RingingOutput {
            override suspend fun stopAll() = rings.clear()
            override suspend fun start(alarm: RingingAlarm): AlarmIssue {
                rings += alarm
                return AlarmIssue.NONE
            }
        },
        clock
    )

    private fun selected(vararg meetings: MeetingInstance) {
        store.value = StoredSettings(
            AlarmSettings(
                mapOf(5L to MeetingMode.ALL_TIMED_EVENTS),
                leadTimes = setOf(LeadTime.ONE, LeadTime.FIVE)
            )
        )
        reader.rows = meetings.toList()
    }

    private fun trigger(meeting: MeetingInstance, lead: LeadTime = LeadTime.ONE) = AlarmTrigger(
        meeting.key,
        meeting.beginMillis - lead.minutes * 60_000L,
        TriggerKind.MEETING,
        lead
    )

    private fun scheduledKeys() = scheduler.scheduled.values.map { it.key }.toSet()

    @Test fun `an occurrence turns off every alarm time and leaves other occurrences`() = runTest {
        selected(first, second)
        engine.reconcile()
        assertEquals(4, scheduler.scheduled.size)

        engine.skip(trigger(first), OffScope.OCCURRENCE)
        assertEquals(setOf(second.key), scheduledKeys())
        engine.reconcile()
        assertEquals(setOf(second.key), scheduledKeys())

        clockMillis = trigger(first, LeadTime.FIVE).atMillis
        engine.fire(trigger(first, LeadTime.FIVE))
        assertTrue(rings.isEmpty())
    }

    @Test fun `a series reaches moved occurrences on the next scan`() = runTest {
        selected(first, moved)
        engine.reconcile()
        engine.skip(trigger(first), OffScope.SERIES, 9)
        assertEquals(setOf(moved.key), scheduledKeys())
        engine.reconcile()
        assertTrue(scheduler.scheduled.isEmpty())

        clockMillis = trigger(moved).atMillis
        engine.fire(trigger(moved))
        assertTrue(rings.isEmpty())
    }

    @Test fun `turning a series back on keeps a narrower choice off`() = runTest {
        selected(first, second)
        engine.reconcile()
        engine.skip(trigger(first))
        engine.skip(trigger(first), OffScope.SERIES, 9)
        engine.reconcile()
        assertTrue(scheduler.scheduled.isEmpty())

        engine.restore(trigger(first), OffScope.SERIES, 9)
        engine.reconcile()
        val armed = scheduler.scheduled.values.map { it.storageKey }.toSet()
        assertFalse(trigger(first).storageKey in armed)
        assertTrue(trigger(first, LeadTime.FIVE).storageKey in armed)
        assertEquals(setOf(first.key, second.key), scheduledKeys())
    }

    @Test fun `a future snooze is kept while muted and re-armed when turned back on`() = runTest {
        selected(first)
        engine.reconcile()
        clockMillis = trigger(first).atMillis
        engine.fire(trigger(first))
        engine.snooze(rings.single())
        val snooze = scheduler.scheduled.values.single { it.kind == TriggerKind.SNOOZE }

        engine.skip(trigger(first), OffScope.OCCURRENCE)
        assertTrue(scheduler.scheduled.isEmpty())
        assertEquals(snooze.atMillis, store.value.snoozes[snooze.storageKey])

        engine.restore(trigger(first), OffScope.OCCURRENCE)
        engine.reconcile()
        assertEquals(listOf(snooze), scheduler.scheduled.values.toList())
    }

    @Test fun `a restart before unlock does not re-arm muted alarms`() = runTest {
        selected(first, second)
        engine.reconcile()
        engine.skip(trigger(first), OffScope.OCCURRENCE)
        scheduler.scheduled.clear()
        engine.restoreArmed()
        assertEquals(setOf(second.key), scheduledKeys())
    }

    @Test fun `occurrence choices expire with their meeting and series choices stay`() = runTest {
        selected(first)
        engine.skip(trigger(first), OffScope.OCCURRENCE)
        engine.skip(trigger(first), OffScope.SERIES, 9)
        clockMillis = first.beginMillis + 4 * day
        engine.reconcile()
        assertEquals(setOf(seriesMuteKey(9)), store.value.muted.keys)
    }

    @Test fun `quick alarms ignore calendar choices that share their number`() {
        val settings = StoredSettings(muted = mapOf(seriesMuteKey(1) to Long.MAX_VALUE))
        val quick = AlarmTrigger(AlarmKey(1, now), now, TriggerKind.QUICK)
        assertNull(offScope(settings, quick))
        assertEquals(OffScope.SERIES, offScope(settings, quick.copy(kind = TriggerKind.MEETING)))
    }
}
