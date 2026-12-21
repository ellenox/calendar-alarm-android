package com.ellenox.calendaralarm.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ellenox.calendaralarm.R
import com.ellenox.calendaralarm.application.AlarmAccess
import com.ellenox.calendaralarm.application.AlarmIssue
import com.ellenox.calendaralarm.application.BackgroundActivityAccess
import com.ellenox.calendaralarm.application.RestartCheck

fun missingPermission(access: AlarmAccess, quick: Boolean = false): PermissionStep? = when {
    !quick && !access.calendar -> PermissionStep.CALENDAR
    !access.notifications -> PermissionStep.NOTIFICATIONS
    !access.exact -> PermissionStep.EXACT_ALARMS
    !access.unrestrictedBattery -> PermissionStep.BATTERY
    access.backgroundActivity == BackgroundActivityAccess.RESTRICTED ->
        PermissionStep.BACKGROUND_ACTIVITY
    else -> null
}

fun isGranted(access: AlarmAccess, step: PermissionStep): Boolean = when (step) {
    PermissionStep.CALENDAR -> access.calendar
    PermissionStep.NOTIFICATIONS -> access.notifications
    PermissionStep.EXACT_ALARMS -> access.exact
    PermissionStep.FULL_SCREEN -> access.fullScreen
    PermissionStep.BATTERY -> access.unrestrictedBattery
    PermissionStep.BACKGROUND_ACTIVITY ->
        access.backgroundActivity == BackgroundActivityAccess.NOT_RESTRICTED
}

@Composable
fun PermissionSetup(state: LiveState, permission: (PermissionStep) -> Unit) {
    PermissionSettings(state.access, permission)
}

@Composable
fun PermissionSettings(access: AlarmAccess, permission: (PermissionStep) -> Unit) {
    var selected by rememberSaveable { mutableStateOf<PermissionStep?>(null) }
    SettingsGroup("Permissions") {
        PermissionStep.entries.forEach { step ->
            SettingsOptionRow(
                step.label,
                if (step == PermissionStep.BACKGROUND_ACTIVITY) {
                    when (access.backgroundActivity) {
                        BackgroundActivityAccess.UNKNOWN -> "Review"
                        BackgroundActivityAccess.RESTRICTED -> "Restricted"
                        BackgroundActivityAccess.NOT_RESTRICTED -> "Allowed"
                    }
                } else if (isGranted(
                        access,
                        step
                    )
                ) {
                    "Allowed"
                } else if (step == PermissionStep.FULL_SCREEN) "Allow" else "Needed",
                valueColor = if (!isGranted(access, step) && !step.optional) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    Muted
                },
                valueWeight = if (!isGranted(access, step) && !step.optional) {
                    FontWeight.SemiBold
                } else {
                    FontWeight.Normal
                }
            ) {
                selected = step
            }
        }
    }
    selected?.let { step ->
        PermissionDialog(step, isGranted(access, step), { permission(step) }) { selected = null }
    }
}

@Composable
fun PermissionDialog(step: PermissionStep, granted: Boolean, allow: () -> Unit, close: () -> Unit) {
    AppDialog(step.label, close, doneLabel = if (granted) "Done" else "Not now") {
        Text(step.explanation, color = Muted)
        if (!granted) {
            ActionButton(
                step.dialogAction,
                allow,
                inverted = step.alwaysRequest
            )
        }
    }
}

@Composable
fun PermissionCards(access: AlarmAccess, permission: (PermissionStep) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PermissionStep.entries.filter {
            it != PermissionStep.CALENDAR
        }.forEach { step ->
            OnboardingPermissionCard(step, isGranted(access, step)) { permission(step) }
        }
    }
}

@Composable
fun StatusStrip(
    state: LiveState,
    setup: () -> Unit,
    permission: (PermissionStep) -> Unit,
    restart: () -> Unit = {}
) {
    val quick = state.snapshot.settings.quickAlarms.isNotEmpty()
    val missing = missingPermission(state.access, quick) ?: missingPermission(state.access)
    val blocked = state.snapshot.settings.restartCheck == RestartCheck.BLOCKED
    val issue = state.snapshot.issue.takeUnless {
        it == AlarmIssue.NONE
    } ?: state.snapshot.settings.issue
    var selected by rememberSaveable { mutableStateOf<PermissionStep?>(null) }
    when {
        missing != null -> WarningRow("${missing.label} needed", missing.explanation) {
            selected = missing
        }
        blocked -> WarningRow(
            "Alarms paused after restart",
            "Your phone kept Calendar Alarm from starting. Tap to fix.",
            restart
        )
        issue != AlarmIssue.NONE -> WarningRow("Alarms need attention", issue.message, setup)
    }
    selected?.let { step ->
        PermissionDialog(
            step,
            isGranted(state.access, step),
            { permission(step) }
        ) { selected = null }
    }
}

@Composable
private fun WarningRow(title: String, detail: String, action: () -> Unit) {
    val warning = MaterialTheme.colorScheme.onSecondaryContainer
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = action)
            .background(MaterialTheme.colorScheme.secondaryContainer).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(painterResource(R.drawable.ic_design_bell), null, Modifier.size(18.dp), tint = warning)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = warning, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(detail, color = warning, fontSize = 14.sp)
        }
        Icon(
            painterResource(R.drawable.ic_design_chevron),
            null,
            Modifier.size(16.dp),
            tint = warning
        )
    }
}

val PermissionStep.label: String
    get() = when (this) {
        PermissionStep.CALENDAR -> "Calendar access"
        PermissionStep.NOTIFICATIONS -> "Notifications"
        PermissionStep.EXACT_ALARMS -> "Exact alarms"
        PermissionStep.FULL_SCREEN -> "Lock-screen alarms"
        PermissionStep.BATTERY -> "Unrestricted battery"
        PermissionStep.BACKGROUND_ACTIVITY -> "Allow background activity"
    }
val PermissionStep.action: String
    get() = when (this) {
        PermissionStep.CALENDAR -> "Allow calendar access"
        PermissionStep.NOTIFICATIONS -> "Allow notifications"
        PermissionStep.EXACT_ALARMS -> "Allow exact alarms"
        PermissionStep.FULL_SCREEN -> "Allow lock-screen alarms"
        PermissionStep.BATTERY -> "Allow unrestricted battery"
        PermissionStep.BACKGROUND_ACTIVITY -> "Open background activity settings"
    }
val PermissionStep.explanation: String
    get() = when (this) {
        PermissionStep.CALENDAR ->
            "Read calendars on this phone. Your events won’t be changed or uploaded."
        PermissionStep.NOTIFICATIONS -> "Show alarms with snooze and dismiss controls."
        PermissionStep.EXACT_ALARMS ->
            "Turn on Calendar Alarm in Alarms & reminders to ring at the times you choose, " +
                "even when your phone is idle."
        PermissionStep.BACKGROUND_ACTIVITY ->
            "Allow Calendar Alarm to check calendars in the background. In App battery usage, " +
                "enable background activity or choose Unrestricted. If app details opens, " +
                "select Battery first. Available controls vary by phone."
        PermissionStep.BATTERY ->
            "Allow unrestricted battery use to help Calendar Alarm check calendars while idle. " +
                "This may use more battery. Your phone may still delay background checks."
        PermissionStep.FULL_SCREEN ->
            "Optional. Show alarms on your lock screen when your phone allows it. " +
                "Alarms can still ring if this is off. While using another app on an unlocked " +
                "phone, Android shows a banner; tap it to open the alarm."
    }

val PermissionStep.dialogAction: String
    get() = when (this) {
        PermissionStep.CALENDAR -> "Allow access"
        PermissionStep.NOTIFICATIONS -> "Allow notifications"
        PermissionStep.EXACT_ALARMS -> "Open settings"
        PermissionStep.FULL_SCREEN, PermissionStep.BATTERY, PermissionStep.BACKGROUND_ACTIVITY ->
            "Allow"
    }

private val PermissionStep.optional: Boolean
    get() = this == PermissionStep.FULL_SCREEN

val PermissionStep.alwaysRequest: Boolean
    get() = this == PermissionStep.FULL_SCREEN || this == PermissionStep.BATTERY ||
        this == PermissionStep.BACKGROUND_ACTIVITY
