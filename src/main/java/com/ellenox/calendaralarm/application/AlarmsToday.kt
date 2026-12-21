package com.ellenox.calendaralarm.application

import java.time.Instant
import java.time.ZoneId

/**
 * Alarms still set to ring before local midnight: the armed meeting checkpoints from the last
 * reconciliation and pending snoozes, minus ones already rung or skipped. Counts only; no
 * meeting content.
 */
fun alarmsLeftToday(settings: StoredSettings, nowMillis: Long, zone: ZoneId): Int {
    val midnight = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate().plusDays(1)
        .atStartOfDay(zone).toInstant().toEpochMilli()
    val today = nowMillis until midnight
    val meetings = settings.armed.count { (key, atMillis) ->
        atMillis in today && key !in settings.consumed && key !in settings.skipped
    }
    val snoozes = settings.snoozes.count { (key, due) ->
        due in today && key !in settings.skipped
    }
    return meetings + snoozes + settings.quickAlarms.count {
        it.atMillis in today && it.trigger.storageKey !in settings.skipped
    }
}
