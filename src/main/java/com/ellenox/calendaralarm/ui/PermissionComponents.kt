package com.ellenox.calendaralarm.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.graphics.Color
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

fun missingPermission(access: AlarmAccess): PermissionStep? = when {
    !access.calendar -> PermissionStep.CALENDAR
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
    calendars: () -> Unit,
    restart: () -> Unit = {}
) {
    val status = statusSummary(state)
    StatusStripContent(
        status.title,
        status.detail,
        status.attention,
        status.selected,
        when (status.action) {
            StatusAction.RESTART -> restart
            StatusAction.CALENDARS -> calendars
            StatusAction.SETUP -> setup
        }
    )
}

private enum class StatusAction { SETUP, CALENDARS, RESTART }

private data class StatusSummary(
    val title: String,
    val detail: String?,
    val attention: Boolean,
    val selected: Boolean,
    val action: StatusAction
)

private fun statusSummary(state: LiveState): StatusSummary {
    val missing = missingPermission(state.access)
    val issue = if (state.snapshot.issue != AlarmIssue.NONE) {
        state.snapshot.issue
    } else {
        state.snapshot.settings.issue
    }
    val selected = state.snapshot.settings.alarms.calendars.isNotEmpty()
    // A withheld boot broadcast outranks scan issues: alarms may already have been missed.
    val blocked = missing == null &&
        state.snapshot.settings.restartCheck == RestartCheck.BLOCKED
    val title = statusTitle(state.loading, missing, blocked, issue, selected)
    val detail = if (blocked && !state.loading) {
        "Your phone kept Calendar Alarm from starting. Tap to fix."
    } else {
        statusDetail(missing, issue)
    }
    val action = when {
        blocked -> StatusAction.RESTART
        missing == null && !selected -> StatusAction.CALENDARS
        else -> StatusAction.SETUP
    }
    return StatusSummary(
        title,
        detail,
        missing != null || blocked || issue != AlarmIssue.NONE,
        selected,
        action
    )
}

private fun statusTitle(
    loading: Boolean,
    missing: PermissionStep?,
    blocked: Boolean,
    issue: AlarmIssue,
    selected: Boolean
): String = when {
    loading -> "Checking calendars…"
    missing != null -> "Permission needed"
    blocked -> "Alarms paused after restart"
    issue != AlarmIssue.NONE -> "Alarms need attention"
    !selected -> "No calendars selected"
    else -> "Alarms are on"
}

private fun statusDetail(missing: PermissionStep?, issue: AlarmIssue): String? = when {
    missing == PermissionStep.CALENDAR -> "Allow calendar access to find meetings."
    missing == PermissionStep.NOTIFICATIONS -> "Allow notifications to receive alarms."
    missing == PermissionStep.EXACT_ALARMS -> "Allow exact alarms to ring on time."
    missing == PermissionStep.BATTERY -> "Allow unrestricted battery use for meeting alarms."
    missing == PermissionStep.BACKGROUND_ACTIVITY -> "Allow background activity for meeting alarms."
    issue != AlarmIssue.NONE -> issue.message
    else -> null
}

@Composable
private fun StatusStripContent(
    title: String,
    detail: String?,
    attention: Boolean,
    selected: Boolean,
    action: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(
            role = Role.Button,
            onClick = action
        ).background(
            if (attention) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
        ).heightIn(min = 44.dp).padding(
            horizontal = if (attention) 14.dp else 2.dp,
            vertical = if (attention) 14.dp else 0.dp
        ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            painterResource(
                when {
                    attention -> R.drawable.ic_design_bell
                    selected -> R.drawable.ic_design_check
                    else -> R.drawable.ic_design_calendar
                }
            ),
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = if (attention) Ink else MaterialTheme.colorScheme.tertiary
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                title,
                color = Ink,
                fontSize = 14.sp,
                fontWeight = if (attention) FontWeight.SemiBold else FontWeight.Medium
            )
            detail?.let { Text(it, color = Muted, fontSize = 14.sp) }
        }
        Icon(
            painterResource(R.drawable.ic_design_chevron),
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = Muted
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
