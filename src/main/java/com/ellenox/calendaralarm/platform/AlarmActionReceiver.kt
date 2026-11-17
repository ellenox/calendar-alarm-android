package com.ellenox.calendaralarm.platform

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.ellenox.calendaralarm.CalendarAlarmApplication
import kotlinx.coroutines.launch

class AlarmActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as CalendarAlarmApplication).container
        if (intent.action !in setOf("dismiss", "snooze")) return
        val key = intent.getStringExtra("actionKey")
        val alarm = container.ringing.alarms.value.find { it.trigger.actionKey == key } ?: return
        val pending = goAsync()
        container.scope.launch {
            try {
                container.finishAlarm(alarm, snooze = intent.action == "snooze")
            } finally {
                pending.finish()
            }
        }
    }
}
