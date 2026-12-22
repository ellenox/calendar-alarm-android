package com.ellenox.calendaralarm.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextAlign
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
        val welcome = stage == SetupStage.WELCOME
        val scroll = key(stage) { rememberScrollState() }
        Box(
            Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets),
            contentAlignment = if (welcome) Alignment.Center else Alignment.TopCenter
        ) {
            Column(
                Modifier.widthIn(max = 600.dp).fillMaxWidth().verticalScroll(scroll).padding(24.dp),
                horizontalAlignment = if (welcome) {
                    Alignment.CenterHorizontally
                } else {
                    Alignment.Start
                },
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                if (!welcome) {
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
            ClockMark(Modifier.size(48.dp), Accent)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Meeting alarms",
                    color = Ink,
                    style = MaterialTheme.typography.headlineLarge,
                    textAlign = TextAlign.Center
                )
                Text(
                    "Choose your calendars and when alarms should ring.",
                    color = Muted,
                    textAlign = TextAlign.Center
                )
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
                subtitle = "Choose one or more times to ring before a meeting."
            )
            LeadTimePicker(state.snapshot.settings.alarms.leadTimes) { times ->
                change {
                    it.copy(leadTimes = times)
                }
            }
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
