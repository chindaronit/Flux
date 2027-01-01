package com.flux.ui.screens.analytics

import android.util.Log
import com.flux.data.model.EventCompletionEntity
import com.flux.data.model.EventInstanceModel
import com.flux.data.model.EventModel
import com.flux.data.model.ImportedCalendarSeries
import com.flux.data.model.RecurrenceRule
import com.flux.data.model.occursOn
import com.flux.other.calendar.CalendarOccurrenceEngine
import kotlinx.coroutines.CancellationException
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId

/**
 * Counts each occurrence in the week when it starts. Calendar completions are authoritative for
 * calendar-backed events; date-only legacy completions apply only to events without a series.
 */
internal fun calculateWeeklyStats(
    events: List<EventModel>,
    instances: List<EventInstanceModel>,
    series: List<ImportedCalendarSeries>,
    completions: Set<EventCompletionEntity>,
    now: Instant = Instant.now(),
    zone: ZoneId = ZoneId.systemDefault()
): WeeklyEventStats {
    val today = now.atZone(zone).toLocalDate()
    val firstDay = today.with(DayOfWeek.MONDAY)
    val from = firstDay.atStartOfDay(zone).toInstant()
    val until = firstDay.plusDays(7).atStartOfDay(zone).toInstant()
    val seriesIds = series.mapTo(mutableSetOf()) { it.event.id }
    val legacyDone = instances.mapTo(mutableSetOf()) { it.eventId to it.instanceDate }

    var upcoming = 0
    var current = 0
    var completed = 0
    var failed = 0

    fun count(start: Instant, end: Instant, done: Boolean) {
        when {
            done -> completed++
            start > now -> upcoming++
            now < end -> current++
            else -> failed++
        }
    }

    for (calendar in series) {
        val occurrences = try {
            CalendarOccurrenceEngine.between(calendar, from, until, zone)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("EventAnalytics", "Could not expand calendar series", e)
            continue
        }
        for (occurrence in occurrences) {
            // The engine also returns events overlapping the range from an earlier week.
            if (occurrence.start < from || occurrence.start >= until) continue
            count(
                occurrence.start,
                occurrence.end,
                EventCompletionEntity(occurrence.eventId, occurrence.occurrenceKey) in completions
            )
        }
    }

    for (event in events) {
        if (event.id in seriesIds) continue
        val time = Instant.ofEpochMilli(event.startDateTime).atZone(zone).toLocalTime()
        for (dayOffset in 0L..6L) {
            val date = firstDay.plusDays(dayOffset)
            if (!event.occursOn(date)) continue
            val start = date.atTime(time).atZone(zone).toInstant()
            val end = if (event.recurrence == RecurrenceRule.Once &&
                event.endDateTime > event.startDateTime
            ) Instant.ofEpochMilli(event.endDateTime) else start
            count(start, end, (event.id to date.toEpochDay()) in legacyDone)
        }
    }

    return WeeklyEventStats(upcoming, current, completed, failed)
}
