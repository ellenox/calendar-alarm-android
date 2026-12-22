package com.ellenox.calendaralarm.ui

import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.ellenox.calendaralarm.MainActivity
import com.ellenox.calendaralarm.application.AlarmAccess
import com.ellenox.calendaralarm.application.AlarmTrigger
import com.ellenox.calendaralarm.application.CalendarSnapshot
import com.ellenox.calendaralarm.application.PhoneMaker
import com.ellenox.calendaralarm.application.RestartCheck
import com.ellenox.calendaralarm.application.RingingAlarm
import com.ellenox.calendaralarm.application.StoredSettings
import com.ellenox.calendaralarm.application.TriggerKind
import com.ellenox.calendaralarm.application.restartGuide
import com.ellenox.calendaralarm.domain.AlarmKey
import com.ellenox.calendaralarm.domain.AlarmSettings
import com.ellenox.calendaralarm.domain.MeetingInstance
import com.ellenox.calendaralarm.domain.MeetingMode
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class LiveControlsTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Before fun keepDisplayOnDuringTest() {
        compose.runOnUiThread {
            compose.activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    @Test fun quickAlarmDraftSurvivesSaveFailureWithoutCalendarAccess() {
        compose.runOnUiThread {
            compose.activity.setContent {
                CalendarAlarmTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        ConnectedHome(
                            LiveState(),
                            {},
                            {},
                            {},
                            {},
                            {},
                            saveQuick = { _, _, _, done -> done("Save failed") }
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("Add alarm").performClick()
        compose.onNodeWithText("Save alarm").performScrollTo().performClick()
        compose.onNodeWithText("Save failed").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Label (optional)").performScrollTo().assertIsDisplayed()
    }

    @Test fun privacyOpensPublishedPolicy() {
        val opened = mutableListOf<String>()
        val uriHandler = object : UriHandler {
            override fun openUri(uri: String) {
                opened += uri
            }
        }
        compose.runOnUiThread {
            compose.activity.setContent {
                CompositionLocalProvider(LocalUriHandler provides uriHandler) {
                    CalendarAlarmTheme {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            SettingsScreen(LiveState(), {}, {}, {}, {}, {})
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Privacy").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(listOf("https://cal-alarm.ellenox.com/privacy/"), opened)
        }
    }

    @Test fun lockScreenHelpOpensAppSettings() {
        var opens = 0
        compose.runOnUiThread {
            compose.activity.setContent {
                CalendarAlarmTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        SettingsScreen(LiveState(), {}, {}, {}, {}, {}, { opens++ })
                    }
                }
            }
        }
        compose.onNodeWithText(
            "Alarm not appearing on your lock screen? " +
                "Tap to allow lock-screen access in app settings."
        ).performScrollTo().assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, opens) }
    }

    @Test fun blockedRestartGuideOpensPhoneSettingsAndReference() {
        var opens = 0
        val opened = mutableListOf<String>()
        val uriHandler = object : UriHandler {
            override fun openUri(uri: String) {
                opened += uri
            }
        }
        val state = LiveState(
            snapshot = CalendarSnapshot(StoredSettings(restartCheck = RestartCheck.BLOCKED)),
            restartGuide = restartGuide(PhoneMaker.XIAOMI)
        )
        compose.runOnUiThread {
            compose.activity.setContent {
                CompositionLocalProvider(LocalUriHandler provides uriHandler) {
                    CalendarAlarmTheme {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            SettingsScreen(state, {}, {}, {}, {}, {}, openAutostart = { opens++ })
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Blocked").performScrollTo().performClick()
        compose.onNodeWithText("Steps for Xiaomi, Redmi, and POCO phones").assertIsDisplayed()
        compose.onNodeWithText("Open phone settings").performScrollTo().performClick()
        compose.onNodeWithText("More help for this phone (opens browser)")
            .performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(1, opens)
            assertEquals(listOf("https://dontkillmyapp.com/xiaomi"), opened)
        }
    }

    @Test fun eachMissingPermissionHasAnExplicitGrantAction() {
        val requested = mutableListOf<PermissionStep>()
        compose.runOnUiThread {
            compose.activity.setContent {
                CalendarAlarmTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        PermissionSetup(LiveState(loading = false)) { requested += it }
                    }
                }
            }
        }
        compose.waitForIdle()
        val settingsSteps = PermissionStep.entries
        settingsSteps.forEach { step ->
            compose.onNodeWithText(step.label).performScrollTo().performClick()
            compose.onNodeWithText(step.dialogAction).performScrollTo().performClick()
            compose.onNodeWithText("Not now").performClick()
        }
        compose.runOnIdle { assertEquals(settingsSteps, requested) }
    }

    @Test fun upcomingAlertCanBeSkippedAndRestored() {
        val now = System.currentTimeMillis()
        val meeting =
            MeetingInstance(99, 5, now + 3_600_000, now + 7_200_000, "Invented appointment")
        val state = mutableStateOf(
            LiveState(
                snapshot = CalendarSnapshot(
                    StoredSettings(AlarmSettings(mapOf(5L to MeetingMode.ALL_TIMED_EVENTS))),
                    meetings = listOf(meeting)
                ),
                access = AlarmAccess(true, true, true, true),
                loading = false
            )
        )
        compose.runOnUiThread {
            compose.activity.setContent {
                CalendarAlarmTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        ConnectedHome(state.value, { trigger ->
                            val snapshot = state.value.snapshot
                            state.value = state.value.copy(
                                snapshot = snapshot.copy(
                                    settings = snapshot.settings.copy(
                                        skipped = mapOf(trigger.storageKey to meeting.endMillis)
                                    )
                                )
                            )
                        }, {
                            val snapshot = state.value.snapshot
                            state.value = state.value.copy(
                                snapshot = snapshot.copy(
                                    settings = snapshot.settings.copy(skipped = emptyMap())
                                )
                            )
                        }, manage = {}, setup = {}, openCalendar = {})
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Planned alarm").assertIsDisplayed()
        compose.onNodeWithText("Unrestricted battery needed").performClick()
        compose.onNodeWithText("Not now").performClick()
        compose.runOnIdle {
            val access = state.value.access.copy(unrestrictedBattery = true)
            state.value = state.value.copy(access = access)
        }
        val alarmSwitch = compose.onNode(
            androidx.compose.ui.test.hasContentDescription(
                "Alarm for Invented appointment,",
                substring = true
            )
        )
        alarmSwitch.performScrollTo().performClick()
        compose.onNodeWithText("Turned off (1) ⌃").performScrollTo().assertIsDisplayed()
        alarmSwitch.performScrollTo().performClick()
        compose.onNodeWithContentDescription("Alarm options for Invented appointment")
            .performScrollTo().performClick()
        compose.onNodeWithText("Turn off this alarm").performClick()
        compose.onNodeWithText("Turned off (1) ⌃").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(meeting.title).performScrollTo().performClick()
        compose.onNodeWithText("Turn on this alarm").performClick()
        compose.onNodeWithText("Next alarm").performScrollTo().assertIsDisplayed()
    }

    @Test fun ringingActionsStayVisibleWithLongMeetingContent() {
        var dismisses = 0
        var snoozes = 0
        val alarm = RingingAlarm(
            AlarmTrigger(AlarmKey(0, 0), 0, TriggerKind.MEETING),
            "Invented long meeting title ".repeat(40),
            0
        )
        compose.runOnUiThread {
            compose.activity.setContent {
                CalendarAlarmTheme {
                    RingingScreen(alarm, 1, null, { dismisses++ }, { snoozes++ }, {})
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Snooze · 1 minute").assertIsDisplayed().performClick()
        compose.onNodeWithText("Dismiss").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(1, dismisses)
            assertEquals(1, snoozes)
        }
    }

    @Test fun alarmDetailsOnlyOfferCalendarAndCheckpointActions() {
        var opens = 0
        var toggles = 0
        compose.runOnUiThread {
            compose.activity.setContent {
                CalendarAlarmTheme {
                    AlarmDetailsDialog(
                        AlarmTrigger(AlarmKey(99, 3_600_000), 3_540_000, TriggerKind.MEETING),
                        MeetingInstance(99, 5, 3_600_000, 7_200_000, "Invented appointment"),
                        "Fixture calendar",
                        false,
                        { toggles++ },
                        { opens++ },
                        {}
                    )
                }
            }
        }
        compose.onNodeWithText("Open in calendar").performClick()
        compose.onNodeWithText("Turn off this alarm").performClick()
        compose.onNodeWithText("Manage alarms").assertDoesNotExist()
        compose.onNodeWithText("Done").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(1, opens)
            assertEquals(1, toggles)
        }
    }
}
