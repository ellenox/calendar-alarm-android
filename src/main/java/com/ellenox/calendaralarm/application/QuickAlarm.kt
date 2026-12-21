package com.ellenox.calendaralarm.application

import com.ellenox.calendaralarm.domain.AlarmKey
import java.util.UUID

data class QuickAlarm(
    val atMillis: Long,
    val label: String,
    val id: Long = UUID.randomUUID().mostSignificantBits,
    val revision: Long = 0,
    val snoozed: Boolean = false
) {
    val title get() = label.ifBlank { "Quick alarm" }

    // Quick triggers use the two URI fields for stable ID and delivery revision.
    val trigger get() = AlarmTrigger(AlarmKey(id, revision), atMillis, TriggerKind.QUICK)

    fun encode() = "$id:$revision:$atMillis:$snoozed:$label"
}

private const val FIELD_COUNT = 5

fun decodeQuick(value: String): QuickAlarm? {
    val fields = value.split(':', limit = FIELD_COUNT)
    if (fields.size != FIELD_COUNT) return null
    val parts = fields.iterator()
    val id = parts.next().toLongOrNull()
    val revision = parts.next().toLongOrNull()
    val due = parts.next().toLongOrNull()
    val snoozed = parts.next().toBooleanStrictOrNull()
    return when {
        id == null || revision == null -> null
        due == null || snoozed == null -> null
        else -> QuickAlarm(due, parts.next(), id, revision, snoozed)
    }
}

data class QuickResult(val saved: Boolean, val issue: AlarmIssue = AlarmIssue.NONE)

fun StoredSettings.quick(trigger: AlarmTrigger): QuickAlarm? =
    quickAlarms.find { it.trigger == trigger }

internal fun scheduleQuick(
    scheduler: ExactAlarmScheduler,
    settings: StoredSettings,
    now: Long,
    blocked: AlarmIssue = AlarmIssue.NONE
): AlarmIssue {
    if (settings.masterPaused) return AlarmIssue.NONE
    var issue = AlarmIssue.NONE
    for (alarm in settings.quickAlarms) {
        if (alarm.atMillis > now && alarm.trigger.storageKey !in settings.skipped) {
            val result = if (blocked == AlarmIssue.NONE) {
                scheduler.schedule(alarm.trigger)
            } else {
                blocked
            }
            if (result != AlarmIssue.NONE) issue = result
        }
    }
    return issue
}

internal fun scheduleQuickIfAllowed(
    scheduler: ExactAlarmScheduler,
    trigger: AlarmTrigger,
    access: AlarmAccess
): AlarmIssue = if (access.alarmIssue == AlarmIssue.NONE) {
    scheduler.schedule(trigger)
} else {
    access.alarmIssue
}

internal fun StoredSettings.replaceQuick(
    old: QuickAlarm?,
    replacement: QuickAlarm?
): StoredSettings {
    val removed = old?.takeIf { replacement == null }?.trigger?.storageKey
    return copy(
        quickAlarms = quickAlarms.filterNot { it == old } + listOfNotNull(replacement),
        skipped = if (removed != null) skipped - removed else skipped
    )
}

internal fun StoredSettings.withoutExpiredQuick(through: Long): StoredSettings {
    val expired = quickAlarms.filter { it.atMillis <= through }
    return copy(
        quickAlarms = quickAlarms - expired.toSet(),
        skipped = skipped - expired.map { it.trigger.storageKey }
    )
}

internal suspend fun AlarmSettingsStore.pruneQuick(through: Long): StoredSettings {
    val current = read()
    if (current.quickAlarms.none { it.atMillis <= through }) return current
    return update { it.withoutExpiredQuick(through) }
}

internal suspend fun fireQuick(
    store: AlarmSettingsStore,
    settings: StoredSettings,
    trigger: AlarmTrigger,
    ringing: RingingOutput
): AlarmIssue {
    val quick = settings.quick(trigger)
    if (quick == null || trigger.storageKey in settings.skipped) return AlarmIssue.NONE
    store.update { it.copy(quickAlarms = it.quickAlarms - quick) }
    return ringing.start(RingingAlarm(trigger, quick.title, trigger.atMillis, settings.sound))
}
