package com.ellenox.calendaralarm.platform

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.os.Build
import android.provider.CalendarContract
import androidx.test.platform.app.InstrumentationRegistry
import com.ellenox.calendaralarm.CalendarAlarmApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test

class BackgroundCalendarTest {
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
