package com.ellenox.calendaralarm.platform

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.ellenox.calendaralarm.MainActivity
import com.ellenox.calendaralarm.R

private const val SNOOZE_FAILURE_ID = 45

fun showSnoozeFailure(context: Context) {
    val open = PendingIntent.getActivity(
        context,
        SNOOZE_FAILURE_ID,
        Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    context.getSystemService(NotificationManager::class.java).notify(
        SNOOZE_FAILURE_ID,
        Notification.Builder(context, ALARM_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Alarm stopped — snooze was not scheduled")
            .setContentText("Open Calendar Alarm to check permissions and alarm status.")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
    )
}
