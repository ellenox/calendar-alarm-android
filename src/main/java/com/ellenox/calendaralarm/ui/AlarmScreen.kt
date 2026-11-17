package com.ellenox.calendaralarm.ui

import androidx.compose.runtime.Composable
import com.ellenox.calendaralarm.application.AlarmPreview
import com.ellenox.calendaralarm.application.PreviewAction

@Composable
fun AlarmScreen(alarm: AlarmPreview, dispatch: (PreviewAction) -> Unit) {
    RingingSurface(
        title = "Test alarm",
        caption = if (alarm == AlarmPreview.SNOOZED) "Snoozed for 1 minute" else "",
        notice = null,
        count = 1,
        dismiss = { dispatch(PreviewAction.Dismiss) },
        snooze = { dispatch(PreviewAction.Snooze) },
        snoozed = alarm == AlarmPreview.SNOOZED
    )
}
