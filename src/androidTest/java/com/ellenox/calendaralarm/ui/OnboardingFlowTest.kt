package com.ellenox.calendaralarm.ui

import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.ellenox.calendaralarm.MainActivity
import com.ellenox.calendaralarm.application.AlarmAccess
import com.ellenox.calendaralarm.application.BackgroundActivityAccess
import com.ellenox.calendaralarm.application.CalendarSnapshot
import com.ellenox.calendaralarm.application.CalendarSource
import com.ellenox.calendaralarm.application.SetupStage
import com.ellenox.calendaralarm.application.StoredSettings
import com.ellenox.calendaralarm.application.nextSetupStage
import com.ellenox.calendaralarm.application.previousSetupStage
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class OnboardingFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Before fun keepDisplayOnDuringTest() {
        compose.runOnUiThread {
            compose.activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    @Test fun batteryCardKeepsSettingsActionWhenAlreadyAllowed() {
        var requests = 0
        compose.runOnUiThread {
            compose.activity.setContent {
                CalendarAlarmTheme {
                    OnboardingPermissionCard(PermissionStep.BATTERY, granted = true) { requests++ }
                }
            }
        }
        compose.onNodeWithText("Open settings").assertIsDisplayed().performClick()
        compose.onNodeWithText("Allow").assertDoesNotExist()
        compose.onNodeWithText("Granted by default").assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, requests) }
    }

    @Test fun backgroundSetupCardShowsAllowOnlyUntilGranted() {
        val granted = mutableStateOf(false)
        var requests = 0
        compose.runOnUiThread {
            compose.activity.setContent {
                CalendarAlarmTheme {
                    OnboardingPermissionCard(PermissionStep.BACKGROUND_ACTIVITY, granted.value) {
                        requests++
                    }
                }
            }
        }
        compose.onNodeWithText("Allow").assertIsDisplayed().performClick()
        compose.onNodeWithText("Open settings").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(1, requests)
            granted.value = true
        }
        compose.onNodeWithText("Allowed").assertIsDisplayed()
        compose.onNodeWithText("Allow").assertDoesNotExist()
        compose.onNodeWithText("Open settings").assertDoesNotExist()
    }

    @Test fun backgroundActivityInfoShowsDoneAfterGrant() {
        val access = mutableStateOf(
            AlarmAccess(
                calendar = true,
                notifications = true,
                exact = true,
                unrestrictedBattery = true,
                backgroundActivity = BackgroundActivityAccess.RESTRICTED
            )
        )
        var requests = 0
        compose.runOnUiThread {
            compose.activity.setContent {
                CalendarAlarmTheme {
                    PermissionSettings(access.value, permission = {
                        assertEquals(PermissionStep.BACKGROUND_ACTIVITY, it)
                        requests++
                    })
                }
            }
        }
        compose.onNodeWithText("Restricted").assertIsDisplayed()
        compose.onNodeWithText("Allow background activity").performClick()
        compose.onNodeWithText("Allow").performClick()
        compose.runOnIdle {
            assertEquals(1, requests)
            assertEquals(PermissionStep.BACKGROUND_ACTIVITY, missingPermission(access.value))
            access.value = access.value.copy(
                backgroundActivity = BackgroundActivityAccess.NOT_RESTRICTED
            )
        }
        compose.onNodeWithText("Allow").assertDoesNotExist()
        compose.onNodeWithText("Open settings").assertDoesNotExist()
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithText("Not restricted").assertDoesNotExist()
    }

    @Test fun batteryInfoShowsDoneAfterGrant() {
        val access = mutableStateOf(AlarmAccess(true, true, true))
        var requests = 0
        compose.runOnUiThread {
            compose.activity.setContent {
                CalendarAlarmTheme {
                    PermissionSettings(access.value, permission = {
                        assertEquals(PermissionStep.BATTERY, it)
                        requests++
                    })
                }
            }
        }
        compose.onNodeWithText("Unrestricted battery").performClick()
        compose.onNodeWithText("Allow").performClick()
        compose.runOnIdle {
            assertEquals(1, requests)
            assertEquals(PermissionStep.BATTERY, missingPermission(access.value))
            access.value = access.value.copy(unrestrictedBattery = true)
        }
        compose.onNodeWithText("Allow").assertDoesNotExist()
        compose.onNodeWithText("Open settings").assertDoesNotExist()
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithText("Optional").assertDoesNotExist()
    }

    @Test fun lockScreenAccessShowsAllowedAfterGrant() {
        val granted = mutableStateOf(false)
        var requests = 0
        compose.runOnUiThread {
            compose.activity.setContent {
                CalendarAlarmTheme {
                    OnboardingPermissionCard(PermissionStep.FULL_SCREEN, granted.value) {
                        requests++
                    }
                }
            }
        }
        compose.onNodeWithText("Allow").assertIsDisplayed().performClick()
        compose.runOnIdle { granted.value = true }
        compose.onNodeWithText("Allowed").assertIsDisplayed()
        compose.onNodeWithText("Review settings").assertDoesNotExist()
        compose.onNodeWithText("Allow").assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, requests) }
    }

    @Test fun lockScreenAccessAlreadyGrantedShowsAllowed() {
        compose.runOnUiThread {
            compose.activity.setContent {
                CalendarAlarmTheme {
                    OnboardingPermissionCard(PermissionStep.FULL_SCREEN, granted = true) {}
                }
            }
        }
        compose.onNodeWithText("Allowed").assertIsDisplayed()
        compose.onNodeWithText("Granted by default").assertDoesNotExist()
        compose.onNodeWithText("Review settings").assertDoesNotExist()
        compose.onNodeWithText("Allow").assertDoesNotExist()
    }

    @Test fun allAndroidVersionsIncludeLockScreenAccessInOnboarding() {
        showPermissionCards()
        compose.onNodeWithText("Unrestricted battery").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Allow background activity").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Notifications").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Exact alarms").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Lock-screen alarms").performScrollTo().assertIsDisplayed()
    }

    @Test fun settingsIncludesLockScreenPermissionOption() {
        compose.runOnUiThread {
            compose.activity.setContent {
                CalendarAlarmTheme {
                    PermissionSettings(AlarmAccess(), {})
                }
            }
        }
        compose.onNodeWithText("Calendar access").assertIsDisplayed()
        compose.onNodeWithText("Lock-screen alarms").assertIsDisplayed()
        compose.onNodeWithText("Allow").assertIsDisplayed()
    }

    @Test fun lockScreenSettingsReflectsGrantAfterOpeningSettings() {
        val access = mutableStateOf(AlarmAccess())
        var requests = 0
        compose.runOnUiThread {
            compose.activity.setContent {
                CalendarAlarmTheme {
                    PermissionSettings(access.value, {
                        assertEquals(PermissionStep.FULL_SCREEN, it)
                        requests++
                    })
                }
            }
        }
        compose.onNodeWithText("Lock-screen alarms").performClick()
        compose.onAllNodesWithText("Allow").onLast().performClick()
        compose.runOnIdle { access.value = access.value.copy(fullScreen = true) }
        compose.onNodeWithText("Allow").assertDoesNotExist()
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithText("Allowed").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, requests) }
    }

    private fun showPermissionCards() {
        compose.runOnUiThread {
            compose.activity.setContent {
                CalendarAlarmTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        PermissionCards(AlarmAccess(), {})
                    }
                }
            }
        }
    }

    @Test fun freshSetupRequiresSelectionAndPermissionsAndAllowsDeferral() {
        val state = mutableStateOf(
            LiveState(
                snapshot = CalendarSnapshot(
                    StoredSettings(),
                    listOf(CalendarSource(7, "Fixture calendar", "Invented account"))
                ),
                loading = false,
                initialized = true
            )
        )
        var deferrals = 0
        compose.runOnUiThread {
            compose.activity.setContent {
                val current = state.value
                CalendarAlarmTheme {
                    fun updateSettings(change: (StoredSettings) -> StoredSettings) {
                        state.value = current.copy(
                            snapshot = current.snapshot.copy(
                                settings = change(current.snapshot.settings)
                            )
                        )
                    }
                    OnboardingScreen(
                        current,
                        change = { change ->
                            updateSettings {
                                it.copy(
                                    alarms = change(it.alarms)
                                )
                            }
                        },
                        permission = {
                            state.value = current.copy(access = AlarmAccess(calendar = true))
                        },
                        next = {
                            updateSettings {
                                it.copy(
                                    setupStage = nextSetupStage(
                                        it.setupStage,
                                        current.access,
                                        it.alarms
                                    )
                                )
                            }
                        },
                        back = {
                            updateSettings {
                                it.copy(
                                    setupStage = previousSetupStage(it.setupStage)
                                )
                            }
                        },
                        later = { deferrals++ }
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Get started").assertIsDisplayed().performClick()
        compose.onNodeWithText("Continue").assertIsNotEnabled()
        compose.onNodeWithText("Back").assertDoesNotExist()
        compose.onNodeWithContentDescription("Back").assertIsDisplayed().performClick()
        compose.onNodeWithText("Meeting alarms").assertIsDisplayed()
        compose.onNodeWithText("Get started").performClick()
        compose.onNodeWithText("Allow calendar access").performClick()
        compose.onNodeWithText("Continue").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Alarms for Fixture calendar").performClick()
        compose.onNodeWithText("Continue").assertIsEnabled().performClick()
        compose.onNodeWithText("Choose alarm times").assertIsDisplayed()
        compose.onNodeWithText("Continue").performClick()
        compose.onNodeWithText("Finish setup").assertIsNotEnabled()
        compose.runOnIdle {
            state.value = state.value.copy(
                access = AlarmAccess(
                    calendar = true,
                    notifications = true,
                    exact = true,
                    unrestrictedBattery = true,
                    backgroundActivity = BackgroundActivityAccess.NOT_RESTRICTED
                )
            )
        }
        compose.onNodeWithText("Finish setup").assertIsEnabled()
        compose.onNodeWithText("Set up later").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(1, deferrals)
            assertEquals(SetupStage.PERMISSIONS, state.value.snapshot.settings.setupStage)
        }
    }
}
