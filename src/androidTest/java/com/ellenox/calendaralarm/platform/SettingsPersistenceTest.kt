package com.ellenox.calendaralarm.platform

import android.content.Context
import android.content.ContextWrapper
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.platform.app.InstrumentationRegistry
import com.ellenox.calendaralarm.application.AlarmSound
import com.ellenox.calendaralarm.application.Appearance
import com.ellenox.calendaralarm.application.SetupStage
import com.ellenox.calendaralarm.application.setCalendarEnabled
import com.ellenox.calendaralarm.application.setCalendarMode
import com.ellenox.calendaralarm.domain.AlarmSettings
import com.ellenox.calendaralarm.domain.EventFilter
import com.ellenox.calendaralarm.domain.LeadTime
import com.ellenox.calendaralarm.domain.MeetingMode
import com.ellenox.calendaralarm.domain.RepeatFilter
import com.ellenox.calendaralarm.domain.Rsvp
import com.ellenox.calendaralarm.domain.TitleEffect
import com.ellenox.calendaralarm.domain.TitleMatch
import com.ellenox.calendaralarm.domain.TitleMode
import com.ellenox.calendaralarm.domain.TitleRule
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsPersistenceTest {
    @Test fun freshInstallHasNoSelectedCalendarsAndStartsAtWelcome() = runBlocking {
        val context = isolatedContext()
        val job = SupervisorJob()
        try {
            val settings = DeviceSettings(context, CoroutineScope(job + Dispatchers.IO)).read()
            assertTrue(settings.alarms.calendars.isEmpty())
            assertEquals(SetupStage.WELCOME, settings.setupStage)
            assertEquals(Appearance.SYSTEM, settings.appearance)
            assertEquals(AlarmSound.DEVICE_DEFAULT, settings.sound)
            assertNull(settings.testAlarmAtMillis)
        } finally {
            job.cancelAndJoin()
            context.filesDir.parentFile?.deleteRecursively()
        }
    }

    @Test fun preferencesSurviveStoreRecreationIncludingDisabledCalendarSettings() = runBlocking {
        val context = isolatedContext()
        val firstJob = SupervisorJob()
        val secondJob = SupervisorJob()
        try {
            val store = DeviceSettings(context, CoroutineScope(firstJob + Dispatchers.IO))
            val expected = store.update {
                it.copy(
                    alarms = setCalendarMode(AlarmSettings(), 7, MeetingMode.ALL_TIMED_EVENTS)
                        .copy(
                            calendarLeadTimes = mapOf(7L to setOf(LeadTime.DAY)),
                            eventFilters = mapOf(
                                7L to EventFilter(
                                    setOf(Rsvp.DECLINED),
                                    RepeatFilter.REPEATING,
                                    TitleMode.ALL,
                                    listOf(TitleRule(TitleEffect.EXCLUDE, TitleMatch.REGEX, "^1:1"))
                                )
                            )
                        ),
                    setupStage = SetupStage.TIMING,
                    muted = mapOf("series:9" to Long.MAX_VALUE, "occurrence:9:100" to 200L),
                    appearance = Appearance.DARK,
                    sound = AlarmSound.CHIME,
                    testAlarmAtMillis = 1_800_000_005_000L
                )
            }
            firstJob.cancelAndJoin()
            val restored = DeviceSettings(
                context,
                CoroutineScope(secondJob + Dispatchers.IO)
            ).read()
            assertEquals(expected, restored)
            assertTrue(restored.alarms.calendars.isEmpty())
            assertEquals(
                MeetingMode.ALL_TIMED_EVENTS,
                setCalendarEnabled(restored.alarms, 7, true).calendars[7]
            )
        } finally {
            firstJob.cancelAndJoin()
            secondJob.cancelAndJoin()
            context.filesDir.parentFile?.deleteRecursively()
        }
    }

    @Test fun existingSelectedCalendarsBypassWelcomeWithoutChangingSelections() = runBlocking {
        val context = isolatedContext()
        val oldJob = SupervisorJob()
        val newJob = SupervisorJob()
        try {
            val legacy = PreferenceDataStoreFactory.create(
                scope = CoroutineScope(oldJob + Dispatchers.IO)
            ) {
                context.preferencesDataStoreFile("calendar_alarm")
            }
            legacy.edit {
                it[stringSetPreferencesKey("calendars")] = setOf("7:ALL_TIMED_EVENTS")
                it[stringPreferencesKey("alarm_sound")] = "unknown"
                it[stringPreferencesKey("appearance")] = "unknown-future-value"
            }
            oldJob.cancelAndJoin()
            val restored = DeviceSettings(context, CoroutineScope(newJob + Dispatchers.IO)).read()
            assertEquals(SetupStage.COMPLETE, restored.setupStage)
            assertEquals(mapOf(7L to MeetingMode.ALL_TIMED_EVENTS), restored.alarms.calendars)
            assertEquals(Appearance.SYSTEM, restored.appearance)
            assertEquals(AlarmSound.DEVICE_DEFAULT, restored.sound)
            // Alarms must re-arm before unlock, so settings move to device-protected storage.
            assertFalse(context.preferencesDataStoreFile("calendar_alarm").exists())
            assertTrue(settingsReadableBeforeUnlock(context))
        } finally {
            oldJob.cancelAndJoin()
            newJob.cancelAndJoin()
            context.filesDir.parentFile?.deleteRecursively()
        }
    }

    private fun isolatedContext(): Context {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "settings-test-${UUID.randomUUID()}")
        // Like the real device-protected context, its applicationContext is the normal app.
        val device = object : ContextWrapper(base) {
            override fun getFilesDir(): File = File(root, "device")
        }
        return object : ContextWrapper(base) {
            override fun getFilesDir(): File = File(root, "credential")
            override fun getApplicationContext(): Context = this
            override fun createDeviceProtectedStorageContext(): Context = device
        }
    }
}
