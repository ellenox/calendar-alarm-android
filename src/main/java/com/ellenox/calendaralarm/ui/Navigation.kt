package com.ellenox.calendaralarm.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ellenox.calendaralarm.application.Destination

@Composable
fun BottomNavigation(
    selected: Destination,
    navigate: (Destination) -> Unit,
    safeInsets: WindowInsets = WindowInsets.safeDrawing
) {
    NavigationBar(
        containerColor = Paper,
        tonalElevation = 0.dp,
        windowInsets = safeInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
    ) {
        Destination.entries.forEach { tab ->
            val active = selected == tab
            val interactions = remember { MutableInteractionSource() }
            Column(
                Modifier.weight(1f).heightIn(min = 64.dp).selectable(
                    selected = active,
                    interactionSource = interactions,
                    indication = null,
                    role = Role.Tab,
                    onClick = { navigate(tab) }
                ).padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val highlight = if (active) {
                    Modifier.shadow(2.dp, CircleShape)
                        .background(Brush.linearGradient(listOf(Raised, Low)), CircleShape)
                        .border(1.dp, Line, CircleShape)
                } else {
                    Modifier
                }
                Box(
                    Modifier.size(width = 60.dp, height = 32.dp).then(highlight)
                        .clip(CircleShape).indication(interactions, ripple(bounded = false)),
                    contentAlignment = Alignment.Center
                ) {
                    NavigationIcon(tab, if (active) Ink else Muted)
                }
                Text(
                    tab.label,
                    color = if (active) Ink else Muted,
                    fontSize = 14.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
    }
}

@Composable
private fun NavigationIcon(tab: Destination, color: Color) {
    if (tab == Destination.ALARMS) {
        ClockMark(color = color)
        return
    }
    Canvas(Modifier.size(26.dp)) {
        val unit = size.width / 32
        val stroke = 2 * unit
        if (tab == Destination.CALENDARS) {
            drawRoundRect(
                color,
                Offset(4 * unit, 6 * unit),
                Size(24 * unit, 23 * unit),
                CornerRadius(4 * unit),
                style = Stroke(stroke)
            )
            drawLine(color, Offset(4 * unit, 13 * unit), Offset(28 * unit, 13 * unit), stroke)
            listOf(
                8f,
                24f
            ).forEach { x ->
                drawLine(
                    color,
                    Offset(x * unit, 3 * unit),
                    Offset(x * unit, 9 * unit),
                    stroke,
                    StrokeCap.Round
                )
            }
            listOf(
                10f,
                21f
            ).forEach { x ->
                listOf(
                    18f,
                    23f
                ).forEach { y -> drawCircle(color, unit, Offset(x * unit, y * unit)) }
            }
        } else {
            listOf(8f, 16f, 24f).forEachIndexed { i, y ->
                drawLine(
                    color,
                    Offset(5 * unit, y * unit),
                    Offset(27 * unit, y * unit),
                    stroke,
                    StrokeCap.Round
                )
                val x = listOf(11f, 21f, 13f)[i]
                drawLine(
                    color,
                    Offset(x * unit, (y - 3) * unit),
                    Offset(x * unit, (y + 3) * unit),
                    stroke * 2,
                    StrokeCap.Round
                )
            }
        }
    }
}

val Destination.label: String
    get() = when (this) {
        Destination.ALARMS -> "Alarms"
        Destination.CALENDARS -> "Calendars"
        Destination.SETTINGS -> "Settings"
    }
