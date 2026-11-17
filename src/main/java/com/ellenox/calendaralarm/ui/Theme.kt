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
val Raised: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainerHigh
val Low: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainerLow
val Accent: Color @Composable get() = MaterialTheme.colorScheme.primary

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
    secondary = Color(0xFF656B5D), onSecondary = Color(0xFFFFFEFA),
    outline = Color(0xFFD4D3CD), tertiary = Color(0xFF4C5943),
    primary = Color(0xFF51554B), onPrimary = Color(0xFFFFFEFA),
    primaryContainer = Color(0xFFDEDDD6), onPrimaryContainer = Color(0xFF292A27),
    background = Color(0xFFEEEDE9), onBackground = Color(0xFF292A27),
    surface = Color(0xFFF7F6F2), onSurface = Color(0xFF292A27),
    surfaceContainerHigh = Color(0xFFFFFEFA), surfaceContainerLow = Color(0xFFE2E1DB),
    onSurfaceVariant = Color(0xFF64665F), outlineVariant = Color(0xFFD4D3CD),
    secondaryContainer = Color(0xFFE9E3D8), onSecondaryContainer = Color(0xFF75603F)
)
private val DarkColors = darkColorScheme(
    secondary = Color(0xFF737E65), onSecondary = Color(0xFFE9EADE),
    outline = Color(0xFF42443D), tertiary = Color(0xFFBAC5A6),
    primary = Color(0xFFD4D7C8), onPrimary = Color(0xFF25281F),
    primaryContainer = Color(0xFF42443B), onPrimaryContainer = Color(0xFFEEEDE7),
    background = Color(0xFF242522), onBackground = Color(0xFFEEEDE7),
    surface = Color(0xFF2E302B), onSurface = Color(0xFFEEEDE7),
    surfaceContainerHigh = Color(0xFF383A34), surfaceContainerLow = Color(0xFF1D1F1B),
    onSurfaceVariant = Color(0xFFB5B6AC), outlineVariant = Color(0xFF42443D),
    secondaryContainer = Color(0xFF3A352B), onSecondaryContainer = Color(0xFFD4C19E)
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
