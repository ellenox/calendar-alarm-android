package com.ellenox.calendaralarm.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.ellenox.calendaralarm.R
import com.ellenox.calendaralarm.application.Appearance

val Paper: Color @Composable get() = MaterialTheme.colorScheme.background
val Ink: Color @Composable get() = MaterialTheme.colorScheme.onBackground
val Muted: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
val Line: Color @Composable get() = MaterialTheme.colorScheme.outlineVariant
val Low: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainerLow
val Accent: Color @Composable get() = MaterialTheme.colorScheme.primary
val Outline: Color @Composable get() = MaterialTheme.colorScheme.outline
val Attention: Color @Composable get() = MaterialTheme.colorScheme.onSecondaryContainer

// Resource font weight selects a face; the variable font's axis must also be set explicitly.
@OptIn(ExperimentalTextApi::class)
private val SourceSans = FontFamily(
    listOf(
        FontWeight.Normal,
        FontWeight.Medium,
        FontWeight.SemiBold,
        FontWeight.Bold
    ).map { weight ->
        Font(
            R.font.source_sans_3,
            weight = weight,
            variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight))
        )
    }
)
private val LightColors = lightColorScheme(
    secondary = Color(0xFF355339), onSecondary = Color(0xFFFFFFFF),
    outline = Color(0xFF798179), tertiary = Color(0xFF355339),
    primary = Color(0xFF355339), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE8EEE7), onPrimaryContainer = Color(0xFF222622),
    background = Color(0xFFFAFBF9), onBackground = Color(0xFF222622),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF222622),
    surfaceContainerHigh = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFEFF1EE),
    onSurfaceVariant = Color(0xFF565E57), outlineVariant = Color(0xFFD6DBD5),
    secondaryContainer = Color(0xFFFBEFDA), onSecondaryContainer = Color(0xFF734711)
)
private val DarkColors = darkColorScheme(
    secondary = Color(0xFFB5D1B0), onSecondary = Color(0xFF202E21),
    outline = Color(0xFF89988C), tertiary = Color(0xFFB5D1B0),
    primary = Color(0xFFB5D1B0), onPrimary = Color(0xFF202E21),
    primaryContainer = Color(0xFF273529), onPrimaryContainer = Color(0xFFF0F3EE),
    background = Color(0xFF191D1A), onBackground = Color(0xFFF0F3EE),
    surface = Color(0xFF202622), onSurface = Color(0xFFF0F3EE),
    surfaceContainerHigh = Color(0xFF202622), surfaceContainerLow = Color(0xFF29312B),
    onSurfaceVariant = Color(0xFFB3BDB3), outlineVariant = Color(0xFF3B463D),
    secondaryContainer = Color(0xFF3B2E1E), onSecondaryContainer = Color(0xFFF1CA91)
)

@Composable
fun CalendarAlarmTheme(
    appearance: Appearance = Appearance.SYSTEM,
    content: @Composable () -> Unit
) {
    val dark = when (appearance) {
        Appearance.SYSTEM -> isSystemInDarkTheme()
        Appearance.LIGHT -> false
        Appearance.DARK -> true
    }
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = Typography(
            bodyLarge = TextStyle(fontFamily = SourceSans, fontSize = 16.sp, lineHeight = 24.sp),
            bodyMedium = TextStyle(fontFamily = SourceSans, fontSize = 15.sp, lineHeight = 22.sp),
            bodySmall = TextStyle(fontFamily = SourceSans, fontSize = 14.sp, lineHeight = 21.sp),
            labelLarge = TextStyle(
                fontFamily = SourceSans,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            ),
            labelMedium = TextStyle(
                fontFamily = SourceSans,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            ),
            labelSmall = TextStyle(fontFamily = SourceSans, fontSize = 13.sp),
            titleLarge = TextStyle(
                fontFamily = SourceSans,
                fontSize = 26.sp,
                fontWeight = FontWeight.SemiBold
            ),
            titleMedium = TextStyle(
                fontFamily = SourceSans,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold
            ),
            titleSmall = TextStyle(
                fontFamily = SourceSans,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            ),
            headlineLarge = TextStyle(
                fontFamily = SourceSans,
                fontSize = 32.sp,
                lineHeight = 38.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.6).sp
            )
        ),
        content = content
    )
}
