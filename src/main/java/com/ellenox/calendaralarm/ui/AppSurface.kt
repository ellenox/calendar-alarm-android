package com.ellenox.calendaralarm.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ellenox.calendaralarm.application.AlarmIssue
import com.ellenox.calendaralarm.application.AlarmOff
import com.ellenox.calendaralarm.application.AlarmSound
import com.ellenox.calendaralarm.application.AlarmTrigger
import com.ellenox.calendaralarm.application.Appearance
import com.ellenox.calendaralarm.application.Destination
import com.ellenox.calendaralarm.application.PreviewOutcome
import com.ellenox.calendaralarm.domain.AlarmSettings
import com.ellenox.calendaralarm.domain.MeetingInstance

@Composable
fun AppSurface(
    state: LiveState,
    navigate: (Destination) -> Unit,
    change: ((AlarmSettings) -> AlarmSettings) -> Unit,
    appearance: (Appearance) -> Unit,
    permission: (PermissionStep) -> Unit,
    test: () -> Unit,
    skip: (AlarmTrigger) -> Unit,
    restore: (AlarmTrigger) -> Unit,
    resumeSetup: () -> Unit,
    clearNotice: () -> Unit,
    openCalendar: (MeetingInstance) -> Unit,
    now: Long,
    safeInsets: WindowInsets = WindowInsets.safeDrawing,
    openAppSettings: () -> Unit = {},
    setMasterPaused: (Boolean) -> Unit = {},
    openAutostart: () -> Unit = {},
    saveQuick: SaveQuick = { _, _, _, _ -> },
    setSound: (AlarmSound) -> Unit = {},
    previewFilter: PreviewFilter = { _, _ ->
        PreviewOutcome.Unavailable(
            AlarmIssue.PROVIDER_UNAVAILABLE
        )
    },
    setOff: (AlarmOff, Boolean) -> Unit = { off, turnOff ->
        if (turnOff) skip(off.trigger) else restore(off.trigger)
    }
) {
    val snackbar = remember { SnackbarHostState() }
    BackHandler(state.destination != Destination.ALARMS) { navigate(Destination.ALARMS) }
    LaunchedEffect(state.notice, state.undo) {
        state.notice?.let { notice ->
            val undo = state.undo
            val result = snackbar.showSnackbar(
                notice,
                actionLabel = if (undo != null) "Undo" else null,
                withDismissAction = true,
                duration = SnackbarDuration.Long
            )
            clearNotice()
            if (result == SnackbarResult.ActionPerformed && undo != null) setOff(undo, false)
        }
    }
    Scaffold(
        containerColor = Paper,
        contentWindowInsets = safeInsets,
        bottomBar = { BottomNavigation(state.destination, navigate, safeInsets) },
        snackbarHost = {
            SnackbarHost(snackbar) { data ->
                Snackbar(
                    data,
                    shape = RoundedCornerShape(12.dp),
                    containerColor = Ink,
                    contentColor = Paper,
                    actionColor = Paper,
                    dismissActionContentColor = Paper
                )
            }
        }
    ) { insets ->
        key(state.destination) {
            val scroll = rememberScrollState()
            Box(
                Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    Modifier.widthIn(
                        max = 600.dp
                    ).fillMaxSize().verticalScroll(scroll).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp)
                ) {
                    if (state.loading) LinearProgressIndicator()
                    when (state.destination) {
                        Destination.ALARMS -> ConnectedHome(
                            state,
                            skip,
                            restore,
                            saveQuick = saveQuick,
                            setMasterPaused = setMasterPaused,
                            permission = permission,
                            manage = { navigate(Destination.CALENDARS) },
                            setup = { navigate(Destination.SETTINGS) },
                            openCalendar = openCalendar,
                            now = now,
                            openAutostart = openAutostart,
                            setOff = setOff
                        )
                        Destination.CALENDARS -> CalendarsScreen(
                            state.snapshot.calendars,
                            state.snapshot.settings.alarms,
                            state.access.calendar,
                            change,
                            { permission(PermissionStep.CALENDAR) },
                            previewFilter
                        )
                        Destination.SETTINGS -> SettingsScreen(
                            state,
                            change,
                            appearance,
                            permission,
                            test,
                            resumeSetup,
                            openAppSettings,
                            openAutostart,
                            setSound
                        )
                    }
                }
            }
        }
    }
}
