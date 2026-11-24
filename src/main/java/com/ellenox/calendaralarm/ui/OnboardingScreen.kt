package com.ellenox.calendaralarm.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.ellenox.calendaralarm.R
import com.ellenox.calendaralarm.application.SetupStage
import com.ellenox.calendaralarm.application.canContinueSetup
import com.ellenox.calendaralarm.domain.AlarmSettings

@Composable
fun OnboardingScreen(
    state: LiveState,
    change: ((AlarmSettings) -> AlarmSettings) -> Unit,
    permission: (PermissionStep) -> Unit,
    next: () -> Unit,
    back: () -> Unit,
    later: () -> Unit,
    safeInsets: WindowInsets = WindowInsets.safeDrawing,
    openAutostart: () -> Unit = {}
) {
    val stage = state.snapshot.settings.setupStage
    BackHandler(stage != SetupStage.WELCOME, back)
    Scaffold(
        containerColor = Paper,
        contentWindowInsets = safeInsets,
        bottomBar = {
            Box(
                Modifier.fillMaxWidth().windowInsetsPadding(
                    safeInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                ),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    Modifier.widthIn(
                        max = 600.dp
                    ).fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp)
                ) {
                    ActionButton(
                        when (stage) {
                            SetupStage.WELCOME -> "Get started"
                            SetupStage.PERMISSIONS -> "Finish setup"
                            else -> "Continue"
                        },
                        next,
                        enabled = !state.loading && canContinueSetup(
                            stage, state.access, state.snapshot.settings.alarms
                        )
                    )
                    TextButton(
                        onClick = later,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.loading
                    ) {
                        Text("Set up later")
                    }
                }
            }
        }
    ) { insets ->
        val scroll = key(stage) { rememberScrollState() }
        Box(
            Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                Modifier.widthIn(max = 600.dp).fillMaxSize().verticalScroll(scroll).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                BrandHeader()
                if (stage != SetupStage.WELCOME) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = back) {
                            Icon(
                                painter = painterResource(R.drawable.ic_design_back),
                                contentDescription = "Back",
                                modifier = Modifier.size(24.dp),
                                tint = Ink
                            )
                        }
                        val index = when (stage) {
                            SetupStage.CALENDARS -> 1
                            SetupStage.TIMING -> 2
                            else -> 3
                        }
                        Text("Step $index of 3", Modifier.weight(1f), color = Muted)
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            repeat(3) { dot ->
                                Box(
                                    Modifier.size(width = 20.dp, height = 4.dp).background(
                                        if (dot < index) Ink else Line,
                                        CircleShape
                                    )
                                )
                            }
                        }
                    }
                }
                OnboardingContent(stage, state, change, permission, openAutostart)
                state.notice?.let { Text(it, color = Muted) }
            }
        }
    }
}

@Composable
private fun OnboardingContent(
    stage: SetupStage,
    state: LiveState,
    change: ((AlarmSettings) -> AlarmSettings) -> Unit,
    permission: (PermissionStep) -> Unit,
    openAutostart: () -> Unit
) {
    when (stage) {
        SetupStage.WELCOME -> {
            RaisedPanel {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    SignalDial(Modifier.size(150.dp))
                }
            }
            PageTitle(
                title = "Meeting alarms",
                subtitle = "Choose your calendars and when alarms should ring."
            )
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                WelcomeFact(R.drawable.ic_design_calendar, "Works with calendars on your phone")
                WelcomeFact(R.drawable.ic_design_shield, "Your events stay on your device")
                WelcomeFact(R.drawable.ic_design_check, "No account needed")
            }
        }
        SetupStage.CALENDARS -> {
            PageTitle(
                title = "Choose calendars",
                subtitle = "Turn on the calendars you want alarms for."
            )
            if (state.access.calendar) {
                CalendarList(
                    state.snapshot.calendars,
                    state.snapshot.settings.alarms,
                    change,
                    compact = true
                )
                if (state.snapshot.calendars.isEmpty()) {
                    OutlineNote(
                        "No device calendars found",
                        "Add or sync a calendar in your calendar app."
                    )
                }
                Text(
                    "All timed events are included by default. " +
                        "You can choose meetings only in calendar settings.",
                    color = Muted
                )
            } else {
                CalendarAccessCard { permission(PermissionStep.CALENDAR) }
            }
        }
        SetupStage.TIMING -> {
            PageTitle(
                title = "Choose alarm times",
                subtitle = "Set how long before a meeting each alarm rings."
            )
            RaisedPanel {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ClockMark()
                    Text(timingSummary(state.snapshot.settings.alarms.leadTimes))
                }
            }
            LeadTimePicker(state.snapshot.settings.alarms.leadTimes) { times ->
                change {
                    it.copy(leadTimes = times)
                }
            }
            Text("You can choose more than one time.", color = Muted)
        }
        SetupStage.PERMISSIONS -> {
            PageTitle(
                title = "Allow alarms",
                subtitle = "Allow notifications and exact alarms so your meetings can ring on time."
            )
            if (!state.access.calendar) CalendarAccessCard { permission(PermissionStep.CALENDAR) }
            if (state.snapshot.settings.alarms.calendars.isEmpty()) {
                Text(
                    "Go back to choose a calendar before finishing setup.",
                    color = Muted
                )
            }
            PermissionCards(state.access, permission)
            var showRestart by rememberSaveable { mutableStateOf(false) }
            RestartCard(state.restartGuide) { showRestart = true }
            if (showRestart) {
                RestartGuideDialog(
                    state.restartGuide,
                    state.snapshot.settings.restartCheck,
                    openAutostart
                ) { showRestart = false }
            }
        }
        else -> Unit
    }
}

@Composable
private fun WelcomeFact(@DrawableRes icon: Int, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = Ink
        )
        Text(text)
    }
}
