package com.ellenox.calendaralarm.platform

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import com.ellenox.calendaralarm.application.AlarmIssue
import com.ellenox.calendaralarm.application.AlarmSettingsStore
import com.ellenox.calendaralarm.application.Appearance
import com.ellenox.calendaralarm.application.SetupStage
import com.ellenox.calendaralarm.application.StoredSettings
import com.ellenox.calendaralarm.domain.AlarmSettings
import com.ellenox.calendaralarm.domain.LeadTime
import com.ellenox.calendaralarm.domain.MeetingMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first

class DeviceSettings(context: Context, scope: CoroutineScope) : AlarmSettingsStore {
    private val data = PreferenceDataStoreFactory.create(scope = scope) {
        context.preferencesDataStoreFile("calendar_alarm")
    }
    private val calendars = stringSetPreferencesKey("calendars")
    private val modes = stringSetPreferencesKey("calendar_modes")
    private val setupStage = stringPreferencesKey("setup_stage")
    private val appearance = stringPreferencesKey("appearance")
    private val leads = stringSetPreferencesKey("lead_times")
    private val overrides = stringSetPreferencesKey("calendar_lead_times")
    private val consumed = stringSetPreferencesKey("consumed")
    private val snoozes = stringSetPreferencesKey("snoozes")
    private val skipped = stringSetPreferencesKey("skipped")
    private val lastScan = longPreferencesKey("last_scan")
    private val issue = stringPreferencesKey("issue")
    private val testAlarmAt = longPreferencesKey("test_alarm_at")

    override suspend fun read(): StoredSettings = decode(data.data.first())

    override suspend fun update(transform: (StoredSettings) -> StoredSettings): StoredSettings {
        val result = data.edit { preferences ->
            val updated = transform(decode(preferences))
            preferences[calendars] = updated.alarms.calendars.map {
                "${it.key}:${it.value.name}"
            }.toSet()
            preferences[modes] = updated.alarms.calendarModes.map {
                "${it.key}:${it.value.name}"
            }.toSet()
            preferences[setupStage] = updated.setupStage.name
            preferences[appearance] = updated.appearance.name
            preferences[leads] = updated.alarms.leadTimes.map { it.name }.toSet()
            preferences[overrides] = updated.alarms.calendarLeadTimes.map {
                "${it.key}:${it.value.joinToString(",") { lead -> lead.name }}"
            }.toSet()
            preferences[consumed] = updated.consumed.map { "${it.key}=${it.value}" }.toSet()
            preferences[snoozes] = updated.snoozes.map { "${it.key}=${it.value}" }.toSet()
            preferences[skipped] = updated.skipped.map { "${it.key}=${it.value}" }.toSet()
            preferences[lastScan] = updated.lastScan
            preferences[issue] = updated.issue.name
            val testDue = updated.testAlarmAtMillis
            if (testDue == null) {
                preferences.remove(
                    testAlarmAt
                )
            } else {
                preferences[testAlarmAt] = testDue
            }
        }
        return decode(result)
    }

    private fun decode(
        preferences: androidx.datastore.preferences.core.Preferences
    ): StoredSettings {
        val selected = decodeModes(preferences[calendars])
        val savedModes = decodeModes(preferences[modes])
        val times = preferences[leads].orEmpty().mapNotNull { name ->
            LeadTime.entries.find { it.name == name }
        }.toSet()
        val custom = preferences[overrides].orEmpty().mapNotNull {
            val id = it.substringBefore(':').toLongOrNull()
            val names = it.substringAfter(':').split(',')
            val values = LeadTime.entries.filter { lead -> lead.name in names }.toSet()
            if (id == null || values.isEmpty()) null else id to values
        }.toMap()
        return StoredSettings(
            alarms = AlarmSettings(
                selected,
                times.ifEmpty { setOf(LeadTime.ONE) },
                custom,
                savedModes
            ),
            consumed = decodeEntries(preferences[consumed]),
            snoozes = decodeEntries(preferences[snoozes]),
            lastScan = preferences[lastScan] ?: 0,
            issue = AlarmIssue.entries.find { it.name == preferences[issue] } ?: AlarmIssue.NONE,
            skipped = decodeEntries(preferences[skipped]),
            setupStage = SetupStage.entries.find { it.name == preferences[setupStage] }
                ?: if (selected.isNotEmpty()) SetupStage.COMPLETE else SetupStage.WELCOME,
            appearance = Appearance.entries.find { it.name == preferences[appearance] }
                ?: Appearance.SYSTEM,
            testAlarmAtMillis = preferences[testAlarmAt]
        )
    }

    private fun decodeModes(entries: Set<String>?): Map<Long, MeetingMode> =
        entries.orEmpty().mapNotNull {
            val id = it.substringBefore(':').toLongOrNull()
            val mode = MeetingMode.entries.find { mode -> mode.name == it.substringAfter(':') }
            if (id == null || mode == null) null else id to mode
        }.toMap()

    private fun decodeEntries(entries: Set<String>?): Map<String, Long> =
        entries.orEmpty().mapNotNull {
            val value = it.substringAfter('=').toLongOrNull()
            if (value == null) null else it.substringBefore('=') to value
        }.toMap()
}
