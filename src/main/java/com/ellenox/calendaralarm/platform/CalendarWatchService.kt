package com.ellenox.calendaralarm.platform

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.provider.CalendarContract
import com.ellenox.calendaralarm.CalendarAlarmApplication
import com.ellenox.calendaralarm.application.AlarmIssue
import java.util.concurrent.ExecutionException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val CALENDAR_WATCH_JOB_ID = 0x4341
private const val CALENDAR_CHANGE_DELAY_MILLIS = 1_000L
private const val CALENDAR_CHANGE_MAX_DELAY_MILLIS = 5_000L

fun scheduleCalendarWatch(context: Context, replace: Boolean = false): Int {
    val scheduler = context.getSystemService(JobScheduler::class.java)
    if (!replace && scheduler.getPendingJob(CALENDAR_WATCH_JOB_ID) != null) {
        return JobScheduler.RESULT_SUCCESS
    }
    // Content-trigger jobs cannot be persisted; application startup (including boot) restores it.
    return scheduler.schedule(
        JobInfo.Builder(
            CALENDAR_WATCH_JOB_ID,
            ComponentName(context, CalendarWatchService::class.java)
        ).addTriggerContentUri(
            JobInfo.TriggerContentUri(
                CalendarContract.CONTENT_URI,
                JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS
            )
        ).setTriggerContentUpdateDelay(CALENDAR_CHANGE_DELAY_MILLIS)
            .setTriggerContentMaxDelay(CALENDAR_CHANGE_MAX_DELAY_MILLIS)
            .build()
    )
}

class CalendarWatchService : JobService() {
    private var handoff: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val container = (application as CalendarAlarmApplication).container
        handoff = container.scope.launch(Dispatchers.IO) {
            try {
                // Keep the job alive until WorkManager has durably accepted the calendar read.
                enqueueReconciliation(this@CalendarWatchService).result.get()
            } catch (_: ExecutionException) {
                container.reportIssue(AlarmIssue.SCHEDULING_FAILED)
                jobFinished(params, true)
                return@launch
            }
            // Replacing the running job releases its wake lock, so do this only after handoff.
            if (scheduleCalendarWatch(this@CalendarWatchService, replace = true) !=
                JobScheduler.RESULT_SUCCESS
            ) {
                container.reportIssue(AlarmIssue.SCHEDULING_FAILED)
                jobFinished(params, true)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        handoff?.cancel()
        return true
    }
}
