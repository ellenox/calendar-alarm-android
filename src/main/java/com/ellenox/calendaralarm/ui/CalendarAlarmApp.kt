package com.ellenox.calendaralarm.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ellenox.calendaralarm.application.AlarmAccess
import com.ellenox.calendaralarm.application.AlarmPreview
import com.ellenox.calendaralarm.application.AlarmTrigger
import com.ellenox.calendaralarm.application.CalendarSnapshot
import com.ellenox.calendaralarm.application.CalendarSource
import com.ellenox.calendaralarm.application.PreviewAction
import com.ellenox.calendaralarm.application.PreviewState
import com.ellenox.calendaralarm.application.SetupStage
import com.ellenox.calendaralarm.application.StoredSettings
import com.ellenox.calendaralarm.fixtures.sampleCalendars
import com.ellenox.calendaralarm.fixtures.sampleMeetings
import com.ellenox.calendaralarm.fixtures.sampleNow

@Composable
fun CalendarAlarmApp(model: PreviewViewModel = viewModel()) {
    PreviewApp(model.state, model::dispatch)
}

// Fixtures render the same screen and component tree as the device app.
@Composable
fun PreviewApp(state: PreviewState, dispatch: (PreviewAction) -> Unit) {
    var skipped by remember { mutableStateOf(emptyMap<String, Long>()) }
    var undo by remember { mutableStateOf<AlarmTrigger?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var popup by rememberSaveable { mutableStateOf<String?>(null) }
    val live = LiveState(
        snapshot = CalendarSnapshot(
            StoredSettings(
                alarms = state.settings,
                skipped = skipped,
                setupStage = SetupStage.COMPLETE,
                appearance = state.appearance
            ),
            sampleCalendars.map { CalendarSource(it.id, it.name, it.detail) },
            sampleMeetings
        ),
        access = AlarmAccess(true, true, true, true),
        destination = state.destination,
        loading = false,
        initialized = true,
        notice = notice,
        undo = undo
    )
    CalendarAlarmTheme(state.appearance) {
        if (state.alarm != AlarmPreview.CLOSED) {
            AlarmScreen(state.alarm, dispatch)
        } else {
            AppSurface(
                live, { dispatch(PreviewAction.Navigate(it)) },
                { transform -> dispatch(PreviewAction.SetSettings(transform(state.settings))) },
                { dispatch(PreviewAction.SetAppearance(it)) }, { popup = it.label }, {
                    dispatch(
                        PreviewAction.PreviewAlarm
                    )
                },
                { trigger ->
                    skipped = skipped + (trigger.storageKey to Long.MAX_VALUE)
                    undo = trigger
                    notice = "Alert turned off"
                },
                { trigger -> skipped = skipped - trigger.storageKey }, { popup = "Setup preview" },
                {
                    notice = null
                    undo = null
                }, { popup = "Calendar event" }, sampleNow
            )
        }
        popup?.let { title ->
            AppDialog(title, {
                popup = null
            }) {
                Text(
                    "Preview uses invented calendars and requests no device access."
                )
            }
        }
    }
}
