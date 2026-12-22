package com.ellenox.calendaralarm.ui

data class AlarmInfo(
    val title: String,
    val timing: String,
    val detail: String? = null,
    val rowTiming: String = timing
)
