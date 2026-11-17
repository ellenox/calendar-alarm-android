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
import com.ellenox.calendaralarm.application.completeAlarmAction
import com.ellenox.calendaralarm.platform.DeviceAlarms
import com.ellenox.calendaralarm.platform.DeviceCalendar
import com.ellenox.calendaralarm.platform.DeviceSettings
import com.ellenox.calendaralarm.platform.RingingSession
import com.ellenox.calendaralarm.platform.createAlarmChannel
import com.ellenox.calendaralarm.platform.deviceAccess
import com.ellenox.calendaralarm.platform.enqueueReconciliation
import com.ellenox.calendaralarm.platform.scheduleCalendarWatch
import com.ellenox.calendaralarm.platform.showSnoozeFailure
import com.ellenox.calendaralarm.platform.startPeriodicReconciliation
import java.io.IOException
import java.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(private val context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val settings = DeviceSettings(context, scope)
    val ringing = RingingSession(context)
    val operations =
        AlarmOperations(
            settings,
            DeviceCalendar(context.contentResolver),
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
    }

    fun observeCalendar() {
        if (access().calendar && scheduleCalendarWatch(context) != JobScheduler.RESULT_SUCCESS) {
            scope.launch { reportIssue(AlarmIssue.SCHEDULING_FAILED) }
        }
        if (!observing && access().calendar) {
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

    suspend fun reportIssue(issue: AlarmIssue) {
        try {
            settings.update { it.copy(issue = issue) }
        } catch (_: IOException) {
            // The UI independently reports unreadable settings; no event content is logged.
            android.util.Log.w("CalendarAlarm", "status=storage_unavailable")
        }
    }
}
