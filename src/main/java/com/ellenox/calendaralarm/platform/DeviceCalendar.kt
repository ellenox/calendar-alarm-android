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
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

class DeviceCalendar(private val resolver: ContentResolver) : CalendarReader {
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
    CalendarContract.Instances.SELF_ATTENDEE_STATUS, CalendarContract.Instances.HAS_ATTENDEE_DATA
)

fun readInstance(cursor: Cursor): MeetingInstance = MeetingInstance(
    eventId = cursor.number(CalendarContract.Instances.EVENT_ID),
    calendarId = cursor.number(CalendarContract.Instances.CALENDAR_ID),
    beginMillis = cursor.number(CalendarContract.Instances.BEGIN),
    endMillis = cursor.number(CalendarContract.Instances.END),
    title = cursor.getString(
        cursor.getColumnIndexOrThrow(CalendarContract.Instances.TITLE)
    ).orEmpty(),
    allDay = cursor.number(CalendarContract.Instances.ALL_DAY) != 0L,
    cancelled = cursor.number(CalendarContract.Instances.STATUS) ==
        CalendarContract.Events.STATUS_CANCELED.toLong(),
    declined = cursor.number(CalendarContract.Instances.SELF_ATTENDEE_STATUS) ==
        CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED.toLong(),
    hasAttendeeData = cursor.number(CalendarContract.Instances.HAS_ATTENDEE_DATA) != 0L
)

private fun Cursor.number(column: String): Long {
    val index = getColumnIndexOrThrow(column)
    return if (isNull(index)) 0 else getLong(index)
}
