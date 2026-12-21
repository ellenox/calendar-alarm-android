package com.ellenox.calendaralarm.fixtures

import com.ellenox.calendaralarm.domain.MeetingInstance
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

// Invented display-only data. Sample mode never reads, persists, or schedules device events.
val sampleCalendars = listOf(
    SampleCalendar(1, "Work", "The everyday collaboration"),
    SampleCalendar(2, "Studio", "Ideas, reviews & good conversations"),
    SampleCalendar(3, "Personal", "A little space for everything else")
)

private val sampleDate = LocalDate.of(2026, 9, 9)
val sampleZone: ZoneOffset = ZoneOffset.UTC

private fun sampleTime(hour: Int, minute: Int): Long =
    sampleDate.atTime(LocalTime.of(hour, minute)).toInstant(sampleZone).toEpochMilli()

val sampleNow: Long = sampleTime(10, 42)
val sampleMeetings = listOf(
    MeetingInstance(101, 1, sampleTime(11, 0), sampleTime(11, 45), "Project review"),
    MeetingInstance(102, 2, sampleTime(13, 30), sampleTime(14, 0), "A fresh perspective"),
    MeetingInstance(
        103,
        1,
        sampleTime(15, 0),
        sampleTime(15, 30),
        "Team catch-up",
        seriesId = 103
    ),
    MeetingInstance(
        104,
        3,
        sampleTime(17, 0),
        sampleTime(18, 0),
        "Time to recharge",
        hasAttendeeData = false
    )
)
