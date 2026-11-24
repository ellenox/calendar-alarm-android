package com.ellenox.calendaralarm.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ellenox.calendaralarm.application.AlarmAccess
import com.ellenox.calendaralarm.application.AlarmIssue
import com.ellenox.calendaralarm.application.AlarmOperations
import com.ellenox.calendaralarm.application.AlarmSettingsStore
import com.ellenox.calendaralarm.application.AlarmTrigger
import com.ellenox.calendaralarm.application.Appearance
import com.ellenox.calendaralarm.application.CalendarSnapshot
import com.ellenox.calendaralarm.application.Destination
import com.ellenox.calendaralarm.application.PhoneMaker
import com.ellenox.calendaralarm.application.RestartGuide
import com.ellenox.calendaralarm.application.SetupAction
import com.ellenox.calendaralarm.application.SetupStage
import com.ellenox.calendaralarm.application.StoredSettings
import com.ellenox.calendaralarm.application.TriggerKind
import com.ellenox.calendaralarm.application.nextSetupStage
import com.ellenox.calendaralarm.application.previousSetupStage
import com.ellenox.calendaralarm.application.restartGuide
import com.ellenox.calendaralarm.domain.AlarmSettings
import java.io.IOException
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class LiveState(
    val snapshot: CalendarSnapshot = CalendarSnapshot(StoredSettings()),
    val access: AlarmAccess = AlarmAccess(),
    val destination: Destination = Destination.ALARMS,
    val loading: Boolean = true,
    val notice: String? = null,
    val undo: AlarmTrigger? = null,
    val initialized: Boolean = false,
    val restartGuide: RestartGuide = restartGuide(PhoneMaker.OTHER)
)

class LiveViewModel(
    private val operations: AlarmOperations,
    private val settings: AlarmSettingsStore,
    // Runs before the scan so a restart the boot receivers missed shows on this open.
    private val recordOpen: suspend () -> Unit = {},
    guide: RestartGuide = restartGuide(PhoneMaker.OTHER),
    private val readAccess: () -> AlarmAccess
) : ViewModel() {
    var state by mutableStateOf(LiveState(restartGuide = guide))
        private set
    private val updates = Mutex()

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

    fun change(transform: (AlarmSettings) -> AlarmSettings) {
        updateSettings(reconcile = true) { it.copy(alarms = transform(it.alarms)) }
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

    fun clearNotice() {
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

    fun setSkipped(trigger: AlarmTrigger, skip: Boolean) {
        viewModelScope.launch {
            updates.withLock {
                val issue = if (skip) operations.skip(trigger) else operations.restore(trigger)
                state = state.copy(
                    undo = if (
                        skip && issue == AlarmIssue.NONE && trigger.kind != TriggerKind.SNOOZE
                    ) {
                        trigger
                    } else {
                        null
                    },
                    notice = when {
                        issue != AlarmIssue.NONE -> issue.message
                        skip -> "Alert skipped. Other alerts are unchanged."
                        else -> "Skip removed. Checking whether this alert can be scheduled."
                    }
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
