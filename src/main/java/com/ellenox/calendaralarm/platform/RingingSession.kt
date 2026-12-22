package com.ellenox.calendaralarm.platform

import android.content.Context
import android.content.Intent
import com.ellenox.calendaralarm.application.AlarmIssue
import com.ellenox.calendaralarm.application.RingingAlarm
import com.ellenox.calendaralarm.application.RingingOutput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

class RingingSession(private val context: Context) : RingingOutput {
    private val current = MutableStateFlow<List<RingingAlarm>>(emptyList())
    val alarms = current.asStateFlow()

    override suspend fun stopAll() = withContext(Dispatchers.Main) {
        current.value = emptyList()
    }

    override suspend fun start(alarm: RingingAlarm): AlarmIssue = withContext(Dispatchers.Main) {
        if (current.value.any {
                it.trigger.storageKey == alarm.trigger.storageKey
            }
        ) {
            return@withContext AlarmIssue.NONE
        }
        current.value = current.value + alarm
        try {
            context.startForegroundService(Intent(context, AlarmRingingService::class.java))
            AlarmIssue.NONE
        } catch (_: IllegalStateException) {
            current.value = current.value - alarm
            AlarmIssue.PLAYBACK_FAILED
        } catch (_: SecurityException) {
            current.value = current.value - alarm
            AlarmIssue.PLAYBACK_FAILED
        }
    }

    suspend fun remove(alarm: RingingAlarm): Boolean = withContext(Dispatchers.Main) {
        if (alarm !in current.value) return@withContext false
        current.value = current.value - alarm
        true
    }
}
