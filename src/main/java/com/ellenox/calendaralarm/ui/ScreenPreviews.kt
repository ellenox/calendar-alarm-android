package com.ellenox.calendaralarm.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ellenox.calendaralarm.application.AlarmPreview
import com.ellenox.calendaralarm.application.Destination
import com.ellenox.calendaralarm.application.PreviewState

@Preview(name = "01 · Alarms", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun HomePreview() {
    CalendarAlarmTheme { PreviewApp(PreviewState()) {} }
}

@Preview(name = "02 · Calendars", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun CalendarsPreview() {
    CalendarAlarmTheme {
        PreviewApp(PreviewState(destination = Destination.CALENDARS)) {}
    }
}

@Preview(name = "03 · Settings", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun SettingsPreview() {
    CalendarAlarmTheme {
        PreviewApp(PreviewState(destination = Destination.SETTINGS)) {}
    }
}

@Preview(name = "04 · Alarm", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun RingingPreview() {
    CalendarAlarmTheme { AlarmScreen(AlarmPreview.RINGING) {} }
}

@Preview(name = "05 · Large text", fontScale = 1.5f, widthDp = 360, heightDp = 800)
@Composable
private fun LargeTextPreview() {
    CalendarAlarmTheme { PreviewApp(PreviewState()) {} }
}

@Preview(name = "06 · Dark alarms", widthDp = 393, heightDp = 852)
@Composable
private fun DarkHomePreview() {
    PreviewApp(PreviewState(appearance = com.ellenox.calendaralarm.application.Appearance.DARK)) {}
}

@Preview(name = "07 · Welcome", widthDp = 393, heightDp = 852)
@Composable
private fun WelcomePreview() {
    CalendarAlarmTheme {
        OnboardingScreen(LiveState(loading = false), {}, {}, {}, {}, {})
    }
}

@Preview(name = "08 · Shared components", widthDp = 393, heightDp = 852)
@Composable
private fun ComponentsPreview() {
    CalendarAlarmTheme {
        androidx.compose.foundation.layout.Column(
            androidx.compose.ui.Modifier.padding(24.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(20.dp)
        ) {
            SectionHeading("Calendars")
            CalendarCard(
                com.ellenox.calendaralarm.application.CalendarSource(1, "Work", "Invented account"),
                com.ellenox.calendaralarm.domain.AlarmSettings(),
                {},
                {}
            )
            SettingsGroup("Alarms") {
                SettingsRow("Alarm times", "1 min before") {}
                SettingsRow("Snooze", "1 minute")
            }
            LeadTimePicker(setOf(com.ellenox.calendaralarm.domain.LeadTime.ONE)) {}
        }
    }
}
