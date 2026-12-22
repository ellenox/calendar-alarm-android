package com.ellenox.calendaralarm.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.ellenox.calendaralarm.application.SetupAction
import com.ellenox.calendaralarm.application.isActive
import com.ellenox.calendaralarm.domain.MeetingInstance
import kotlinx.coroutines.delay

@Composable
fun ConnectedApp(
    model: LiveViewModel,
    permission: (PermissionStep) -> Unit,
    openCalendar: (MeetingInstance) -> Unit,
    openAppSettings: () -> Unit = {},
    openAutostart: () -> Unit = {}
) {
    val state = model.state
    if (!state.initialized) {
        Box(
            Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) { CircularProgressIndicator() }
        return
    }
    if (state.snapshot.settings.setupStage.isActive) {
        OnboardingScreen(
            state,
            model::change,
            permission,
            { model.setup(SetupAction.NEXT) },
            { model.setup(SetupAction.BACK) },
            { model.setup(SetupAction.DEFER) },
            openAutostart = openAutostart
        )
        return
    }
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    AppSurface(
        state, model::navigate, model::change, model::appearance, permission,
        model::testAlarm, {
            model.setSkipped(it, true)
        }, { model.setSkipped(it, false) }, { model.setup(SetupAction.RESUME) },
        model.clearNotice, openCalendar, now, openAppSettings = openAppSettings,
        openAutostart = openAutostart,
        saveQuick = model.saveQuick,
        setSound = model.setSound,
        setMasterPaused = model::setMasterPaused,
        previewFilter = model.previewFilter,
        setOff = model.setOff
    )
}
