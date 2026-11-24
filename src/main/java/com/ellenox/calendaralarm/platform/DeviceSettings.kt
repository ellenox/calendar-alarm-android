package com.ellenox.calendaralarm.platform

import android.content.Context
import android.os.UserManager
import android.provider.Settings
import android.util.Log
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import com.ellenox.calendaralarm.application.AlarmIssue
import com.ellenox.calendaralarm.application.AlarmSettingsStore
import com.ellenox.calendaralarm.application.Appearance
import com.ellenox.calendaralarm.application.RestartCheck
import com.ellenox.calendaralarm.application.SetupStage
import com.ellenox.calendaralarm.application.StoredSettings
import com.ellenox.calendaralarm.domain.AlarmSettings
import com.ellenox.calendaralarm.domain.LeadTime
import com.ellenox.calendaralarm.domain.MeetingMode
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private const val SETTINGS_NAME = "calendar_alarm"

/**
 * Settings live in device-protected storage so alarms can be re-armed and ring before the first
 * unlock after a reboot. The file holds only IDs, offsets, and timestamps, never meeting content.
 */
class DeviceSettings(
    private val context: Context,
    private val scope: CoroutineScope
) : AlarmSettingsStore {
    // Opened on first use: a process started before unlock must not bind to an empty file while
    // the credential-encrypted copy still awaits migration.
    private val data by lazy {
        PreferenceDataStoreFactory.create(scope = scope) { settingsFile(context) }
    }
    private val calendars = stringSetPreferencesKey("calendars")
    private val modes = stringSetPreferencesKey("calendar_modes")
    private val setupStage = stringPreferencesKey("setup_stage")
    private val appearance = stringPreferencesKey("appearance")
    private val leads = stringSetPreferencesKey("lead_times")
    private val overrides = stringSetPreferencesKey("calendar_lead_times")
    private val consumed = stringSetPreferencesKey("consumed")
    private val snoozes = stringSetPreferencesKey("snoozes")
    private val armed = stringSetPreferencesKey("armed")
    private val skipped = stringSetPreferencesKey("skipped")
    private val lastScan = longPreferencesKey("last_scan")
    private val issue = stringPreferencesKey("issue")
    private val testAlarmAt = longPreferencesKey("test_alarm_at")
    private val lastBoot = intPreferencesKey("last_boot")
    private val restartCheck = stringPreferencesKey("restart_check")

    override suspend fun read(): StoredSettings = decode(data.data.first())

    /** Every saved state, starting with the current one. */
    val changes: Flow<StoredSettings> get() = data.data.map(::decode)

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
            preferences[armed] = updated.armed.map { "${it.key}=${it.value}" }.toSet()
            preferences[skipped] = updated.skipped.map { "${it.key}=${it.value}" }.toSet()
            preferences[lastScan] = updated.lastScan
            preferences[issue] = updated.issue.name
            preferences[restartCheck] = updated.restartCheck.name
            val boot = updated.lastBoot
            if (boot == null) preferences.remove(lastBoot) else preferences[lastBoot] = boot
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
            armed = decodeEntries(preferences[armed]),
            lastScan = preferences[lastScan] ?: 0,
            issue = AlarmIssue.entries.find { it.name == preferences[issue] } ?: AlarmIssue.NONE,
            skipped = decodeEntries(preferences[skipped]),
            setupStage = SetupStage.entries.find { it.name == preferences[setupStage] }
                ?: if (selected.isNotEmpty()) SetupStage.COMPLETE else SetupStage.WELCOME,
            appearance = Appearance.entries.find { it.name == preferences[appearance] }
                ?: Appearance.SYSTEM,
            testAlarmAtMillis = preferences[testAlarmAt],
            lastBoot = preferences[lastBoot],
            restartCheck = RestartCheck.entries.find { it.name == preferences[restartCheck] }
                ?: RestartCheck.UNTESTED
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

/** Android's restart counter, or null where the device does not report it. */
fun bootCount(context: Context): Int? =
    Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
        .takeIf { it >= 0 }

/** Whether saved alarm state exists where a locked, freshly booted device can read it. */
fun settingsReadableBeforeUnlock(context: Context): Boolean = deviceSettingsFile(context).exists()

// Built from the device-protected filesDir directly: preferencesDataStoreFile() resolves through
// applicationContext, which maps a device-protected context back to credential storage.
private fun deviceSettingsFile(context: Context): File = File(
    context.createDeviceProtectedStorageContext().filesDir,
    "datastore/$SETTINGS_NAME.preferences_pb"
)

private fun settingsFile(context: Context): File {
    val device = deviceSettingsFile(context)
    val credential = context.preferencesDataStoreFile(SETTINGS_NAME)
    // A remaining credential-encrypted file is the authoritative pre-migration copy. It can only
    // be seen, and moved, after unlock.
    val pending = context.getSystemService(UserManager::class.java).isUserUnlocked &&
        credential.absolutePath != device.absolutePath && credential.exists()
    return if (pending && !moveFile(credential, device)) credential else device
}

private fun moveFile(from: File, to: File): Boolean = try {
    to.parentFile?.mkdirs()
    to.delete()
    if (!from.renameTo(to)) {
        from.copyTo(to, overwrite = true)
        from.delete()
    }
    true
} catch (_: IOException) {
    to.delete()
    Log.w("CalendarAlarm", "status=settings_migration_failed")
    false
}
