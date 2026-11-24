package com.ellenox.calendaralarm.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ellenox.calendaralarm.R
import com.ellenox.calendaralarm.application.Appearance
import com.ellenox.calendaralarm.application.RestartCheck
import com.ellenox.calendaralarm.domain.AlarmSettings

private enum class SettingsPopup { TIMES, APPEARANCE }

@Composable
fun SettingsScreen(
    state: LiveState,
    change: ((AlarmSettings) -> AlarmSettings) -> Unit,
    appearance: (Appearance) -> Unit,
    permission: (PermissionStep) -> Unit,
    test: () -> Unit,
    resumeSetup: () -> Unit,
    openAppSettings: () -> Unit = {},
    openAutostart: () -> Unit = {}
) {
    val uriHandler = LocalUriHandler.current
    var popup by rememberSaveable { mutableStateOf<SettingsPopup?>(null) }
    var showPermissions by rememberSaveable { mutableStateOf(false) }
    var showRestart by rememberSaveable { mutableStateOf(false) }
    val restart = state.snapshot.settings.restartCheck
    PageTitle(title = "Settings")
    if (missingPermission(state.access) != null) {
        StatusStrip(state, { showPermissions = true }, resumeSetup) { showRestart = true }
    }
    SettingsGroup("Alarms") {
        SettingsOptionRow(
            "Alarm times",
            leading = R.drawable.ic_design_clock
        ) {
            popup = SettingsPopup.TIMES
        }
        SettingsOptionRow("Snooze", "1 minute")
        SettingsOptionRow("Sound", "Default alarm sound")
        SettingsOptionRow(
            "Test alarm",
            leading = R.drawable.ic_design_play,
            showChevron = false,
            onClick = test
        )
    }
    SettingsGroup("Display") {
        SettingsOptionRow(
            "Appearance",
            state.snapshot.settings.appearance.label,
            leading = R.drawable.ic_design_appearance
        ) {
            popup = SettingsPopup.APPEARANCE
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PermissionSettings(state.access, permission)
    }
    SettingsGroup("Reliability") {
        SettingsOptionRow(
            "Alarms after restart",
            restart.label,
            leading = R.drawable.ic_design_bell,
            valueColor = if (restart == RestartCheck.BLOCKED) {
                MaterialTheme.colorScheme.onSecondaryContainer
            } else {
                Muted
            },
            valueWeight = if (restart == RestartCheck.BLOCKED) {
                FontWeight.SemiBold
            } else {
                FontWeight.Normal
            }
        ) {
            showRestart = true
        }
    }
    SettingsGroup("About") {
        SettingsOptionRow("Privacy", leading = R.drawable.ic_design_shield) {
            uriHandler.openUri("https://cal-alarm.ellenox.com/privacy/")
        }
    }
    Text("Calendar Alarm", Modifier.fillMaxWidth(), color = Muted, textAlign = TextAlign.Center)
    when (popup) {
        SettingsPopup.TIMES -> AppDialog("Alarm times", { popup = null }) {
            Text("Choose when alarms ring before a meeting.", color = Muted)
            LeadTimePicker(state.snapshot.settings.alarms.leadTimes) { times ->
                change {
                    it.copy(leadTimes = times)
                }
            }
            Text("Calendars use these times unless you set their own.", color = Muted)
            Text(timingSummary(state.snapshot.settings.alarms.leadTimes), color = Muted)
        }
        SettingsPopup.APPEARANCE -> AppDialog("Appearance", { popup = null }) {
            Appearance.entries.forEach { option ->
                ChoiceRow(
                    if (option == Appearance.SYSTEM) "Use device setting" else option.label,
                    selected = option == state.snapshot.settings.appearance
                ) {
                    appearance(option)
                }
            }
        }
        null -> Unit
    }
    if (showRestart) {
        RestartGuideDialog(state.restartGuide, restart, openAutostart) { showRestart = false }
    }
    if (showPermissions) {
        AppDialog("Alarm permissions", {
            showPermissions = false
        }) { PermissionSettings(state.access, permission) }
    }
}

val Appearance.label: String
    get() = when (this) {
        Appearance.SYSTEM -> "Device setting"
        Appearance.LIGHT -> "Light"
        Appearance.DARK -> "Dark"
    }
