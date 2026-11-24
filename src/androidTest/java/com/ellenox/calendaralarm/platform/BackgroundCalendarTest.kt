package com.ellenox.calendaralarm.platform

import android.app.Notification
import android.app.NotificationManager
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.os.Build
import android.os.SystemClock
import android.provider.CalendarContract
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.ellenox.calendaralarm.CalendarAlarmApplication
import com.ellenox.calendaralarm.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class BackgroundCalendarTest {
    @Test
    fun scanNotificationRemainsWhenActivityStops() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val notifications = context.getSystemService(NotificationManager::class.java)
        assumeTrue(notifications.areNotificationsEnabled())
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            activity.moveToState(Lifecycle.State.CREATED)
            assumeTrue(
                notifications.getNotificationChannel(CALENDAR_SCAN_CHANNEL)?.importance !=
                    NotificationManager.IMPORTANCE_NONE
            )
            val deadline = SystemClock.elapsedRealtime() + 5_000
            do {
                val notification = notifications.activeNotifications.singleOrNull {
                    it.notification.channelId == CALENDAR_SCAN_CHANNEL
                }?.notification
                if (notification != null) {
                    assertTrue(notification.flags and Notification.FLAG_ONGOING_EVENT != 0)
                    return
                }
                SystemClock.sleep(50)
            } while (SystemClock.elapsedRealtime() < deadline)
            error("Background calendar scans notification was not posted")
        }
    }

    @Test
    fun calendarWatchSurvivesRepeatedRegistrationWithoutDuplicateJobs() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val scheduler = context.getSystemService(JobScheduler::class.java)
        assertEquals(JobScheduler.RESULT_SUCCESS, scheduleCalendarWatch(context))
        assertEquals(JobScheduler.RESULT_SUCCESS, scheduleCalendarWatch(context))
        val jobs = scheduler.allPendingJobs.filter {
            it.service == ComponentName(context, CalendarWatchService::class.java)
        }
        assertEquals(1, jobs.size)
        val job = jobs.single()
        val app = context.applicationContext as CalendarAlarmApplication
        val configuration = app.workManagerConfiguration
        assertFalse(job.id in configuration.minJobSchedulerId..configuration.maxJobSchedulerId)
        assertEquals(1, job.triggerContentUris?.size)
        val trigger = job.triggerContentUris?.single()
        assertNotNull(trigger)
        assertEquals(CalendarContract.CONTENT_URI, trigger?.uri)
        assertEquals(JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS, trigger?.flags)
        assertFalse(job.isPeriodic)
        assertFalse(job.isPersisted)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            assertEquals(null, job.requiredNetwork)
        }
        assertEquals(1_000L, job.triggerContentUpdateDelay)
        assertEquals(5_000L, job.triggerContentMaxDelay)
        assertEquals(JobScheduler.RESULT_SUCCESS, scheduleCalendarWatch(context, replace = true))
        assertEquals(job.id, scheduler.allPendingJobs.single { it.service == job.service }.id)
        assertEquals(15L, RECONCILIATION_MINUTES)
    }
}
