package com.ellenox.calendaralarm.platform

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.UserManager
import com.ellenox.calendaralarm.CalendarAlarmApplication
import com.ellenox.calendaralarm.application.AlarmIssue
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val RESTORE_TIMEOUT_MILLIS = 8_000L

/**
 * Runs before the first unlock after a reboot, when Calendar Provider is still unavailable.
 * Re-arms the previously reconciled plan so alarms due before unlock can still ring;
 * `BOOT_COMPLETED` reconciles against the calendar after unlock.
 */
class LockedBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_LOCKED_BOOT_COMPLETED) return
        val unlocked = context.getSystemService(UserManager::class.java).isUserUnlocked
        if (!unlocked && !settingsReadableBeforeUnlock(context)) return
        val result = goAsync()
        val app = (context.applicationContext as CalendarAlarmApplication).container
        app.scope.launch {
            try {
                app.recordRestart(bootBroadcast = true)
                val issue = withTimeoutOrNull(RESTORE_TIMEOUT_MILLIS) {
                    app.operations.restoreArmed()
                } ?: AlarmIssue.SCHEDULING_FAILED
                if (issue != AlarmIssue.NONE) app.reportIssue(issue)
            } finally {
                result.finish()
            }
        }
    }
}
