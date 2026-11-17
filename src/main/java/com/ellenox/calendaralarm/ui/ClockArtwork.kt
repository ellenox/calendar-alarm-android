package com.ellenox.calendaralarm.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.ellenox.calendaralarm.R
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun ClockMark(modifier: Modifier = Modifier, color: Color = Ink) {
    Icon(
        painter = painterResource(R.drawable.ic_design_clock),
        contentDescription = null,
        modifier = modifier.size(26.dp),
        tint = color
    )
}

@Composable
fun SignalDial(modifier: Modifier = Modifier, color: Color = Accent) {
    val face = Raised
    val low = Low
    val line = Line
    Canvas(modifier.size(90.dp)) {
        drawCircle(Brush.radialGradient(listOf(face, low)))
        drawCircle(line, style = Stroke(1.dp.toPx()))
        val unit = (size.minDimension - 18.dp.toPx()) / 180
        repeat(36) { tick ->
            val angle = Math.toRadians(tick * 10.0 - 90)
            val innerRadius = if (tick % 3 == 0) 68 * unit else 77 * unit
            val outerRadius = 85 * unit
            drawLine(
                color.copy(alpha = if (tick < 27) 1f else 0.18f),
                Offset(
                    center.x + cos(angle).toFloat() * innerRadius,
                    center.y + sin(angle).toFloat() * innerRadius
                ),
                Offset(
                    center.x + cos(angle).toFloat() * outerRadius,
                    center.y + sin(angle).toFloat() * outerRadius
                ),
                2.5f * unit,
                StrokeCap.Round
            )
        }
        drawLine(
            color,
            Offset(center.x, center.y - 44 * unit),
            center,
            4 * unit,
            StrokeCap.Round
        )
        drawLine(
            color,
            center,
            Offset(center.x + 30 * unit, center.y + 14 * unit),
            4 * unit,
            StrokeCap.Round
        )
        drawCircle(color, 4 * unit)
    }
}
