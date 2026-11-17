package com.ellenox.calendaralarm.ui

import android.graphics.Bitmap
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.ellenox.calendaralarm.MainActivity
import com.ellenox.calendaralarm.application.AlarmAccess
import com.ellenox.calendaralarm.application.Appearance
import com.ellenox.calendaralarm.application.CalendarSnapshot
import com.ellenox.calendaralarm.application.CalendarSource
import com.ellenox.calendaralarm.application.Destination
import com.ellenox.calendaralarm.application.PreviewState
import com.ellenox.calendaralarm.application.SetupStage
import com.ellenox.calendaralarm.application.StoredSettings
import com.ellenox.calendaralarm.application.reduce
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

// Captures only invented fixtures, never the user's device-calendar content.
class DesignDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Before fun keepDisplayOnDuringTest() {
        compose.runOnUiThread {
            compose.activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    @Test fun lightAlarmsRenderOnDevice() {
        showFixture(PreviewState(appearance = Appearance.LIGHT))
        compose.onNodeWithText("Next alarm").assertIsDisplayed()
        capture("light-alarms")
    }

    @Test fun darkCalendarsRenderOnDevice() {
        showFixture(PreviewState(destination = Destination.CALENDARS, appearance = Appearance.DARK))
        compose.onNodeWithText("Work").assertIsDisplayed()
        capture("dark-calendars")
    }

    @Test fun groupedSettingsRenderOnDevice() {
        showFixture(PreviewState(destination = Destination.SETTINGS, appearance = Appearance.LIGHT))
        compose.onNodeWithText("Alarm times").assertIsDisplayed()
        capture("light-settings")
    }

    @Test fun welcomeKeepsPrimaryActionVisible() {
        compose.runOnUiThread {
            compose.activity.setContent {
                CalendarAlarmTheme(Appearance.LIGHT) {
                    OnboardingScreen(LiveState(loading = false), {}, {}, {}, {}, {})
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Get started").assertIsDisplayed()
        compose.onNodeWithText("Set up later").assertIsDisplayed()
        capture("welcome")
    }

    @Test fun onboardingStepsRenderReferenceIcons() {
        val state = mutableStateOf(LiveState(loading = false))
        compose.runOnUiThread {
            compose.activity.setContent {
                CalendarAlarmTheme(Appearance.LIGHT) {
                    OnboardingScreen(state.value, {}, {}, {}, {}, {})
                }
            }
        }
        val cases = listOf(
            Triple("calendar-access", SetupStage.CALENDARS, AlarmAccess()),
            Triple("calendar-selection", SetupStage.CALENDARS, AlarmAccess(calendar = true)),
            Triple("timing", SetupStage.TIMING, AlarmAccess(calendar = true)),
            Triple("permissions", SetupStage.PERMISSIONS, AlarmAccess(calendar = true)),
            Triple(
                "permissions-allowed",
                SetupStage.PERMISSIONS,
                AlarmAccess(true, true, true, true)
            )
        )
        cases.forEach { (name, stage, access) ->
            compose.runOnIdle {
                state.value = LiveState(
                    snapshot = CalendarSnapshot(
                        StoredSettings(setupStage = stage),
                        listOf(CalendarSource(7, "Fixture calendar", "Invented account"))
                    ),
                    access = access,
                    loading = false
                )
            }
            compose.onNodeWithText("Back").assertDoesNotExist()
            compose.onNodeWithContentDescription("Back").assertIsDisplayed()
            capture("onboarding-$name")
        }
    }

    @Test fun largeTextKeepsRingingControlsVisible() {
        compose.runOnUiThread {
            compose.activity.setContent {
                val density = LocalDensity.current.density
                CompositionLocalProvider(LocalDensity provides Density(density, 2f)) {
                    CalendarAlarmTheme(Appearance.DARK) {
                        RingingSurface(
                            "Invented long meeting title ".repeat(20),
                            "Meeting starts at 11:00",
                            null,
                            1,
                            {},
                            {}
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Snooze · 1 minute").assertIsDisplayed()
        compose.onNodeWithText("Dismiss").assertIsDisplayed()
        capture("large-text-ringing")
    }

    @Test fun semiboldTextRendersHeavierThanRegular() {
        compose.runOnUiThread {
            compose.activity.setContent {
                CalendarAlarmTheme(Appearance.LIGHT) {
                    Column {
                        Text(
                            "Meeting alarms",
                            Modifier.testTag("regular"),
                            color = Ink,
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Normal
                        )
                        Text(
                            "Meeting alarms",
                            Modifier.testTag("semibold"),
                            color = Ink,
                            fontSize = 32.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        val regular = inkPixels("regular")
        val semibold = inkPixels("semibold")
        assertTrue(
            "Semibold must have heavier strokes: $semibold versus $regular",
            semibold > regular * 1.1
        )
    }

    private fun inkPixels(tag: String): Int {
        val pixels = compose.onNodeWithTag(tag).captureToImage().toPixelMap()
        var count = 0
        for (y in 0 until pixels.height) {
            for (x in 0 until pixels.width) {
                val color = pixels[x, y]
                if (color.alpha > 0.5f && color.luminance() < 0.5f) count++
            }
        }
        return count
    }

    private fun showFixture(initial: PreviewState) {
        val state = mutableStateOf(initial)
        compose.runOnUiThread {
            compose.activity.setContent {
                PreviewApp(state.value) { state.value = reduce(state.value, it) }
            }
        }
        compose.waitForIdle()
    }

    private fun capture(name: String) {
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val directory = File(compose.activity.cacheDir, "design-checks")
        assertTrue(directory.isDirectory || directory.mkdirs())
        File(directory, "$name.png").outputStream().use {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }
}
