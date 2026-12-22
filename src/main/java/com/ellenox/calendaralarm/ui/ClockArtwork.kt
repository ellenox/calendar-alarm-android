package com.ellenox.calendaralarm.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.ellenox.calendaralarm.R

@Composable
fun ClockMark(modifier: Modifier = Modifier, color: Color = Ink) {
    Icon(
        painter = painterResource(R.drawable.ic_design_clock),
        contentDescription = null,
        modifier = modifier.size(26.dp),
        tint = color
    )
}
