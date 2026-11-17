package com.ellenox.calendaralarm.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ellenox.calendaralarm.R

@Composable
fun OnboardingPermissionCard(step: PermissionStep, granted: Boolean, allow: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Line),
        shadowElevation = 3.dp,
        color = Color.Transparent
    ) {
        BoxWithConstraints(
            Modifier.fillMaxWidth()
                .background(Brush.linearGradient(listOf(Raised, MaterialTheme.colorScheme.surface)))
        ) {
            // Match the reference’s wrapped action on narrow screens.
            val wrapAction = maxWidth <= 312.dp
            Column(
                Modifier.padding(if (wrapAction) 16.dp else 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(
                        painterResource(
                            step.cardIcon
                        ),
                        contentDescription = null,
                        modifier = Modifier.padding(top = 2.dp).size(20.dp),
                        tint = Ink
                    )
                    Column(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(step.label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            step.cardDescription,
                            color = Muted,
                            fontSize = 14.sp,
                            lineHeight = 21.sp
                        )
                    }
                    if (!wrapAction) PermissionCardAction(granted, allow)
                }
                if (wrapAction) {
                    Row(Modifier.padding(start = 32.dp)) {
                        PermissionCardAction(granted, allow)
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionCardAction(granted: Boolean, allow: () -> Unit) {
    if (granted) {
        val positive = MaterialTheme.colorScheme.tertiary
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                painterResource(R.drawable.ic_design_check),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = positive
            )
            Text(
                "Allowed",
                color = positive,
                fontSize = 13.sp
            )
        }
    } else {
        OutlinedButton(
            onClick = allow,
            modifier = Modifier.heightIn(min = 44.dp).background(
                Brush.linearGradient(listOf(Raised, Low)),
                RoundedCornerShape(12.dp)
            ),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, Line),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = Color.Transparent,
                contentColor = Ink
            ),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Text(
                "Allow",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

private val PermissionStep.cardDescription: String
    get() = when (this) {
        PermissionStep.NOTIFICATIONS -> "Show snooze and dismiss controls."
        PermissionStep.EXACT_ALARMS -> "Ring on time, even when your phone is idle."
        PermissionStep.FULL_SCREEN ->
            "Optional · Show alarms on your lock screen when your phone allows it."
        PermissionStep.BACKGROUND_ACTIVITY ->
            "Keep calendar checks running in the background."
        PermissionStep.BATTERY -> "Keep calendar checks running in the background."
        PermissionStep.CALENDAR -> explanation
    }

private val PermissionStep.cardIcon: Int
    get() = when (this) {
        PermissionStep.NOTIFICATIONS -> R.drawable.ic_design_bell
        PermissionStep.EXACT_ALARMS -> R.drawable.ic_design_clock
        PermissionStep.FULL_SCREEN -> R.drawable.ic_design_lock
        PermissionStep.BACKGROUND_ACTIVITY -> R.drawable.ic_design_background
        PermissionStep.BATTERY -> R.drawable.ic_design_battery
        PermissionStep.CALENDAR -> R.drawable.ic_design_calendar
    }
