package com.ellenox.calendaralarm

import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.Intent
import android.provider.CalendarContract
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.ellenox.calendaralarm.application.AlarmIssue
import com.ellenox.calendaralarm.application.RingingAlarm
import com.ellenox.calendaralarm.ui.RingingScreen
import com.ellenox.calendaralarm.ui.message
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// One real action path for the foreground app and the lock-screen activity.
@Composable
fun ActiveAlarmContent(
    container: AppContainer,
    alarm: RingingAlarm,
    count: Int,
    notice: String? = null
) {
    val context = LocalContext.current
    fun finish(snooze: Boolean) {
        container.scope.launch {
            val issue = container.finishAlarm(alarm, snooze)
            withContext(Dispatchers.Main) {
                val message = when {
                    issue != AlarmIssue.NONE -> "Alarm stopped. ${issue.message}"
                    snooze -> "Alarm stopped. Snooze scheduled for 1 minute."
                    else -> "Alarm dismissed."
                }
                Toast.makeText(context.applicationContext, message, Toast.LENGTH_LONG).show()
            }
        }
    }
    RingingScreen(
        alarm,
        count,
        notice,
        dismiss = { finish(false) },
        snooze = { finish(true) },
        openCalendar = {
            try {
                context.startActivity(
                    Intent(
                        Intent.ACTION_VIEW,
                        ContentUris.withAppendedId(
                            CalendarContract.Events.CONTENT_URI,
                            alarm.trigger.key.eventId
                        )
                    ).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, alarm.beginMillis)
                )
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(context, "No calendar app is available.", Toast.LENGTH_LONG).show()
            }
        }
    )
}
