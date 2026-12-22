package com.ellenox.calendaralarm

import android.app.job.JobScheduler
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import com.ellenox.calendaralarm.application.AlarmIssue
import com.ellenox.calendaralarm.application.AlarmOperations
import com.ellenox.calendaralarm.application.RingingAlarm
import com.ellenox.calendaralarm.application.StoredSettings
import com.ellenox.calendaralarm.application.alarmsLeftToday
import com.ellenox.calendaralarm.application.completeAlarmAction
import com.ellenox.calendaralarm.application.recordAppOpened
import com.ellenox.calendaralarm.application.recordBootBroadcast
import com.ellenox.calendaralarm.platform.DeviceAlarms
import com.ellenox.calendaralarm.platform.DeviceCalendar
import com.ellenox.calendaralarm.platform.DeviceSettings
import com.ellenox.calendaralarm.platform.RingingSession
import com.ellenox.calendaralarm.platform.bootCount
import com.ellenox.calendaralarm.platform.createAlarmChannel
import com.ellenox.calendaralarm.platform.deviceAccess
import com.ellenox.calendaralarm.platform.enqueueReconciliation
import com.ellenox.calendaralarm.platform.scheduleCalendarWatch
import com.ellenox.calendaralarm.platform.showCalendarScanNotification
import com.ellenox.calendaralarm.platform.showSnoozeFailure
import com.ellenox.calendaralarm.platform.startPeriodicReconciliation
import java.io.IOException
import java.time.Clock
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class AppContainer(private val context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val settings = DeviceSettings(context, scope)
    val ringing = RingingSession(context)
    val calendar = DeviceCalendar(context.contentResolver)
    val operations =
        AlarmOperations(
            settings,
            calendar,
            DeviceAlarms(context),
            { access() },
            ringing,
            Clock.systemUTC()
        )
    private var observing = false
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            enqueueReconciliation(context)
        }
    }

    fun access() = deviceAccess(context)

    fun start() {
        createAlarmChannel(context)
        startPeriodicReconciliation(context)
        observeCalendar()
        // Reconcile, ring, dismiss, snooze, and skip all save settings, so one collector keeps
        // the status notification's count current.
        scope.launch {
            try {
                settings.changes
                    .map { Triple(access().calendar, alarmsLeftToday(it), it.masterPaused) }
                    .distinctUntilChanged()
                    .collect { (calendar, today, paused) ->
                        showCalendarScanNotification(context, calendar, today, paused)
                    }
            } catch (_: IOException) {
                android.util.Log.w("CalendarAlarm", "status=status_notification_unavailable")
            }
        }
    }

    private fun alarmsLeftToday(saved: StoredSettings): Int =
        alarmsLeftToday(saved, System.currentTimeMillis(), ZoneId.systemDefault())

    fun observeCalendar() {
        val calendarAccess = access().calendar
        scope.launch {
            val saved = try {
                settings.read()
            } catch (_: IOException) {
                null
            }
            showCalendarScanNotification(
                context,
                calendarAccess,
                saved?.let { alarmsLeftToday(it) },
                saved?.masterPaused == true
            )
        }
        if (calendarAccess && scheduleCalendarWatch(context) != JobScheduler.RESULT_SUCCESS) {
            scope.launch { reportIssue(AlarmIssue.SCHEDULING_FAILED) }
        }
        if (!observing && calendarAccess) {
            try {
                context.contentResolver.registerContentObserver(
                    CalendarContract.CONTENT_URI,
                    true,
                    observer
                )
                observing = true
            } catch (_: SecurityException) {
                scope.launch { reportIssue(AlarmIssue.CALENDAR_ACCESS) }
            }
        }
    }

    suspend fun finishAlarm(alarm: RingingAlarm, snooze: Boolean): AlarmIssue {
        val issue = completeAlarmAction(alarm, snooze, operations, ringing::remove)
        reportIssue(issue)
        if (snooze && issue != AlarmIssue.NONE) showSnoozeFailure(context)
        return issue
    }

    /** Records that a boot receiver ran ([bootBroadcast]) or the user opened the app. */
    suspend fun recordRestart(bootBroadcast: Boolean) {
        val boot = bootCount(context) ?: return
        try {
            settings.update {
                if (bootBroadcast) recordBootBroadcast(it, boot) else recordAppOpened(it, boot)
            }
        } catch (_: IOException) {
            android.util.Log.w("CalendarAlarm", "status=restart_check_unsaved")
        }
    }

    suspend fun reportIssue(issue: AlarmIssue) {
        try {
            settings.update { it.copy(issue = issue) }
        } catch (_: IOException) {
            // The UI independently reports unreadable settings; no event content is logged.
            android.util.Log.w("CalendarAlarm", "status=storage_unavailable")
        }
    }
}
