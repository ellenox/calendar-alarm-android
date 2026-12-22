package com.ellenox.calendaralarm.domain

enum class Rsvp { ACCEPTED, TENTATIVE, NO_REPLY, DECLINED }

enum class RepeatFilter { ANY, REPEATING, ONE_TIME }

val DEFAULT_RESPONSES: Set<Rsvp> = setOf(Rsvp.ACCEPTED, Rsvp.TENTATIVE, Rsvp.NO_REPLY)

data class EventFilter(
    val responses: Set<Rsvp> = DEFAULT_RESPONSES,
    val repeat: RepeatFilter = RepeatFilter.ANY,
    val titleMode: TitleMode = TitleMode.ANY,
    val titleRules: List<TitleRule> = emptyList()
) {
    private val titleCheck by lazy { titleMatcher(titleMode, titleRules) }

    fun allowsTitle(title: String): Boolean = titleCheck(title)
}

fun eventFilter(settings: AlarmSettings, calendarId: Long): EventFilter =
    settings.eventFilters[calendarId] ?: EventFilter()

fun passesEventFilter(meeting: MeetingInstance, filter: EventFilter): Boolean =
    meeting.response in filter.responses && when (filter.repeat) {
        RepeatFilter.ANY -> true
        RepeatFilter.REPEATING -> meeting.repeats
        RepeatFilter.ONE_TIME -> !meeting.repeats
    } && filter.allowsTitle(meeting.title)

fun excludedByCalendar(meeting: MeetingInstance, settings: AlarmSettings): Boolean =
    meeting.cancelled || !passesEventFilter(meeting, eventFilter(settings, meeting.calendarId))
