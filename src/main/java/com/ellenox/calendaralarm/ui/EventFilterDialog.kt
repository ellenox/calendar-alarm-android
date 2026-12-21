package com.ellenox.calendaralarm.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ellenox.calendaralarm.R
import com.ellenox.calendaralarm.application.CalendarSource
import com.ellenox.calendaralarm.application.PREVIEW_SHOWN
import com.ellenox.calendaralarm.application.PreviewOutcome
import com.ellenox.calendaralarm.application.toggleResponse
import com.ellenox.calendaralarm.domain.EventFilter
import com.ellenox.calendaralarm.domain.RepeatFilter
import com.ellenox.calendaralarm.domain.Rsvp
import com.ellenox.calendaralarm.domain.TITLE_PATTERN_MAX_LENGTH
import com.ellenox.calendaralarm.domain.TitleEffect
import com.ellenox.calendaralarm.domain.TitleMatch
import com.ellenox.calendaralarm.domain.TitleMode
import com.ellenox.calendaralarm.domain.TitleRule
import com.ellenox.calendaralarm.domain.invalidTitleRule
import com.ellenox.calendaralarm.domain.normalizeTitleRules
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val responseLabels = mapOf(
    Rsvp.ACCEPTED to "Accepted",
    Rsvp.TENTATIVE to "Tentative",
    Rsvp.NO_REPLY to "No reply",
    Rsvp.DECLINED to "Declined"
)

private val repeatLabels = mapOf(
    RepeatFilter.ANY to "Any event",
    RepeatFilter.REPEATING to "Repeating events only",
    RepeatFilter.ONE_TIME to "One-time events only"
)

private val matchLabels = mapOf(
    TitleMatch.CONTAINS to "Contains text",
    TitleMatch.EXACT to "Exact title",
    TitleMatch.REGEX to "Regular expression"
)

private const val HEADER_FIELDS = 3
private const val RULE_FIELDS = 3

private val draftSaver = listSaver<EventFilter, String>(
    save = { filter ->
        listOf(
            filter.repeat.name,
            filter.titleMode.name,
            filter.responses.joinToString(",") { it.name }
        ) + filter.titleRules.flatMap { listOf(it.effect.name, it.match.name, it.pattern) }
    },
    restore = { fields ->
        EventFilter(
            Rsvp.entries.filter { it.name in fields[2].split(',') }.toSet(),
            RepeatFilter.valueOf(fields[0]),
            TitleMode.valueOf(fields[1]),
            fields.drop(HEADER_FIELDS).chunked(RULE_FIELDS).map {
                TitleRule(TitleEffect.valueOf(it[0]), TitleMatch.valueOf(it[1]), it[2])
            }
        )
    }
)

private fun withStarterTerm(filter: EventFilter): EventFilter =
    if (filter.titleRules.any { it.effect == TitleEffect.INCLUDE }) {
        filter
    } else {
        filter.copy(titleRules = listOf(starterRule(TitleEffect.INCLUDE)) + filter.titleRules)
    }

private fun starterRule(effect: TitleEffect) = TitleRule(effect, TitleMatch.CONTAINS, "")

typealias PreviewFilter = suspend (calendarId: Long, draft: EventFilter) -> PreviewOutcome

private val previewDate = DateTimeFormatter.ofPattern("dd MMM").withZone(ZoneId.systemDefault())

private val modeLabels = mapOf(TitleMode.ANY to "Match any", TitleMode.ALL to "Match all")

@Composable
fun EventFilterDialog(
    calendar: CalendarSource,
    saved: EventFilter,
    save: (EventFilter) -> Unit,
    back: () -> Unit,
    preview: (suspend (EventFilter) -> PreviewOutcome)? = null,
    close: () -> Unit = back
) {
    var draft by rememberSaveable(calendar.id, stateSaver = draftSaver) {
        mutableStateOf(withStarterTerm(saved))
    }
    var invalid by rememberSaveable(calendar.id) { mutableStateOf<Int?>(null) }
    var results by remember { mutableStateOf<PreviewOutcome?>(null) }
    var checking by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val edit: (EventFilter) -> Unit = {
        draft = it
        invalid = null
        checking?.cancel()
        checking = null
        results = null
    }
    val valid = {
        invalid = invalidTitleRule(draft.titleRules)
        invalid == null
    }
    val trial = { draft.copy(titleRules = normalizeTitleRules(draft.titleRules)) }
    val startPreview = preview?.let { read ->
        {
            results = null
            if (valid()) {
                val filter = trial()
                // Recorded before it starts, so a result that returns at once still clears it.
                val job = scope.launch(start = CoroutineStart.LAZY) {
                    results = read(filter)
                    checking = null
                }
                checking = job
                job.start()
            }
        }
    }
    AppDialog("Event filters", close, showDone = false, showClose = true) {
        Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
            RsvpSection(draft, edit)
            FormField("Repeating events") {
                SelectField(draft.repeat, repeatLabels, "Repeating events") {
                    edit(draft.copy(repeat = it))
                }
            }
            TitleSection(TitleEffect.INCLUDE, draft, invalid, edit)
            TitleSection(TitleEffect.EXCLUDE, draft, invalid, edit)
            results?.let { PreviewResults(it) }
            FilterActions(
                save = { if (valid()) save(trial()) },
                preview = startPreview,
                checking = checking != null
            )
            TextAction("Back", back)
        }
    }
}

@Composable
private fun FilterActions(save: () -> Unit, preview: (() -> Unit)?, checking: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ActionButton("Save filters", save, Modifier.weight(1f))
        if (preview != null) {
            OutlineAction(
                if (checking) "Checking events…" else "Preview matches",
                preview,
                Modifier.weight(1f),
                enabled = !checking
            )
        }
    }
}

@Composable
private fun PreviewResults(outcome: PreviewOutcome) {
    Column(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }) {
        HorizontalDivider(color = Line)
        Column(
            Modifier.padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (outcome) {
                is PreviewOutcome.Unavailable -> Text(
                    "Couldn’t read this calendar. Check calendar access and try again.",
                    color = Attention,
                    style = MaterialTheme.typography.bodySmall
                )
                is PreviewOutcome.Matches -> MatchList(outcome)
            }
        }
    }
}

@Composable
private fun MatchList(outcome: PreviewOutcome.Matches) {
    Text(
        "${outcome.count} matching ${if (outcome.count == 1) "event" else "events"}",
        color = Ink,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.semantics { heading() }
    )
    if (outcome.next.isNotEmpty()) {
        Column {
            outcome.next.forEach { meeting ->
                Column(
                    Modifier.padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        meeting.title.ifBlank { "Untitled event" },
                        color = Ink,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "${previewDate.format(Instant.ofEpochMilli(meeting.beginMillis))} · " +
                            displayTime(meeting.beginMillis),
                        color = Muted,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
    val note = when {
        outcome.count == 0 -> "Try widening the title, RSVP, or repeat rules."
        outcome.count > PREVIEW_SHOWN -> "Showing the next $PREVIEW_SHOWN events."
        else -> null
    }
    note?.let { Text(it, color = Muted, style = MaterialTheme.typography.bodySmall) }
}

@Composable
private fun RsvpSection(draft: EventFilter, edit: (EventFilter) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GroupLabel("Your RSVP")
        Column {
            Rsvp.entries.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { response ->
                        CheckRow(
                            responseLabels.getValue(response),
                            response in draft.responses,
                            Modifier.weight(1f)
                        ) {
                            edit(
                                draft.copy(responses = toggleResponse(draft.responses, response))
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TitleSection(
    effect: TitleEffect,
    draft: EventFilter,
    invalid: Int?,
    edit: (EventFilter) -> Unit
) {
    val included = effect == TitleEffect.INCLUDE
    val noun = if (included) "term" else "exclusion"
    val rows = draft.titleRules.withIndex().filter { it.value.effect == effect }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GroupLabel(if (included) "Include titles" else "Exclude titles")
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (included && rows.size > 1) {
                FormField("Combine terms") {
                    SelectField(draft.titleMode, modeLabels, "Combine terms") {
                        edit(draft.copy(titleMode = it))
                    }
                }
            }
            if (!included) {
                Text(
                    "Any matching exclusion blocks the alarm.",
                    color = Muted,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            rows.forEachIndexed { position, (index, rule) ->
                TitleRuleRow(
                    "$noun ${position + 1}",
                    rule,
                    invalid == index,
                    change = { edit(draft.copy(titleRules = draft.titleRules.replace(index, it))) },
                    remove = { edit(draft.copy(titleRules = draft.titleRules.without(index))) }
                )
            }
            OutlineAction(
                if (included) "Add term" else "Add exclusion",
                { edit(draft.copy(titleRules = draft.titleRules + starterRule(effect))) },
                compact = true
            )
        }
    }
}

@Composable
private fun TitleRuleRow(
    label: String,
    rule: TitleRule,
    invalid: Boolean,
    change: (TitleRule) -> Unit,
    remove: () -> Unit
) {
    val error = "Enter a valid regular expression.".takeIf { invalid }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SelectField(rule.match, matchLabels, "Match type for $label") {
            change(rule.copy(match = it))
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PlainTextField(
                rule.pattern,
                { change(rule.copy(pattern = it.take(TITLE_PATTERN_MAX_LENGTH))) },
                "Text or pattern for $label",
                Modifier.weight(1f),
                placeholder = "Text or pattern",
                errorMessage = error
            )
            IconButton(remove, Modifier.size(44.dp)) {
                Icon(
                    painterResource(R.drawable.ic_design_close),
                    contentDescription = "Remove $label",
                    modifier = Modifier.size(22.dp),
                    tint = Ink
                )
            }
        }
        error?.let { Text(it, color = Attention, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun CheckRow(label: String, checked: Boolean, modifier: Modifier, toggle: () -> Unit) {
    Row(
        modifier.toggleable(checked, role = Role.Checkbox, onValueChange = { toggle() })
            .heightIn(min = 44.dp)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Checkbox(
            checked,
            onCheckedChange = null,
            colors = CheckboxDefaults.colors(
                checkedColor = Accent,
                uncheckedColor = Outline,
                checkmarkColor = MaterialTheme.colorScheme.onPrimary
            )
        )
        Text(label, color = Ink)
    }
}

private fun <T> List<T>.replace(index: Int, value: T): List<T> =
    mapIndexed { i, item -> if (i == index) value else item }

private fun <T> List<T>.without(index: Int): List<T> = filterIndexed { i, _ -> i != index }
