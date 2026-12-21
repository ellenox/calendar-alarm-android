package com.ellenox.calendaralarm.ui

import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.ellenox.calendaralarm.MainActivity
import com.ellenox.calendaralarm.application.PreviewState
import com.ellenox.calendaralarm.application.reduce
import com.ellenox.calendaralarm.fixtures.sampleNow
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class PreviewFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Before fun showFixtures() {
        val state = mutableStateOf(PreviewState())
        compose.runOnUiThread {
            compose.activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            compose.activity.setContent {
                CalendarAlarmTheme {
                    PreviewApp(
                        state.value
                    ) { state.value = reduce(state.value, it) }
                }
            }
        }
        compose.waitForIdle()
    }

    @Test fun masterSwitchPreservesIndividualChanges() {
        val master = compose.onNodeWithContentDescription("All alarms")
        val alarm = compose.onNode(
            hasContentDescription("Alarm for Project review,", substring = true)
        )
        master.assertIsOn().performClick()
        compose.onNodeWithText("All alarms paused").assertIsDisplayed()
        alarm.performScrollTo().assertIsOn().performClick()
        master.performScrollTo().assertIsOff().performClick()
        alarm.performScrollTo().assertIsOff()
    }

    @Test fun changingDefaultTimesUpdatesNextAlarm() {
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("Alarm times").performScrollTo().performClick()
        compose.onNodeWithText("5 min").performClick()
        compose.onNodeWithText("Done").performClick()
        compose.onNode(hasText("Alarms") and isSelectable()).performClick()
        compose.onNodeWithText(displayTime(sampleNow + 13 * 60_000)).assertIsDisplayed()
    }

    @Test fun laterSwitchCanBeUndoneWithoutChangingTheNextAlarm() {
        val later = compose.onNode(
            hasContentDescription("Alarm for A fresh perspective,", substring = true)
        )
        val next = compose.onNode(
            hasContentDescription("Alarm for Project review,", substring = true)
        )
        later.performScrollTo().assertIsOn().performClick()
        later.assertIsOff()
        next.assertIsOn()
        compose.onNodeWithText("Undo").performClick()
        later.assertIsOn()
        next.assertIsOn()
        compose.onNodeWithText("Turned off (1) ⌃").assertDoesNotExist()
    }

    @Test fun deselectingCalendarsShowsEmptyState() {
        compose.onNodeWithText("Calendars").performClick()
        compose.onNodeWithContentDescription("Alarms for Work")
            .assertIsOn().performClick().assertIsOff()
        compose.onNodeWithContentDescription("Alarms for Studio").performScrollTo().performClick()
        compose.onNode(hasText("Alarms") and isSelectable()).performClick()
        compose.onNodeWithText("Choose your calendars").assertIsDisplayed()
        compose.onNodeWithText("Choose calendars").performScrollTo().performClick()
        compose.onNodeWithText("Manage alarms for each calendar.").assertIsDisplayed()
    }

    @Test fun calendarSettingsRemainEditableWhileOff() {
        compose.onNodeWithText("Calendars").performClick()
        compose.onNodeWithText("Missing a calendar?", substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Alarms for Personal").performScrollTo().assertIsOff()
        compose.onAllNodesWithText("Alarm settings")[2].performScrollTo().performClick()
        compose.onNodeWithText("All timed events").performScrollTo().performClick()
        compose.onNodeWithText("1 day").performScrollTo().performClick()
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithContentDescription("Alarms for Personal").assertIsOff().performClick()
        compose.onAllNodesWithText("Alarm settings")[2].performScrollTo().performClick()
        compose.onNodeWithText("All timed events").assertIsSelected()
        compose.onNodeWithText("1 day").assertIsDisplayed()
    }

    @Test fun filterPreviewUsesTheUnsavedDraftAndHidesStaleResults() {
        val term = compose.onNodeWithContentDescription("Text or pattern for term 1")
        compose.onNodeWithText("Calendars").performClick()
        compose.onAllNodesWithText("Alarm settings")[0].performScrollTo().performClick()
        compose.onNodeWithText("Event filters").performScrollTo().performClick()
        term.performScrollTo().performTextInput("review")
        compose.onNodeWithText("Preview matches").performScrollTo().performClick()
        compose.onNodeWithText("1 matching event").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Project review").assertIsDisplayed()
        term.performScrollTo().performTextInput("s")
        compose.onNodeWithText("1 matching event").assertDoesNotExist()
        compose.onNodeWithText("Back").performScrollTo().performClick()
        compose.onNodeWithText("Event filters").performScrollTo().performClick()
        compose.onNodeWithText("Preview matches").performScrollTo().performClick()
        compose.onNodeWithText("2 matching events").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Repeating events").performScrollTo().performClick()
        compose.onNodeWithText("Repeating events only").performClick()
        compose.onNodeWithText("2 matching events").assertDoesNotExist()
        compose.onNodeWithText("Preview matches").performScrollTo().performClick()
        compose.onNodeWithText("1 matching event").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Close").performClick()
        compose.onNodeWithText("Title, RSVP, repeats").assertDoesNotExist()
    }

    @Test fun repeatingAlarmCanTurnOffItsSeriesAndUndo() {
        compose.onNodeWithText("Team catch-up").performScrollTo().performClick()
        compose.onNodeWithText("Turn off this alarm").performClick()
        compose.onNodeWithText("This occurrence").assertIsSelected()
        compose.onNodeWithText("Entire series").performClick()
        compose.onNodeWithText("Turn off").performClick()
        compose.onNodeWithText("Series off").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Undo").performClick()
        compose.onNodeWithText("Series off").assertDoesNotExist()
    }

    @Test fun soundSelectionClosesPickerAndUpdatesSettings() {
        compose.onNodeWithText("Settings").performClick()
        var current = "Device default"
        for (next in listOf("Bell", "Chime", "Device default")) {
            compose.onNodeWithText("Sound").performScrollTo().performClick()
            compose.onNode(hasText(current) and isSelectable()).assertIsSelected()
            compose.onNode(hasText(next) and isSelectable()).performClick()
            compose.onNodeWithText(next).assertIsDisplayed()
            current = next
        }
    }

    @Test fun appearanceCanChangeAndRetainsSelection() {
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("Appearance").performScrollTo().performClick()
        compose.onNode(hasText("Dark") and isSelectable()).performClick().assertIsSelected()
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithText("Appearance").performScrollTo().performClick()
        compose.onNode(hasText("Dark") and isSelectable()).assertIsSelected()
    }

    @Test fun alarmPreviewCanSnoozeAndDismiss() {
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("Test alarm").performScrollTo().performClick()
        compose.onNodeWithText("Test alarm").assertIsDisplayed()
        compose.onNodeWithText("Snooze · 1 minute").assertIsDisplayed().performClick()
        compose.onNodeWithText("Snoozed for 1 minute").assertIsDisplayed()
        compose.onNodeWithText("Snooze · 1 minute").assertDoesNotExist()
        compose.onNodeWithText("Done").assertIsDisplayed().performClick()
        compose.onNodeWithText("Alarm times").performScrollTo().assertIsDisplayed()
    }

    @Test fun settingsOnlyShowReferenceOptionsAndTimingSummary() {
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("Set up alarms").assertDoesNotExist()
        compose.onNodeWithText("Rings in 5 seconds").assertDoesNotExist()
        compose.onNodeWithText("Alarm times").performScrollTo().performClick()
        compose.onNodeWithText("5 min").performClick()
        compose.onNodeWithText("1 min before · 5 min before").assertIsDisplayed()
    }

    @Test fun changingTabsResetsScroll() {
        repeat(3) {
            compose.onNodeWithText("Refresh calendars").assertDoesNotExist()
            compose.onNodeWithText("Calendars").performClick()
            compose.onNodeWithText("Manage alarms for each calendar.").assertIsDisplayed()
            compose.onNode(hasText("Alarms") and isSelectable()).performClick()
            compose.onNodeWithText("Next alarm").assertIsDisplayed()
        }
    }
}
