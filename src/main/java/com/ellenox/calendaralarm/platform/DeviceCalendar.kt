package com.ellenox.calendaralarm.platform

import android.content.ContentResolver
import android.content.ContentUris
import android.database.Cursor
import android.database.sqlite.SQLiteException
import android.os.CancellationSignal
import android.os.OperationCanceledException
import android.provider.CalendarContract
import com.ellenox.calendaralarm.application.AlarmIssue
import com.ellenox.calendaralarm.application.CalendarReader
import com.ellenox.calendaralarm.application.CalendarSource
import com.ellenox.calendaralarm.application.CalendarUnavailable
import com.ellenox.calendaralarm.domain.MeetingInstance
import com.ellenox.calendaralarm.domain.Rsvp
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

private const val EVENT_QUERY_BATCH_SIZE = 500

class DeviceCalendar(private val resolver: ContentResolver) : CalendarReader {
    override suspend fun eventCalendars(eventIds: Set<Long>): Map<Long, Long> = buildMap {
        val events = CalendarContract.Events.CONTENT_URI
        val id = CalendarContract.Events._ID
        val calendarId = CalendarContract.Events.CALENDAR_ID
        val deleted = CalendarContract.Events.DELETED
        for (batch in eventIds.chunked(EVENT_QUERY_BATCH_SIZE)) {
            val live: Map<Long, Long> = query { signal ->
                resolver.query(
                    events,
                    arrayOf(id, calendarId),
                    "$id IN (${batch.joinToString(",") { "?" }}) AND $deleted = 0",
                    batch.map { it.toString() }.toTypedArray(),
                    null,
                    signal
                )?.use { cursor ->
                    buildMap {
                        while (cursor.moveToNext()) put(cursor.getLong(0), cursor.getLong(1))
                    }
                } ?: throw CalendarUnavailable(AlarmIssue.PROVIDER_UNAVAILABLE)
            }
            putAll(live)
        }
    }

    override suspend fun calendars(): List<CalendarSource> = query { signal ->
        resolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            arrayOf("_id", "calendar_displayName", "account_name"),
            null, null, "calendar_displayName ASC", signal
        )?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(
                    CalendarSource(
                        cursor.getLong(0),
                        cursor.getString(1).orEmpty(),
                        cursor.getString(2).orEmpty()
                    )
                )
            }
        } ?: throw CalendarUnavailable(AlarmIssue.PROVIDER_UNAVAILABLE)
    }

    override suspend fun instances(
        fromMillis: Long,
        untilMillis: Long,
        calendarIds: Set<Long>
    ): List<MeetingInstance> {
        if (calendarIds.isEmpty()) return emptyList()
        return query { signal ->
            val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
                ContentUris.appendId(it, fromMillis)
                ContentUris.appendId(it, untilMillis)
            }.build()
            resolver.query(
                uri, instanceColumns,
                "calendar_id IN (${calendarIds.joinToString(",") { "?" }})",
                calendarIds.map { it.toString() }.toTypedArray(), "begin ASC", signal
            )?.use { cursor ->
                buildList { while (cursor.moveToNext()) add(readInstance(cursor)) }
            } ?: throw CalendarUnavailable(AlarmIssue.PROVIDER_UNAVAILABLE)
        }
    }

    private suspend fun <T> query(block: (CancellationSignal) -> T): T = withContext(
        Dispatchers.IO
    ) {
        suspendCancellableCoroutine { continuation ->
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            try {
                continuation.resume(block(signal))
            } catch (_: SecurityException) {
                continuation.resumeWithException(CalendarUnavailable(AlarmIssue.CALENDAR_ACCESS))
            } catch (_: SQLiteException) {
                continuation.resumeWithException(
                    CalendarUnavailable(AlarmIssue.PROVIDER_UNAVAILABLE)
                )
            } catch (_: IllegalArgumentException) {
                continuation.resumeWithException(
                    CalendarUnavailable(AlarmIssue.PROVIDER_UNAVAILABLE)
                )
            } catch (_: OperationCanceledException) {
                if (continuation.isActive) {
                    continuation.resumeWithException(
                        CalendarUnavailable(AlarmIssue.PROVIDER_UNAVAILABLE)
                    )
                }
            }
        }
    }
}

val instanceColumns get() = arrayOf(
    CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.CALENDAR_ID,
    CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
    CalendarContract.Instances.TITLE,
    CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.STATUS,
    CalendarContract.Instances.SELF_ATTENDEE_STATUS, CalendarContract.Instances.HAS_ATTENDEE_DATA,
    CalendarContract.Instances.RRULE, CalendarContract.Instances.RDATE,
    CalendarContract.Instances.ORIGINAL_ID, CalendarContract.Instances.ORIGINAL_SYNC_ID
)

fun readInstance(cursor: Cursor): MeetingInstance {
    val eventId = cursor.number(CalendarContract.Instances.EVENT_ID)
    val originalId = cursor.optionalNumber(CalendarContract.Instances.ORIGINAL_ID)
    val repeating = isRepeating(
        rrule = cursor.text(CalendarContract.Instances.RRULE),
        rdate = cursor.text(CalendarContract.Instances.RDATE),
        originalId = originalId,
        originalSyncId = cursor.text(CalendarContract.Instances.ORIGINAL_SYNC_ID)
    )
    return readMeeting(cursor, eventId, seriesId(repeating, eventId, originalId))
}

fun seriesId(repeating: Boolean, eventId: Long, originalId: Long?): Long? =
    if (repeating) originalId ?: eventId else null

private fun readMeeting(cursor: Cursor, eventId: Long, seriesId: Long?) = MeetingInstance(
    eventId = eventId,
    calendarId = cursor.number(CalendarContract.Instances.CALENDAR_ID),
    beginMillis = cursor.number(CalendarContract.Instances.BEGIN),
    endMillis = cursor.number(CalendarContract.Instances.END),
    title = cursor.text(CalendarContract.Instances.TITLE).orEmpty(),
    allDay = cursor.number(CalendarContract.Instances.ALL_DAY) != 0L,
    cancelled = cursor.number(CalendarContract.Instances.STATUS) ==
        CalendarContract.Events.STATUS_CANCELED.toLong(),
    response = rsvpFor(cursor.optionalNumber(CalendarContract.Instances.SELF_ATTENDEE_STATUS)),
    hasAttendeeData = cursor.number(CalendarContract.Instances.HAS_ATTENDEE_DATA) != 0L,
    seriesId = seriesId
)

fun rsvpFor(selfAttendeeStatus: Long?): Rsvp = when (selfAttendeeStatus?.toInt()) {
    CalendarContract.Attendees.ATTENDEE_STATUS_ACCEPTED -> Rsvp.ACCEPTED
    CalendarContract.Attendees.ATTENDEE_STATUS_TENTATIVE -> Rsvp.TENTATIVE
    CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED -> Rsvp.DECLINED
    else -> Rsvp.NO_REPLY
}

fun isRepeating(
    rrule: String?,
    rdate: String?,
    originalId: Long?,
    originalSyncId: String?
): Boolean = !rrule.isNullOrBlank() || !rdate.isNullOrBlank() || originalId != null ||
    !originalSyncId.isNullOrBlank()

private fun Cursor.number(column: String): Long = optionalNumber(column) ?: 0

private fun Cursor.optionalNumber(column: String): Long? {
    val index = getColumnIndexOrThrow(column)
    return if (isNull(index)) null else getLong(index)
}

private fun Cursor.text(column: String): String? {
    val index = getColumnIndexOrThrow(column)
    return if (isNull(index)) null else getString(index)
}
