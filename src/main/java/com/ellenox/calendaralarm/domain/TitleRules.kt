package com.ellenox.calendaralarm.domain

import com.google.re2j.Pattern
import com.google.re2j.PatternSyntaxException

enum class TitleEffect { INCLUDE, EXCLUDE }

enum class TitleMatch { CONTAINS, EXACT, REGEX }

enum class TitleMode { ANY, ALL }

data class TitleRule(val effect: TitleEffect, val match: TitleMatch, val pattern: String)

const val TITLE_PATTERN_MAX_LENGTH = 120

// RE2/J matches in linear time, so no pattern or title can stall planning.
fun titleMatcher(mode: TitleMode, rules: List<TitleRule>): (String) -> Boolean {
    val included = rules.filter { it.effect == TitleEffect.INCLUDE }.mapNotNull(::ruleMatcher)
    val excluded = rules.filter { it.effect == TitleEffect.EXCLUDE }.mapNotNull(::ruleMatcher)
    return { title ->
        when {
            excluded.any { it(title) } -> false
            included.isEmpty() -> true
            mode == TitleMode.ALL -> included.all { it(title) }
            else -> included.any { it(title) }
        }
    }
}

fun normalizeTitleRules(rules: List<TitleRule>): List<TitleRule> = rules
    .map { if (it.match == TitleMatch.REGEX) it else it.copy(pattern = it.pattern.trim()) }
    .filter { it.pattern.isNotEmpty() }

fun invalidTitleRule(rules: List<TitleRule>): Int? = rules.indexOfFirst {
    it.match == TitleMatch.REGEX && it.pattern.isNotEmpty() && compileOrNull(it.pattern) == null
}.takeIf { it >= 0 }

private fun ruleMatcher(rule: TitleRule): ((String) -> Boolean)? {
    val text = rule.pattern.lowercase()
    return when (rule.match) {
        TitleMatch.CONTAINS -> { title -> title.lowercase().contains(text) }
        TitleMatch.EXACT -> { title -> title.trim().lowercase() == text }
        TitleMatch.REGEX -> compileOrNull(rule.pattern)?.let { regex ->
            { title -> regex.matcher(title).find() }
        }
    }
}

private fun compileOrNull(pattern: String): Pattern? = try {
    Pattern.compile(pattern, Pattern.CASE_INSENSITIVE)
} catch (_: PatternSyntaxException) {
    null
}
