package com.ellenox.calendaralarm.platform

import android.Manifest
import android.app.ActivityManager
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.net.toUri
import com.ellenox.calendaralarm.MainActivity
import com.ellenox.calendaralarm.application.ALARM_KEY_PARTS
import com.ellenox.calendaralarm.application.AlarmAccess
import com.ellenox.calendaralarm.application.AlarmIssue
import com.ellenox.calendaralarm.application.AlarmTrigger
import com.ellenox.calendaralarm.application.BackgroundActivityAccess
import com.ellenox.calendaralarm.application.ExactAlarmScheduler
import com.ellenox.calendaralarm.application.TriggerKind
import com.ellenox.calendaralarm.domain.AlarmKey
import com.ellenox.calendaralarm.domain.LeadTime

const val ALARM_CHANNEL = "meeting_alarms"

fun deviceAccess(context: Context): AlarmAccess {
    val alarms = context.getSystemService(AlarmManager::class.java)
    val notifications = context.getSystemService(NotificationManager::class.java)
    val channel = notifications.getNotificationChannel(ALARM_CHANNEL)
    return AlarmAccess(
        calendar = context.checkSelfPermission(Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED,
        notifications = notifications.areNotificationsEnabled() &&
            (channel == null || channel.importance >= NotificationManager.IMPORTANCE_HIGH),
        exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms(),
        fullScreen = lockScreenAccess(context),
        unrestrictedBattery = context.getSystemService(PowerManager::class.java)
            .isIgnoringBatteryOptimizations(context.packageName),
        backgroundActivity = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            BackgroundActivityAccess.UNKNOWN
        } else if (context.getSystemService(ActivityManager::class.java).isBackgroundRestricted) {
            BackgroundActivityAccess.RESTRICTED
        } else {
            BackgroundActivityAccess.NOT_RESTRICTED
        }
    )
}

class DeviceAlarms(private val context: Context) : ExactAlarmScheduler {
    private val alarms = context.getSystemService(AlarmManager::class.java)

    override fun schedule(trigger: AlarmTrigger): AlarmIssue {
        if (!deviceAccess(context).exact) return AlarmIssue.EXACT_ALARMS
        return try {
            val showAlarm = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE
            )
            alarms.setAlarmClock(
                AlarmManager.AlarmClockInfo(trigger.atMillis, showAlarm),
                pending(trigger)
            )
            AlarmIssue.NONE
        } catch (_: SecurityException) {
            AlarmIssue.EXACT_ALARMS
        } catch (_: IllegalStateException) {
            AlarmIssue.SCHEDULING_FAILED
        }
    }

    override fun cancel(trigger: AlarmTrigger) {
        alarms.cancel(pending(trigger))
    }

    fun pending(trigger: AlarmTrigger): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, MeetingAlarmReceiver::class.java).setData(trigger.identity.toUri())
            .putExtra("at", trigger.atMillis),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}

fun readTrigger(intent: Intent): AlarmTrigger? {
    val uri = intent.data
    val path = uri?.pathSegments.orEmpty()
    if (uri?.scheme != "calendaralarm" || path.size != ALARM_KEY_PARTS) return null
    val event = path[0].toLongOrNull()
    val begin = path[1].toLongOrNull()
    val lead = LeadTime.entries.find { it.minutes.toString() == path[2] }
    val kind = TriggerKind.entries.find { it.name.equals(uri.host, ignoreCase = true) }
    val key = if (event != null && begin != null) AlarmKey(event, begin) else null
    return if (key == null || lead == null || kind == null) {
        null
    } else {
        AlarmTrigger(key, intent.getLongExtra("at", 0), kind, lead)
    }
}
