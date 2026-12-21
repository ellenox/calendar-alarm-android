package com.ellenox.calendaralarm.application

import com.ellenox.calendaralarm.domain.AlarmKey
import com.ellenox.calendaralarm.domain.MeetingInstance

enum class OffScope { ALARM, OCCURRENCE, SERIES }

data class AlarmOff(
    val trigger: AlarmTrigger,
    val scope: OffScope = OffScope.ALARM,
    val seriesId: Long? = null
)

fun occurrenceMuteKey(key: AlarmKey): String = "occurrence:${key.value}"

fun seriesMuteKey(seriesId: Long): String = "series:$seriesId"

fun muteKey(off: AlarmOff): String? = when (off.scope) {
    OffScope.ALARM -> null
    OffScope.OCCURRENCE -> occurrenceMuteKey(off.trigger.key)
    OffScope.SERIES -> off.seriesId?.let(::seriesMuteKey)
}

fun offScope(
    settings: StoredSettings,
    trigger: AlarmTrigger,
    seriesId: Long? = trigger.key.eventId
): OffScope? {
    // Quick alarm ids share a number space with calendar events, so only their own skip applies.
    val calendarAlarm = trigger.kind != TriggerKind.QUICK
    return when {
        calendarAlarm && seriesId != null && seriesMuteKey(seriesId) in settings.muted ->
            OffScope.SERIES
        calendarAlarm && occurrenceMuteKey(trigger.key) in settings.muted -> OffScope.OCCURRENCE
        trigger.storageKey in settings.skipped -> OffScope.ALARM
        else -> null
    }
}

fun covers(off: AlarmOff, key: AlarmKey): Boolean = when (off.scope) {
    OffScope.ALARM -> false
    OffScope.OCCURRENCE -> key == off.trigger.key
    OffScope.SERIES -> off.seriesId != null && key.eventId == off.seriesId
}

internal fun seriesLookup(meetings: List<MeetingInstance>): (AlarmKey) -> Long? {
    val scanned = meetings.associate { it.key to it.seriesId }
    return { key -> if (key in scanned) scanned[key] else key.eventId }
}

internal suspend fun mute(
    store: AlarmSettingsStore,
    scheduler: ExactAlarmScheduler,
    off: AlarmOff,
    now: Long
): AlarmIssue {
    val key = muteKey(off) ?: return AlarmIssue.NONE
    val expiry = if (off.scope == OffScope.SERIES) {
        Long.MAX_VALUE
    } else {
        off.trigger.key.instanceBeginMillis + RETENTION_MILLIS
    }
    val before = store.read()
    store.update {
        it.copy(
            muted = it.muted + (key to expiry),
            // Keep a future snooze visible for Undo while delivery is blocked.
            snoozes = it.snoozes.filterNot { (snooze, due) -> due <= now && covers(off, snooze) },
            armed = it.armed.filterKeys { checkpoint -> !covers(off, checkpoint) }
        )
    }
    trackedTriggers(before).filter { covers(off, it.key) }.forEach(scheduler::cancel)
    return AlarmIssue.NONE
}

internal suspend fun unmute(store: AlarmSettingsStore, off: AlarmOff, now: Long): AlarmIssue {
    val key = muteKey(off) ?: return AlarmIssue.NONE
    store.update {
        it.copy(
            muted = it.muted - key,
            snoozes = it.snoozes.filterNot { (snooze, due) -> due <= now && covers(off, snooze) }
        )
    }
    return AlarmIssue.NONE
}

private fun covers(off: AlarmOff, storageKey: String): Boolean =
    decodeSnooze(storageKey, 0)?.let { covers(off, it.key) } == true

internal fun cancelMutedAlarms(
    scheduler: ExactAlarmScheduler,
    meetings: List<MeetingInstance>,
    settings: StoredSettings,
    now: Long
): Map<String, Long> {
    val series = meetings.associate { it.key to it.seriesId }
    val muted = trackedTriggers(settings).filter { trigger ->
        trigger.key in series &&
            offScope(settings, trigger, series[trigger.key]) in MUTED_SCOPES
    }
    muted.forEach(scheduler::cancel)
    return muted.filter { it.kind == TriggerKind.MEETING }.associate {
        it.storageKey to (maxOf(now, it.key.instanceBeginMillis) + RETENTION_MILLIS)
    }
}

private val MUTED_SCOPES = setOf(OffScope.OCCURRENCE, OffScope.SERIES)
