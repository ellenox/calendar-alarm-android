package com.ellenox.calendaralarm.platform

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.ellenox.calendaralarm.MainActivity
import com.ellenox.calendaralarm.R

internal const val CALENDAR_SCAN_CHANNEL = "calendar_scans"
private const val CALENDAR_SCAN_NOTIFICATION_ID = 0x4342

/**
 * An ongoing status notification. It is not a foreground service and keeps nothing alive; a
 * reboot clears it and it returns only when the app runs again, which makes it a visible check
 * that the phone let the app start after a restart. [alarmsToday] is null when unknown.
 */
internal fun showCalendarScanNotification(
    context: Context,
    calendarAccess: Boolean,
    alarmsToday: Int?,
    masterPaused: Boolean = false
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED
    ) {
        return
    }

    val notifications = context.getSystemService(NotificationManager::class.java)
    if (!notifications.areNotificationsEnabled()) return
    notifications.createNotificationChannel(
        NotificationChannel(
            CALENDAR_SCAN_CHANNEL,
            context.getString(R.string.calendar_scan_title),
            NotificationManager.IMPORTANCE_LOW
        )
    )
    val openApp = PendingIntent.getActivity(
        context,
        CALENDAR_SCAN_NOTIFICATION_ID,
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE
    )
    val message = when {
        masterPaused -> "All alarms paused"
        !calendarAccess -> context.getString(R.string.calendar_scan_permission)
        alarmsToday == null -> context.getString(R.string.calendar_scan_enabled)
        alarmsToday == 0 -> context.getString(R.string.calendar_scan_none_today)
        else -> context.resources.getQuantityString(
            R.plurals.calendar_scan_today,
            alarmsToday,
            alarmsToday
        )
    }
    try {
        notifications.notify(
            CALENDAR_SCAN_NOTIFICATION_ID,
            Notification.Builder(context, CALENDAR_SCAN_CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.calendar_scan_title))
                .setContentText(message)
                .setContentIntent(openApp)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .setShowWhen(false)
                .build()
        )
    } catch (_: SecurityException) {
        Log.w("CalendarAlarm", "status=calendar_scan_notification_denied")
    }
}
