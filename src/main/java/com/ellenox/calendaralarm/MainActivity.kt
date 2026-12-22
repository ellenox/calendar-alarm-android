package com.ellenox.calendaralarm

import android.Manifest
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.CalendarContract
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ellenox.calendaralarm.application.restartGuide
import com.ellenox.calendaralarm.domain.MeetingInstance
import com.ellenox.calendaralarm.platform.ALARM_CHANNEL
import com.ellenox.calendaralarm.platform.backgroundActivitySettingsIntent
import com.ellenox.calendaralarm.platform.batterySettingsIntent
import com.ellenox.calendaralarm.platform.detectedPhoneMaker
import com.ellenox.calendaralarm.platform.lockScreenSettingsIntent
import com.ellenox.calendaralarm.platform.openAutostartSettings
import com.ellenox.calendaralarm.platform.platformLockScreenAccess
import com.ellenox.calendaralarm.ui.CalendarAlarmTheme
import com.ellenox.calendaralarm.ui.ConnectedApp
import com.ellenox.calendaralarm.ui.LiveViewModel
import com.ellenox.calendaralarm.ui.PermissionStep

class MainActivity : ComponentActivity() {
    private val container get() = (application as CalendarAlarmApplication).container
    private val model by lazy {
        ViewModelProvider(
            this,
            viewModelFactory {
                initializer {
                    LiveViewModel(
                        container.operations,
                        container.settings,
                        { container.recordRestart(bootBroadcast = false) },
                        restartGuide(detectedPhoneMaker()),
                        container.settings.changes,
                        container.calendar,
                        container::access
                    )
                }
            }
        )[LiveViewModel::class.java]
    }
    private var blockedPermission by mutableStateOf(false)
    private val requestPermission =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
            blockedPermission = results.any { (permission, granted) ->
                !granted && !shouldShowRequestPermissionRationale(permission)
            }
            container.observeCalendar()
            model.refresh()
        }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CalendarAlarmTheme(model.state.snapshot.settings.appearance) {
                ActivityAppearance(this)
                val alarms by container.ringing.alarms.collectAsState()
                val alarm = alarms.firstOrNull()
                if (alarm == null) {
                    ConnectedApp(model, ::permission, ::openCalendar, openAppSettings = {
                        openSettings(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                "package:$packageName".toUri()
                            )
                        )
                    }, openAutostart = ::openAutostart)
                } else {
                    ActiveAlarmContent(container, alarm, alarms.size)
                }
                if (blockedPermission) {
                    AlertDialog(
                        onDismissRequest = { blockedPermission = false },
                        title = { Text("Permission needs your approval") },
                        text = {
                            Text(
                                "Android isn't showing a permission prompt. Open this app's " +
                                    "permissions and allow access to continue setup."
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                blockedPermission = false
                                openSettings(
                                    Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        "package:$packageName".toUri()
                                    )
                                )
                            }) { Text("Open app permissions") }
                        },
                        dismissButton = {
                            TextButton(onClick = { blockedPermission = false }) { Text("Not now") }
                        }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        container.observeCalendar()
        model.refresh()
    }

    private fun openCalendar(meeting: MeetingInstance) {
        try {
            startActivity(
                Intent(
                    Intent.ACTION_VIEW,
                    ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, meeting.eventId)
                )
                    .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, meeting.beginMillis)
                    .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, meeting.endMillis)
            )
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "No calendar app is available.", Toast.LENGTH_LONG).show()
        }
    }

    private fun permission(step: PermissionStep) {
        when (step) {
            PermissionStep.CALENDAR -> requestRuntime(Manifest.permission.READ_CALENDAR)
            PermissionStep.NOTIFICATIONS -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                ) {
                    requestRuntime(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    val enabled = getSystemService(NotificationManager::class.java)
                        .areNotificationsEnabled()
                    openSettings(
                        Intent(
                            if (enabled) {
                                Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS
                            } else {
                                Settings.ACTION_APP_NOTIFICATION_SETTINGS
                            }
                        )
                            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                            .putExtra(Settings.EXTRA_CHANNEL_ID, ALARM_CHANNEL)
                    )
                }
            }
            PermissionStep.EXACT_ALARMS -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    openSettings(
                        Intent(
                            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            "package:$packageName".toUri()
                        )
                    )
                }
            }
            PermissionStep.BATTERY -> requestUnrestrictedBattery()
            PermissionStep.BACKGROUND_ACTIVITY -> openSettings(
                backgroundActivitySettingsIntent(packageName)
            )
            PermissionStep.FULL_SCREEN -> openSettings(
                lockScreenSettingsIntent(
                    packageName,
                    platformLockScreenAccess(this)
                )
            )
        }
    }

    private fun openAutostart() {
        if (!openAutostartSettings(this)) {
            Toast.makeText(this, "Phone settings are unavailable.", Toast.LENGTH_LONG).show()
        }
    }

    private fun requestUnrestrictedBattery() {
        openSettings(
            batterySettingsIntent(packageName, container.access().unrestrictedBattery),
            fallback = Intent(Settings.ACTION_SETTINGS)
        )
    }

    private fun requestRuntime(permission: String) {
        if (checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) {
            model.refresh()
        } else {
            requestPermission.launch(arrayOf(permission))
        }
    }

    private fun openSettings(
        intent: Intent,
        fallback: Intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            "package:$packageName".toUri()
        )
    ) {
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            startActivity(fallback)
        } catch (_: SecurityException) {
            Toast.makeText(
                this,
                "This settings section is unavailable. Opening available settings instead.",
                Toast.LENGTH_LONG
            ).show()
            startActivity(fallback)
        }
    }
}
