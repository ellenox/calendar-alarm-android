package com.ellenox.calendaralarm.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.ellenox.calendaralarm.application.toggleAlarmTime
import com.ellenox.calendaralarm.domain.LeadTime

@Composable
fun LeadTimePicker(selected: Set<LeadTime>, changed: (Set<LeadTime>) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LeadTime.entries.forEach { lead ->
            FilterChip(
                selected = lead in selected,
                onClick = { changed(toggleAlarmTime(selected, lead)) },
                label = { Text(lead.label) },
                border = BorderStroke(
                    1.dp,
                    if (lead in selected) Accent else MaterialTheme.colorScheme.outline
                ),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Accent,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    }
}

val LeadTime.label: String
    get() = when (this) {
        LeadTime.AT_START -> "At start"
        LeadTime.HOUR -> "1 hour"
        LeadTime.DAY -> "1 day"
        LeadTime.TWO_DAYS -> "2 days"
        else -> "$minutes min"
    }

val LeadTime.alertLabel: String get() = if (this == LeadTime.AT_START) label else "$label before"

fun timingSummary(times: Set<LeadTime>): String = times.sortedBy {
    it.minutes
}.joinToString(" · ") { it.alertLabel }
