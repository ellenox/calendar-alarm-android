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
import com.ellenox.calendaralarm.application.AlarmOff
import com.ellenox.calendaralarm.application.AlarmPreview
import com.ellenox.calendaralarm.application.AlarmSound
import com.ellenox.calendaralarm.application.CalendarSnapshot
import com.ellenox.calendaralarm.application.CalendarSource
import com.ellenox.calendaralarm.application.OffScope
import com.ellenox.calendaralarm.application.PreviewAction
import com.ellenox.calendaralarm.application.PreviewState
import com.ellenox.calendaralarm.application.QuickAlarm
import com.ellenox.calendaralarm.application.SetupStage
import com.ellenox.calendaralarm.application.StoredSettings
import com.ellenox.calendaralarm.application.filterPreview
import com.ellenox.calendaralarm.application.muteKey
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
    var quick by remember { mutableStateOf(emptyList<QuickAlarm>()) }
    var paused by rememberSaveable { mutableStateOf(false) }
    var skipped by remember { mutableStateOf(emptyMap<String, Long>()) }
    var undo by remember { mutableStateOf<AlarmOff?>(null) }
    var muted by remember { mutableStateOf(emptyMap<String, Long>()) }
    var notice by remember { mutableStateOf<String?>(null) }
    var popup by rememberSaveable { mutableStateOf<String?>(null) }
    var sound by rememberSaveable { mutableStateOf(AlarmSound.DEVICE_DEFAULT) }
    val live = LiveState(
        snapshot = CalendarSnapshot(
            StoredSettings(
                alarms = state.settings,
                masterPaused = paused,
                quickAlarms = quick,
                skipped = skipped,
                muted = muted,
                setupStage = SetupStage.COMPLETE,
                sound = sound,
                appearance = state.appearance
            ),
            sampleCalendars.map { CalendarSource(it.id, it.name, it.detail) },
            sampleMeetings
        ),
        access = AlarmAccess(true, true, true, true, unrestrictedBattery = true),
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
                    undo = AlarmOff(trigger)
                    notice = "Alert turned off"
                },
                { trigger -> skipped = skipped - trigger.storageKey }, { popup = "Setup preview" },
                {
                    notice = null
                    undo = null
                }, { popup = "Calendar event" }, sampleNow,
                saveQuick = { original, due, label, done ->
                    val old = quick.find { it.trigger == original }
                    val updated = due?.let {
                        old?.copy(atMillis = it, label = label) ?: QuickAlarm(it, label)
                    }
                    quick = quick.filterNot { it == old } + listOfNotNull(updated)
                    if (due == null && original != null) {
                        skipped = skipped - original.storageKey
                        undo = null
                        notice = null
                    }
                    done(null)
                },
                setSound = { sound = it },
                setMasterPaused = { paused = it },
                previewFilter = { id, draft ->
                    filterPreview(sampleMeetings, state.settings, id, draft, sampleNow)
                },
                setOff = { off, turnOff ->
                    val key = muteKey(off)
                    when {
                        key == null && turnOff -> {
                            skipped = skipped + (off.trigger.storageKey to Long.MAX_VALUE)
                            notice = "Alert turned off"
                        }
                        key == null -> skipped = skipped - off.trigger.storageKey
                        turnOff -> {
                            muted = muted + (key to Long.MAX_VALUE)
                            notice = "${off.scope.label} turned off."
                        }
                        else -> muted = muted - key
                    }
                    undo = off.takeIf { turnOff }
                }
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

private val OffScope.label: String
    get() = if (this == OffScope.SERIES) "Series" else "Occurrence"
