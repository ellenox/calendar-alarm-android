package com.ellenox.calendaralarm.platform

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ellenox.calendaralarm.CalendarAlarmApplication
import com.ellenox.calendaralarm.application.AlarmIssue
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

const val RECONCILIATION_MINUTES = 15L
private const val TRIGGER_TIMEOUT_MILLIS = 8_000L
private const val REARM_TIMEOUT_MILLIS = 8_000L
private const val RECEIVER_WAKE_MILLIS = 10_000L

fun enqueueReconciliation(context: Context) = WorkManager.getInstance(context).enqueueUniqueWork(
    "calendar-changes",
    ExistingWorkPolicy.APPEND_OR_REPLACE,
    OneTimeWorkRequestBuilder<ReconcileWorker>().build()
)

fun startPeriodicReconciliation(context: Context) {
    WorkManager.getInstance(context).enqueueUniquePeriodicWork(
        "calendar-reconciliation",
        ExistingPeriodicWorkPolicy.UPDATE,
        PeriodicWorkRequestBuilder<ReconcileWorker>(
            RECONCILIATION_MINUTES,
            TimeUnit.MINUTES
        ).build()
    )
}

class ReconcileWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(
    context,
    parameters
) {
    override suspend fun doWork(): Result {
        val app = applicationContext as CalendarAlarmApplication
        val result = app.container.operations.reconcile()
        return if (result.issue in retryableIssues || result.quickIssue in retryableIssues) {
            Result.retry()
        } else {
            Result.success()
        }
    }
}

private val retryableIssues = setOf(
    AlarmIssue.PROVIDER_UNAVAILABLE,
    AlarmIssue.STORAGE_UNAVAILABLE,
    AlarmIssue.SCHEDULING_FAILED
)

class CalendarChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == null) return
        // Boot, clock, and update broadcasts are the moments the OS reliably lets this app run.
        // JobScheduler defers work after boot and OEMs throttle it further, so re-arm here and
        // keep WorkManager only as the retry path.
        val result = goAsync()
        val app = (context.applicationContext as CalendarAlarmApplication).container
        app.scope.launch {
            try {
                if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
                    app.recordRestart(bootBroadcast = true)
                }
                val issue = withTimeoutOrNull(REARM_TIMEOUT_MILLIS) {
                    val snapshot = app.operations.reconcile()
                    snapshot.quickIssue.takeIf { it in retryableIssues } ?: snapshot.issue
                }
                if (issue == null || issue in retryableIssues) enqueueReconciliation(context)
            } finally {
                result.finish()
            }
        }
    }
}

class MeetingAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val trigger = readTrigger(intent) ?: return
        val result = goAsync()
        val app = (context.applicationContext as CalendarAlarmApplication).container
        val wake = context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "CalendarAlarm:validate")
        wake.acquire(RECEIVER_WAKE_MILLIS)
        app.scope.launch {
            try {
                val issue = withTimeoutOrNull(TRIGGER_TIMEOUT_MILLIS) {
                    app.operations.fire(trigger)
                }
                    ?: AlarmIssue.PROVIDER_UNAVAILABLE
                if (issue != AlarmIssue.NONE) app.reportIssue(issue)
            } finally {
                if (wake.isHeld) wake.release()
                result.finish()
            }
        }
    }
}
