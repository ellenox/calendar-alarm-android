package com.ellenox.calendaralarm.platform

import android.app.NotificationManager
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.ellenox.calendaralarm.AlarmActivity
import com.ellenox.calendaralarm.CalendarAlarmApplication
import com.ellenox.calendaralarm.MainActivity
import com.ellenox.calendaralarm.application.AlarmIssue
import com.ellenox.calendaralarm.application.AlarmTrigger
import com.ellenox.calendaralarm.application.TriggerKind
import com.ellenox.calendaralarm.domain.AlarmKey
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

// Runs real, audible test alarms. Never grants permissions or reads/writes calendar fixtures.
class AlarmControlsDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as CalendarAlarmApplication).container
    private val triggers = mutableListOf<AlarmTrigger>()
    private val notifications get() = context.getSystemService(
        NotificationManager::class.java
    )

    @Before fun requireUserGrantedAlarmAccess() {
        assumeTrue(
            "Grant alarm permissions in the app before running audible tests",
            container.access().alarmIssue == AlarmIssue.NONE
        )
        assumeTrue("Do not interrupt an existing alarm", container.ringing.alarms.value.isEmpty())
        assumeTrue(
            "Do not replace a user's pending test alarm",
            runBlocking { container.settings.read().testAlarmAtMillis == null }
        )
    }

    @After fun cleanUpOnlyTestAlarms() = runBlocking {
        container.ringing.alarms.value.filter { it.trigger in triggers }.forEach {
            container.finishAlarm(it, false)
        }
        triggers.forEach { DeviceAlarms(context).cancel(it) }
        if (triggers.isNotEmpty()) {
            val keys = triggers.map { it.storageKey }.toSet()
            container.settings.update {
                it.copy(
                    consumed = it.consumed - keys,
                    snoozes = it.snoozes - keys,
                    testAlarmAtMillis = null
                )
            }
        }
    }

    private fun ringTestAlarm() {
        val now = System.currentTimeMillis()
        val trigger = AlarmTrigger(AlarmKey(0, 0), now, TriggerKind.TEST)
        triggers += trigger
        runBlocking {
            container.settings.update { it.copy(testAlarmAtMillis = now) }
            assertEquals(AlarmIssue.NONE, container.operations.fire(trigger))
        }
        compose.waitUntil(5_000) {
            notifications.activeNotifications.any { it.notification.channelId == ALARM_CHANNEL }
        }
    }

    private fun assertStopped() {
        compose.waitUntil(5_000) {
            container.ringing.alarms.value.isEmpty() &&
                notifications.activeNotifications.none {
                    it.notification.channelId == ALARM_CHANNEL
                }
        }
    }

    @Test fun scheduledAlarmRingsWithMainActivityStopped() {
        runBlocking {
            assertEquals(AlarmIssue.NONE, container.operations.testAlarm())
            val due = requireNotNull(container.settings.read().testAlarmAtMillis)
            triggers += AlarmTrigger(AlarmKey(0, 0), due, TriggerKind.TEST)
        }

        val scenario = compose.activityRule.scenario
        scenario.moveToState(Lifecycle.State.CREATED)
        try {
            compose.waitUntil(15_000) {
                container.ringing.alarms.value.any { it.trigger in triggers } &&
                    notifications.activeNotifications.any {
                        it.notification.channelId == ALARM_CHANNEL
                    }
            }
        } finally {
            scenario.moveToState(Lifecycle.State.RESUMED)
        }
    }

    @Test fun fullScreenDismissStopsRingingAndRemovesNotification() {
        ringTestAlarm()
        ActivityScenario.launch<AlarmActivity>(
            Intent(compose.activity, AlarmActivity::class.java)
        ).use {
            compose.onNodeWithText("Dismiss").assertIsDisplayed().performClick()
            assertStopped()
        }
    }

    @Test fun fullScreenSnoozeStopsCurrentRinging() {
        ringTestAlarm()
        ActivityScenario.launch<AlarmActivity>(
            Intent(compose.activity, AlarmActivity::class.java)
        ).use {
            compose.onNodeWithText("Snooze · 1 minute").assertIsDisplayed().performClick()
            assertStopped()
        }
    }

    @Test fun notificationDismissStopsRinging() {
        ringTestAlarm()
        val notification = notifications.activeNotifications.first {
            it.notification.channelId == ALARM_CHANNEL
        }.notification
        notification.actions.first { it.title.toString() == "Dismiss" }.actionIntent.send()
        assertStopped()
    }

    @Test fun notificationSnoozeStopsRinging() {
        ringTestAlarm()
        val notification = notifications.activeNotifications.first {
            it.notification.channelId == ALARM_CHANNEL
        }.notification
        notification.actions.first { it.title.toString() == "Snooze · 1 min" }.actionIntent.send()
        assertStopped()
    }

    @Test fun foregroundAppShowsAlarmAndSnoozeStopsIt() {
        // Do not launch AlarmActivity: the foreground launcher must render the real controls.
        ringTestAlarm()
        compose.onNodeWithText("Snooze · 1 minute").assertIsDisplayed().performClick()
        assertStopped()
    }
}
