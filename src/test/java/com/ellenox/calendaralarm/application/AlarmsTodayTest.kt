package com.ellenox.calendaralarm.application

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class AlarmsTodayTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val now = ZonedDateTime.of(2026, 11, 23, 9, 0, 0, 0, zone).toInstant().toEpochMilli()
    private val hour = 3_600_000L

    @Test fun `counts armed alarms and snoozes left before local midnight`() {
        val settings = StoredSettings(
            armed = mapOf(
                "1:${now + hour}:1" to now + hour - 60_000,
                "2:${now + 2 * hour}:1" to now + 2 * hour - 60_000,
                "3:${now - hour}:1" to now - hour - 60_000,
                "4:${now + 16 * hour}:1" to now + 16 * hour - 60_000
            ),
            snoozes = mapOf("5:${now - 60_000}:1" to now + 60_000)
        )
        assertEquals(3, alarmsLeftToday(settings, now, zone))
    }

    @Test fun `rung and skipped alarms are not counted`() {
        val rung = "1:${now + hour}:1"
        val skipped = "2:${now + 2 * hour}:1"
        val settings = StoredSettings(
            armed = mapOf(rung to now + hour, skipped to now + 2 * hour),
            consumed = mapOf(rung to now + 3 * hour),
            skipped = mapOf(skipped to now + 3 * hour),
            snoozes = mapOf(skipped to now + 60_000)
        )
        assertEquals(0, alarmsLeftToday(settings, now, zone))
    }

    @Test fun `midnight is the boundary in the phone's time zone`() {
        val lastMinute = ZonedDateTime.of(2026, 11, 23, 23, 59, 0, 0, zone).toInstant()
            .toEpochMilli()
        val settings = StoredSettings(
            armed = mapOf("1:a:1" to lastMinute, "2:b:1" to lastMinute + 60_000)
        )
        assertEquals(1, alarmsLeftToday(settings, now, zone))
    }
}
