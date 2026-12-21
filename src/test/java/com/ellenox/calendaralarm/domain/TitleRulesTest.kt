package com.ellenox.calendaralarm.domain

import com.ellenox.calendaralarm.domain.TitleEffect.EXCLUDE
import com.ellenox.calendaralarm.domain.TitleEffect.INCLUDE
import com.ellenox.calendaralarm.domain.TitleMatch.CONTAINS
import com.ellenox.calendaralarm.domain.TitleMatch.EXACT
import com.ellenox.calendaralarm.domain.TitleMatch.REGEX
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleRulesTest {
    private fun matches(title: String, vararg rules: TitleRule, mode: TitleMode = TitleMode.ANY) =
        titleMatcher(mode, rules.toList())(title)

    @Test fun `each match type ignores case`() {
        assertTrue(matches("Team Catch-up", TitleRule(INCLUDE, CONTAINS, "catch")))
        assertTrue(matches("  Design Review ", TitleRule(INCLUDE, EXACT, "design review")))
        assertFalse(matches("Design review notes", TitleRule(INCLUDE, EXACT, "design review")))
        assertTrue(matches("TEAM sync", TitleRule(INCLUDE, REGEX, "^team\\b")))
        assertFalse(matches("Teams sync", TitleRule(INCLUDE, REGEX, "^team\\b")))
    }

    @Test fun `inclusions combine by any or all and an exclusion always wins`() {
        val review = TitleRule(INCLUDE, CONTAINS, "review")
        val design = TitleRule(INCLUDE, CONTAINS, "design")
        val draft = TitleRule(EXCLUDE, CONTAINS, "draft")
        assertTrue(matches("Code review", review, design))
        assertFalse(matches("Code review", review, design, mode = TitleMode.ALL))
        assertTrue(matches("Design review", review, design, mode = TitleMode.ALL))
        assertFalse(matches("Design review draft", review, design, draft))
        assertFalse(matches("Lunch", review, design))
    }

    @Test fun `without inclusion terms every title passes unless excluded`() {
        assertTrue(matches("Anything"))
        val lunch = TitleRule(EXCLUDE, CONTAINS, "lunch")
        assertTrue(matches("Standup", lunch))
        assertFalse(matches("Team Lunch", lunch))
    }

    @Test fun `blank terms are dropped and text terms are trimmed`() {
        val rules = listOf(
            TitleRule(INCLUDE, CONTAINS, "  review "),
            TitleRule(INCLUDE, EXACT, "   "),
            TitleRule(EXCLUDE, REGEX, " x "),
            TitleRule(EXCLUDE, REGEX, "")
        )
        assertEquals(
            listOf(TitleRule(INCLUDE, CONTAINS, "review"), TitleRule(EXCLUDE, REGEX, " x ")),
            normalizeTitleRules(rules)
        )
    }

    @Test fun `the first invalid regex is reported by its position`() {
        val rules = listOf(
            TitleRule(INCLUDE, CONTAINS, "["),
            TitleRule(INCLUDE, REGEX, ""),
            TitleRule(EXCLUDE, REGEX, "ok|fine"),
            TitleRule(EXCLUDE, REGEX, "(unclosed")
        )
        assertEquals(3, invalidTitleRule(rules))
        assertNull(invalidTitleRule(rules.take(3)))
    }

    @Test fun `a rule that no longer compiles cannot silence an alarm`() {
        assertTrue(matches("Standup", TitleRule(INCLUDE, REGEX, "(unclosed")))
        assertTrue(matches("Standup", TitleRule(EXCLUDE, REGEX, "(unclosed")))
    }

    @Test(timeout = 2_000)
    fun `patterns that backtrack badly elsewhere finish in linear time`() {
        val title = "a".repeat(10_000) + "!"
        assertFalse(matches(title, TitleRule(INCLUDE, REGEX, "^(a+)+$")))
        assertFalse(matches(title, TitleRule(INCLUDE, REGEX, "^(a|aa)*$")))
    }

    @Test fun `title rules join the calendar's other event filters`() {
        val now = 1_788_948_000_000L
        val meeting = MeetingInstance(7, 1, now + 600_000, now + 3_600_000, "Weekly lunch")
        val filter = EventFilter(titleRules = listOf(TitleRule(EXCLUDE, CONTAINS, "lunch")))
        val settings = AlarmSettings(
            mapOf(1L to MeetingMode.ALL_TIMED_EVENTS),
            eventFilters = mapOf(1L to filter)
        )
        assertFalse(qualifies(meeting, settings, now))
        assertTrue(excludedByCalendar(meeting, settings))
        assertTrue(qualifies(meeting.copy(title = "Weekly sync"), settings, now))
    }
}
