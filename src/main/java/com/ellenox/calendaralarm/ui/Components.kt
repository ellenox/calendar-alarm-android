package com.ellenox.calendaralarm.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ellenox.calendaralarm.R

@Composable
fun RaisedPanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier.fillMaxWidth().shadow(3.dp, shape).clip(shape)
            .background(Brush.linearGradient(listOf(Raised, MaterialTheme.colorScheme.surface)))
            .border(1.dp, Line.copy(alpha = 0.7f), shape).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content
    )
}

@Composable
fun Eyebrow(text: String, modifier: Modifier = Modifier, color: Color = Muted) {
    Text(text, modifier, color, fontSize = 13.sp, fontWeight = FontWeight.Medium)
}

@Composable
fun ActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    inverted: Boolean = false,
    enabled: Boolean = true
) {
    Button(
        onClick,
        modifier.fillMaxWidth(),
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (inverted) Low else Accent,
            contentColor = if (inverted) Ink else MaterialTheme.colorScheme.onPrimary
        ),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)
    ) {
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun PageTitle(kicker: String = "", title: String, subtitle: String = "") {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (kicker.isNotBlank()) Eyebrow(kicker)
        Text(title, color = Ink, style = MaterialTheme.typography.headlineLarge)
        if (subtitle.isNotBlank()) Text(subtitle, color = Muted)
    }
}

@Composable
fun SectionHeading(title: String, detail: String = "") {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        if (detail.isNotEmpty()) Text(detail, color = Muted, fontSize = 13.sp)
    }
}

@Composable
fun OutlineNote(title: String, body: String) {
    RaisedPanel {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(body, color = Muted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun BrandHeader() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ClockMark(Modifier.size(22.dp))
        Text("Calendar Alarm", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun CalendarBadge() {
    Box(
        Modifier.size(width = 42.dp, height = 44.dp)
            .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_design_calendar),
            contentDescription = null,
            modifier = Modifier.size(22.dp),
            tint = Ink
        )
    }
}
