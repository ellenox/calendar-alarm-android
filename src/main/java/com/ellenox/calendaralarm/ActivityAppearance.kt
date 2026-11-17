package com.ellenox.calendaralarm

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.luminance
import androidx.core.view.WindowCompat

private const val LIGHT_BACKGROUND_LUMINANCE = 0.5f

@Composable
fun ActivityAppearance(activity: ComponentActivity) {
    val light = MaterialTheme.colorScheme.background.luminance() > LIGHT_BACKGROUND_LUMINANCE
    SideEffect {
        WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }
}
