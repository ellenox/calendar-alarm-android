package com.ellenox.calendaralarm.ui

import com.ellenox.calendaralarm.application.AlarmAccess
import com.ellenox.calendaralarm.application.AlarmIssue
import com.ellenox.calendaralarm.application.AlarmOperations
import com.ellenox.calendaralarm.application.AlarmSettingsStore
import com.ellenox.calendaralarm.application.AlarmTrigger
import com.ellenox.calendaralarm.application.CalendarReader
import com.ellenox.calendaralarm.application.CalendarSource
import com.ellenox.calendaralarm.application.ExactAlarmScheduler
import com.ellenox.calendaralarm.application.QuickAlarm
import com.ellenox.calendaralarm.application.RestartCheck
import com.ellenox.calendaralarm.application.RingingAlarm
import com.ellenox.calendaralarm.application.RingingOutput
import com.ellenox.calendaralarm.application.StoredSettings
import com.ellenox.calendaralarm.application.recordAppOpened
import com.ellenox.calendaralarm.domain.MeetingInstance
import com.ellenox.calendaralarm.domain.MeetingMode
import java.time.Clock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LiveViewModelTest {
    @Test fun `calendar change retains ready state while reconciliation is pending`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            var saved = StoredSettings()
            var scanGate: CompletableDeferred<Unit>? = null
            val store = object : AlarmSettingsStore {
                override suspend fun read(): StoredSettings {
                    scanGate?.await()
                    return saved
                }
                override suspend fun update(
                    transform: (StoredSettings) -> StoredSettings
                ): StoredSettings {
                    saved = transform(saved)
                    return saved
                }
            }
            val reader = object : CalendarReader {
                override suspend fun eventCalendars(eventIds: Set<Long>): Map<Long, Long> =
                    emptyMap()

                override suspend fun calendars(): List<CalendarSource> = error("No access")
                override suspend fun instances(
                    fromMillis: Long,
                    untilMillis: Long,
                    calendarIds: Set<Long>
                ): List<MeetingInstance> = error("No access")
            }
            val scheduler = object : ExactAlarmScheduler {
                override fun schedule(trigger: AlarmTrigger): AlarmIssue = error("No access")
                override fun cancel(trigger: AlarmTrigger) = Unit
            }
            val ringing = object : RingingOutput {
                override suspend fun stopAll() = Unit
                override suspend fun start(alarm: RingingAlarm): AlarmIssue = error("No alarm")
            }
            val operations = AlarmOperations(
                store,
                reader,
                scheduler,
                { AlarmAccess() },
                ringing,
                Clock.systemUTC()
            )
            val changes = MutableStateFlow(saved)
            val model = LiveViewModel(operations, store, changes = changes) { AlarmAccess() }
            model.refresh()
            runCurrent()
            assertTrue(model.state.initialized)
            assertFalse(model.state.loading)

            val snooze = QuickAlarm(1_900_000_000_000L, "", snoozed = true)
            saved = saved.copy(quickAlarms = listOf(snooze))
            changes.value = saved
            runCurrent()
            assertEquals(snooze, model.state.snapshot.settings.quickAlarms.single())

            scanGate = CompletableDeferred()
            model.change { it.copy(calendars = mapOf(7L to MeetingMode.ALL_TIMED_EVENTS)) }
            runCurrent()
            assertFalse(model.state.loading)
            assertEquals(setOf(7L), model.state.snapshot.settings.alarms.calendars.keys)

            scanGate.complete(Unit)
            runCurrent()
            assertFalse(model.state.loading)
            assertEquals(setOf(7L), model.state.snapshot.settings.alarms.calendars.keys)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test fun `a restart recorded on open is visible in the same refresh`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            var saved = StoredSettings(lastBoot = 4, restartCheck = RestartCheck.WORKING)
            val store = object : AlarmSettingsStore {
                override suspend fun read(): StoredSettings = saved
                override suspend fun update(
                    transform: (StoredSettings) -> StoredSettings
                ): StoredSettings {
                    saved = transform(saved)
                    return saved
                }
            }
            val reader = object : CalendarReader {
                override suspend fun eventCalendars(eventIds: Set<Long>): Map<Long, Long> =
                    emptyMap()

                override suspend fun calendars(): List<CalendarSource> = emptyList()
                override suspend fun instances(
                    fromMillis: Long,
                    untilMillis: Long,
                    calendarIds: Set<Long>
                ): List<MeetingInstance> = emptyList()
            }
            val scheduler = object : ExactAlarmScheduler {
                override fun schedule(trigger: AlarmTrigger): AlarmIssue = AlarmIssue.NONE
                override fun cancel(trigger: AlarmTrigger) = Unit
            }
            val ringing = object : RingingOutput {
                override suspend fun stopAll() = Unit
                override suspend fun start(alarm: RingingAlarm): AlarmIssue = error("No alarm")
            }
            val operations = AlarmOperations(
                store,
                reader,
                scheduler,
                { AlarmAccess(calendar = true) },
                ringing,
                Clock.systemUTC()
            )
            val model = LiveViewModel(
                operations,
                store,
                recordOpen = { store.update { recordAppOpened(it, 5) } }
            ) { AlarmAccess(calendar = true) }
            model.refresh()
            runCurrent()
            assertEquals(RestartCheck.BLOCKED, model.state.snapshot.settings.restartCheck)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
