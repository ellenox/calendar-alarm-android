package com.ellenox.calendaralarm.application

import com.ellenox.calendaralarm.domain.AlarmKey
import com.ellenox.calendaralarm.domain.AlarmSettings
import com.ellenox.calendaralarm.domain.LeadTime
import com.ellenox.calendaralarm.domain.MeetingInstance

data class CalendarSource(val id: Long, val name: String, val account: String)

enum class AlarmIssue {
    NONE,
    CALENDAR_ACCESS,
    NOTIFICATIONS,
    EXACT_ALARMS,
    PROVIDER_UNAVAILABLE,
    STORAGE_UNAVAILABLE,
    SCHEDULING_FAILED,
    PLAYBACK_FAILED
}

enum class BackgroundActivityAccess { UNKNOWN, RESTRICTED, NOT_RESTRICTED }

data class AlarmAccess(
    val calendar: Boolean = false,
    val notifications: Boolean = false,
    val exact: Boolean = false,
    val fullScreen: Boolean = false,
    val unrestrictedBattery: Boolean = false,
    val backgroundActivity: BackgroundActivityAccess = BackgroundActivityAccess.UNKNOWN
) {
    val alarmIssue: AlarmIssue
        get() = when {
            !notifications -> AlarmIssue.NOTIFICATIONS
            !exact -> AlarmIssue.EXACT_ALARMS
            else -> AlarmIssue.NONE
        }
}

data class StoredSettings(
    val alarms: AlarmSettings = AlarmSettings(),
    val consumed: Map<String, Long> = emptyMap(),
    val snoozes: Map<String, Long> = emptyMap(),
    // Meeting checkpoints handed to AlarmManager, so a reboot can re-arm them before unlock.
    val armed: Map<String, Long> = emptyMap(),
    val lastScan: Long = 0,
    val issue: AlarmIssue = AlarmIssue.NONE,
    val skipped: Map<String, Long> = emptyMap(),
    val setupStage: SetupStage = SetupStage.WELCOME,
    val appearance: Appearance = Appearance.SYSTEM,
    val testAlarmAtMillis: Long? = null,
    // Settings.Global.BOOT_COUNT when a boot receiver or app open was last recorded.
    val lastBoot: Int? = null,
    val restartCheck: RestartCheck = RestartCheck.UNTESTED
)

enum class TriggerKind { MEETING, SNOOZE, TEST }

const val ALARM_KEY_PARTS = 3

data class AlarmTrigger(
    val key: AlarmKey,
    val atMillis: Long,
    val kind: TriggerKind,
    val leadTime: LeadTime = LeadTime.ONE
) {
    val storageKey: String get() = "${key.value}:${leadTime.minutes}"
    val identity: String get() =
        "calendaralarm://${kind.name.lowercase()}/${key.eventId}/" +
            "${key.instanceBeginMillis}/${leadTime.minutes}"
    val actionKey: String get() = "$identity/$atMillis"
}

data class RingingAlarm(val trigger: AlarmTrigger, val title: String, val beginMillis: Long)

data class CalendarSnapshot(
    val settings: StoredSettings,
    val calendars: List<CalendarSource> = emptyList(),
    val meetings: List<MeetingInstance> = emptyList(),
    val issue: AlarmIssue = AlarmIssue.NONE
)

class CalendarUnavailable(val issue: AlarmIssue) : Exception(issue.name)

interface CalendarReader {
    suspend fun calendars(): List<CalendarSource>
    suspend fun instances(
        fromMillis: Long,
        untilMillis: Long,
        calendarIds: Set<Long>
    ): List<MeetingInstance>
}

interface AlarmSettingsStore {
    suspend fun read(): StoredSettings
    suspend fun update(transform: (StoredSettings) -> StoredSettings): StoredSettings
}

interface ExactAlarmScheduler {
    fun schedule(trigger: AlarmTrigger): AlarmIssue
    fun cancel(trigger: AlarmTrigger)
}

interface RingingOutput {
    suspend fun start(alarm: RingingAlarm): AlarmIssue
}
