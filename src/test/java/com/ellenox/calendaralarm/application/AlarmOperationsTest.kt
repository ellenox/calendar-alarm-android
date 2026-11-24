package com.ellenox.calendaralarm.application

import com.ellenox.calendaralarm.domain.AlarmKey
import com.ellenox.calendaralarm.domain.AlarmSettings
import com.ellenox.calendaralarm.domain.LeadTime
import com.ellenox.calendaralarm.domain.MeetingInstance
import com.ellenox.calendaralarm.domain.MeetingMode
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
        for (changed in listOf(meeting.copy(cancelled = true), meeting.copy(declined = true))) {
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

    @Test fun `test alarm uses exact path without needing calendar access`() = runTest {
        access = access.copy(calendar = false)
        assertEquals(AlarmIssue.NONE, engine.testAlarm())
        val trigger = scheduler.scheduled.values.single()
        assertEquals(TriggerKind.TEST, trigger.kind)
        assertTrue(trigger.atMillis > now)
        clockMillis = trigger.atMillis
        engine.fire(trigger)
        engine.fire(trigger)
        assertEquals("Test alarm", rings.single().title)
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
    var requested = emptySet<Long>()
    var failure = false
    override suspend fun calendars(): List<CalendarSource> {
        gate?.await()
        if (failure) throw CalendarUnavailable(AlarmIssue.PROVIDER_UNAVAILABLE)
        return listOf(CalendarSource(5, "Example", "Local"))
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
