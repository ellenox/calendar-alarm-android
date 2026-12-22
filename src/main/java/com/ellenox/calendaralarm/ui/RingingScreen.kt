package com.ellenox.calendaralarm.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ellenox.calendaralarm.R
import com.ellenox.calendaralarm.application.RingingAlarm
import com.ellenox.calendaralarm.application.TriggerKind

@Composable
fun RingingScreen(
    alarm: RingingAlarm,
    count: Int,
    notice: String?,
    dismiss: () -> Unit,
    snooze: () -> Unit,
    openCalendar: () -> Unit
) {
    val test = alarm.trigger.kind == TriggerKind.TEST
    val quick = alarm.trigger.kind == TriggerKind.QUICK
    RingingSurface(
        title = if (test) "Test alarm" else alarm.title,
        caption = if (test || quick) {
            ""
        } else {
            "Meeting starts ${displayDate(
                alarm.beginMillis
            )} at ${displayTime(alarm.beginMillis)}"
        },
        notice = notice,
        count = count,
        dismiss = dismiss,
        snooze = snooze,
        openCalendar = if (test || quick) null else openCalendar
    )
}

@Composable
fun RingingSurface(
    title: String,
    caption: String,
    notice: String?,
    count: Int,
    dismiss: () -> Unit,
    snooze: () -> Unit,
    openCalendar: (() -> Unit)? = null,
    safeInsets: WindowInsets = WindowInsets.safeDrawing,
    snoozed: Boolean = false
) {
    BackHandler(onBack = dismiss)
    Box(
        Modifier.fillMaxSize().background(Paper).windowInsetsPadding(safeInsets),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            Modifier.widthIn(max = 600.dp).fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                Icon(
                    painterResource(R.drawable.ic_design_bell),
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                    tint = Accent
                )
                Text(
                    title,
                    color = Ink,
                    style = MaterialTheme.typography.headlineLarge,
                    textAlign = TextAlign.Center
                )
                if (caption.isNotEmpty()) Text(caption, color = Muted, textAlign = TextAlign.Center)
                if (count > 1) Text("$count alarms ringing · dismiss each to clear", color = Muted)
                notice?.let { Text(it, color = Muted) }
                if (openCalendar != null) {
                    TextButton(
                        onClick = openCalendar
                    ) { Text("Open in calendar") }
                }
            }
            if (!snoozed) ActionButton("Snooze · 1 minute", snooze)
            ActionButton(if (snoozed) "Done" else "Dismiss", dismiss, inverted = true)
        }
    }
}
