package com.ellenox.calendaralarm

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import com.ellenox.calendaralarm.application.AlarmIssue
import com.ellenox.calendaralarm.application.StoredSettings
import com.ellenox.calendaralarm.ui.CalendarAlarmTheme
import java.io.IOException

class AlarmActivity : ComponentActivity() {
    private val container get() = (application as CalendarAlarmApplication).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        showOverLockScreen()
        setContent {
            val preferences by produceState(StoredSettings()) {
                value = try {
                    container.settings.read()
                } catch (_: IOException) {
                    StoredSettings(issue = AlarmIssue.STORAGE_UNAVAILABLE)
                }
            }
            val alarms by container.ringing.alarms.collectAsState()
            LaunchedEffect(alarms.isEmpty()) { if (alarms.isEmpty()) finish() }
            val current = alarms.firstOrNull()
            if (current != null) {
                CalendarAlarmTheme(preferences.appearance) {
                    ActivityAppearance(this)
                    ActiveAlarmContent(
                        container,
                        current,
                        alarms.size,
                        if (preferences.issue == AlarmIssue.STORAGE_UNAVAILABLE) {
                            "Appearance settings are unavailable."
                        } else {
                            null
                        }
                    )
                }
            }
        }
    }

    // API 26 needs the older window flags; newer Android uses the explicit activity methods.
    @Suppress("DEPRECATION")
    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}
