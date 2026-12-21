package com.ellenox.calendaralarm.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ellenox.calendaralarm.application.AlarmAccess
import com.ellenox.calendaralarm.application.AlarmIssue
import com.ellenox.calendaralarm.application.AlarmOff
import com.ellenox.calendaralarm.application.AlarmOperations
import com.ellenox.calendaralarm.application.AlarmSettingsStore
import com.ellenox.calendaralarm.application.AlarmSound
import com.ellenox.calendaralarm.application.AlarmTrigger
import com.ellenox.calendaralarm.application.Appearance
import com.ellenox.calendaralarm.application.CalendarReader
import com.ellenox.calendaralarm.application.CalendarSnapshot
import com.ellenox.calendaralarm.application.Destination
import com.ellenox.calendaralarm.application.OffScope
import com.ellenox.calendaralarm.application.PhoneMaker
import com.ellenox.calendaralarm.application.PreviewOutcome
import com.ellenox.calendaralarm.application.RestartGuide
import com.ellenox.calendaralarm.application.SetupAction
import com.ellenox.calendaralarm.application.SetupStage
import com.ellenox.calendaralarm.application.StoredSettings
import com.ellenox.calendaralarm.application.nextSetupStage
import com.ellenox.calendaralarm.application.previewEventFilter
import com.ellenox.calendaralarm.application.previousSetupStage
import com.ellenox.calendaralarm.application.restartGuide
import com.ellenox.calendaralarm.domain.AlarmSettings
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class LiveState(
    val snapshot: CalendarSnapshot = CalendarSnapshot(StoredSettings()),
    val access: AlarmAccess = AlarmAccess(),
    val destination: Destination = Destination.ALARMS,
    val loading: Boolean = true,
    val notice: String? = null,
    val undo: AlarmOff? = null,
    val initialized: Boolean = false,
    val restartGuide: RestartGuide = restartGuide(PhoneMaker.OTHER)
)

class LiveViewModel(
    private val operations: AlarmOperations,
    private val settings: AlarmSettingsStore,
    // Runs before the scan so a restart the boot receivers missed shows on this open.
    private val recordOpen: suspend () -> Unit = {},
    guide: RestartGuide = restartGuide(PhoneMaker.OTHER),
    changes: Flow<StoredSettings> = emptyFlow(),
    private val calendar: CalendarReader? = null,
    private val readAccess: () -> AlarmAccess
) : ViewModel() {
    var state by mutableStateOf(LiveState(restartGuide = guide))
        private set
    private val updates = Mutex()

    init {
        // Ringing actions can replace a quick alarm while this screen stays resumed.
        viewModelScope.launch {
            try {
                changes.map { it.quickAlarms }.distinctUntilChanged().collect { alarms ->
                    val snapshot = state.snapshot
                    val updated = snapshot.settings.copy(quickAlarms = alarms)
                    state = state.copy(snapshot = snapshot.copy(settings = updated))
                }
            } catch (_: IOException) {
                state = state.copy(notice = AlarmIssue.STORAGE_UNAVAILABLE.message)
            }
        }
    }

    fun navigate(destination: Destination) {
        state = state.copy(destination = destination)
    }

    fun refresh() {
        viewModelScope.launch {
            updates.withLock {
                recordOpen()
                load()
            }
        }
    }

    private suspend fun load(showLoading: Boolean = true) {
        state = state.copy(loading = showLoading, access = readAccess())
        val snapshot = operations.reconcile()
        state = state.copy(
            snapshot = snapshot, access = readAccess(), loading = false, initialized = true
        )
    }

    val previewFilter: PreviewFilter = { calendarId, draft ->
        val reader = calendar
        when {
            reader == null -> PreviewOutcome.Unavailable(AlarmIssue.PROVIDER_UNAVAILABLE)
            !readAccess().calendar -> PreviewOutcome.Unavailable(AlarmIssue.CALENDAR_ACCESS)
            else -> previewEventFilter(
                reader,
                state.snapshot.settings.alarms,
                calendarId,
                draft,
                System.currentTimeMillis()
            )
        }
    }

    fun change(transform: (AlarmSettings) -> AlarmSettings) {
        updateSettings(reconcile = true) { it.copy(alarms = transform(it.alarms)) }
    }

    val setSound: (AlarmSound) -> Unit = { value ->
        updateSettings { it.copy(sound = value) }
    }

    fun appearance(value: Appearance) {
        updateSettings { it.copy(appearance = value) }
    }

    fun setup(action: SetupAction) {
        updateSettings {
            val stage = when (action) {
                SetupAction.NEXT -> nextSetupStage(it.setupStage, readAccess(), it.alarms)
                SetupAction.BACK -> previousSetupStage(it.setupStage)
                SetupAction.DEFER -> SetupStage.DEFERRED
                SetupAction.RESUME -> SetupStage.CALENDARS
            }
            it.copy(setupStage = stage)
        }
    }

    val clearNotice: () -> Unit = {
        state = state.copy(notice = null, undo = null)
    }

    private fun updateSettings(
        reconcile: Boolean = false,
        transform: (StoredSettings) -> StoredSettings
    ) {
        viewModelScope.launch {
            updates.withLock {
                try {
                    val saved = settings.update(transform)
                    state = state.copy(snapshot = state.snapshot.copy(settings = saved))
                    if (reconcile) load(showLoading = false)
                } catch (_: IOException) {
                    state = state.copy(notice = "Settings could not be saved. Please try again.")
                }
            }
        }
    }

    val saveQuick: SaveQuick = { original, due, label, done ->
        viewModelScope.launch {
            updates.withLock {
                val result = operations.saveQuick(original, due, label)
                if (!result.saved) {
                    done(
                        if (result.issue == AlarmIssue.NONE) {
                            "Choose a future date and time."
                        } else {
                            result.issue.message
                        }
                    )
                    return@withLock
                }
                val undo = state.undo
                state = state.copy(
                    undo = if (undo?.trigger == original) null else undo,
                    notice = result.issue.takeUnless { it == AlarmIssue.NONE }?.message
                )
                done(null)
                load(showLoading = false)
            }
        }
    }

    fun setMasterPaused(paused: Boolean) {
        viewModelScope.launch {
            val issue = operations.setMasterPaused(paused)
            if (issue != AlarmIssue.NONE) {
                state = state.copy(notice = issue.message)
                return@launch
            }
            val snapshot = state.snapshot
            state = state.copy(
                snapshot = snapshot.copy(settings = snapshot.settings.copy(masterPaused = paused))
            )
            updates.withLock { load(showLoading = false) }
        }
    }

    fun testAlarm() {
        viewModelScope.launch {
            val issue = operations.testAlarm()
            state = state.copy(
                notice = if (issue == AlarmIssue.NONE) {
                    "Test alarm set for 5 seconds from now."
                } else {
                    issue.message
                }
            )
        }
    }

    fun setSkipped(trigger: AlarmTrigger, skip: Boolean) = setOff(AlarmOff(trigger), skip)

    val setOff: (AlarmOff, Boolean) -> Unit = { off, turnOff ->
        viewModelScope.launch {
            updates.withLock {
                val (trigger, scope, series) = off
                val issue = if (turnOff) {
                    operations.skip(trigger, scope, series)
                } else {
                    operations.restore(trigger, scope, series)
                }
                state = state.copy(
                    undo = off.takeIf { turnOff && issue == AlarmIssue.NONE },
                    notice = issue.message.takeIf { issue != AlarmIssue.NONE }
                        ?: offNotice(off, turnOff)
                )
                load()
            }
        }
    }
}

val AlarmIssue.message: String
    get() = when (this) {
        AlarmIssue.NONE -> "Alarms are ready"
        AlarmIssue.CALENDAR_ACCESS -> "Allow calendar access to choose calendars"
        AlarmIssue.NOTIFICATIONS -> "Enable high-priority alarm notifications"
        AlarmIssue.EXACT_ALARMS -> "Allow alarms & reminders for precise timing"
        AlarmIssue.PROVIDER_UNAVAILABLE -> "Device calendar is unavailable. Try refreshing."
        AlarmIssue.STORAGE_UNAVAILABLE -> "Settings are unavailable. Please try again."
        AlarmIssue.SCHEDULING_FAILED -> "Android could not schedule all alarms. Please retry."
        AlarmIssue.PLAYBACK_FAILED ->
            "Alarm playback was limited. Check sound and battery settings."
    }

private fun offNotice(off: AlarmOff, turnedOff: Boolean): String = when (off.scope) {
    OffScope.ALARM -> if (turnedOff) {
        "Alarm turned off. Other alarms are unchanged."
    } else {
        "Alarm restored if its time is still ahead."
    }
    OffScope.OCCURRENCE -> if (turnedOff) "Occurrence turned off." else "Occurrence turned on."
    OffScope.SERIES -> if (turnedOff) "Series turned off." else "Series turned on."
}
