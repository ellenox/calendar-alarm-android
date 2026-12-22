package com.ellenox.calendaralarm.ui

import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.ellenox.calendaralarm.MainActivity
import com.ellenox.calendaralarm.application.AlarmAccess
import com.ellenox.calendaralarm.application.CalendarSnapshot
import com.ellenox.calendaralarm.application.SetupStage
import com.ellenox.calendaralarm.application.StoredSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class SafeAreaDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Before fun keepDisplayOnDuringTest() {
        compose.runOnUiThread {
            compose.activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    @Test fun onboardingActionsRespectNavigationBarAndChangingSideCutouts() {
        val sideCutout = mutableStateOf(false)
        compose.runOnUiThread {
            compose.activity.setContent {
                CalendarAlarmTheme {
                    val simulated = if (sideCutout.value) {
                        WindowInsets(left = 64.dp, top = 32.dp, right = 16.dp, bottom = 48.dp)
                    } else {
                        WindowInsets(left = 0.dp, top = 64.dp, right = 0.dp, bottom = 48.dp)
                    }
                    OnboardingScreen(
                        LiveState(loading = false),
                        {},
                        {},
                        {},
                        {},
                        {},
                        safeInsets = WindowInsets.safeDrawing.union(simulated)
                    )
                }
            }
        }
        compose.waitForIdle()
        assertInside("Get started", bottom = 48)
        assertInside("Set up later", bottom = 48)
        val title = compose.onNodeWithText("Meeting alarms").fetchSemanticsNode().boundsInRoot
        val start = compose.onNodeWithText("Get started").fetchSemanticsNode().boundsInRoot
        assertEquals(start.center.x, title.center.x, 1f)
        assertTrue(title.center.y > start.top / 3f)
        compose.runOnIdle { sideCutout.value = true }
        assertInside("Get started", left = 64, right = 16, bottom = 48)
        assertInside("Set up later", left = 64, right = 16, bottom = 48)
    }

    @Test fun shortWindowKeepsOnboardingActionsInsideSafeBounds() {
        compose.runOnUiThread {
            compose.activity.setContent {
                CalendarAlarmTheme {
                    Box(Modifier.fillMaxWidth().height(320.dp).testTag("viewport")) {
                        OnboardingScreen(
                            LiveState(loading = false),
                            {},
                            {},
                            {},
                            {},
                            {},
                            safeInsets = WindowInsets(left = 48.dp, top = 32.dp, bottom = 40.dp)
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        assertInside("Get started", left = 48, top = 32, bottom = 40, viewport = "viewport")
        assertInside("Set up later", left = 48, top = 32, bottom = 40, viewport = "viewport")
    }

    @Test fun mainContentAndNavigationRespectAsymmetricInsets() {
        compose.runOnUiThread {
            compose.activity.setContent {
                CalendarAlarmTheme {
                    AppSurface(
                        state = LiveState(
                            snapshot = CalendarSnapshot(
                                StoredSettings(setupStage = SetupStage.COMPLETE)
                            ),
                            access = AlarmAccess(true, true, true, true),
                            loading = false
                        ),
                        navigate = {}, change = {}, appearance = {}, permission = {},
                        test = {}, skip = {}, restore = {}, resumeSetup = {}, clearNotice = {},
                        openCalendar = {}, now = 0,
                        safeInsets = WindowInsets(
                            left = 56.dp,
                            top = 64.dp,
                            right = 24.dp,
                            bottom = 48.dp
                        )
                    )
                }
            }
        }
        compose.waitForIdle()
        assertInside("Choose your calendars", left = 56, top = 64, right = 24)
        val viewport = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val tab = compose.onNode(hasText("Calendars") and isSelectable())
        tab.assertIsDisplayed()
        val bounds = tab.fetchSemanticsNode().boundsInRoot
        val bottom = with(compose.density) { 48.dp.toPx() }
        assertTrue(
            "Navigation must clear the bottom safe area",
            bounds.bottom <= viewport.bottom - bottom + 1
        )
    }

    @Test fun ringingActionsRespectSideAndBottomInsets() {
        compose.runOnUiThread {
            compose.activity.setContent {
                CalendarAlarmTheme {
                    RingingSurface(
                        "Invented meeting",
                        "",
                        null,
                        1,
                        {},
                        {},
                        safeInsets = WindowInsets(
                            left = 56.dp,
                            top = 64.dp,
                            right = 24.dp,
                            bottom = 48.dp
                        )
                    )
                }
            }
        }
        compose.waitForIdle()
        assertInside("Snooze · 1 minute", left = 56, right = 24, bottom = 48)
        assertInside("Dismiss", left = 56, right = 24, bottom = 48)
    }

    @Test fun dialogActionsStayWithinSafeBoundsWithLongContent() {
        compose.runOnUiThread {
            compose.activity.setContent {
                CalendarAlarmTheme {
                    AppDialog(
                        "Alarm settings",
                        {},
                        safeInsets = WindowInsets(
                            left = 56.dp,
                            top = 64.dp,
                            right = 24.dp,
                            bottom = 48.dp
                        )
                    ) {
                        Text("Invented settings content ".repeat(100))
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Done").assertIsDisplayed()
        // The dialog has its own Android window; its root includes that window's safe padding.
        val root = compose.onNode(androidx.compose.ui.test.isDialog()).fetchSemanticsNode()
        val action = compose.onNodeWithText("Done").fetchSemanticsNode().boundsInRoot
        val left = with(compose.density) { 56.dp.toPx() }
        val right = with(compose.density) { 24.dp.toPx() }
        assertTrue(action.left >= root.boundsInRoot.left + left)
        assertTrue(action.right <= root.boundsInRoot.right - right)
    }

    private fun assertInside(
        text: String,
        left: Int = 0,
        top: Int = 0,
        right: Int = 0,
        bottom: Int = 0,
        viewport: String? = null
    ) {
        val node = compose.onNodeWithText(text)
        node.assertIsDisplayed()
        val bounds = node.fetchSemanticsNode().boundsInRoot
        val parent = if (viewport == null) compose.onRoot() else compose.onNodeWithTag(viewport)
        val area = parent.fetchSemanticsNode().boundsInRoot
        with(compose.density) {
            assertTrue("$text clears the left inset", bounds.left >= area.left + left.dp.toPx() - 1)
            assertTrue("$text clears the top inset", bounds.top >= area.top + top.dp.toPx() - 1)
            assertTrue(
                "$text clears the right inset",
                bounds.right <= area.right - right.dp.toPx() + 1
            )
            assertTrue(
                "$text clears the bottom inset",
                bounds.bottom <= area.bottom - bottom.dp.toPx() + 1
            )
        }
    }
}
