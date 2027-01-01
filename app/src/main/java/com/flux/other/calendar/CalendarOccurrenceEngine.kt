package com.flux.other.calendar

import com.flux.data.model.CalendarOccurrence
import com.flux.data.model.ImportedCalendarSeries

import java.time.temporal.TemporalAmount
import java.time.Period as DatePeriod
import net.fortuna.ical4j.model.Period
import net.fortuna.ical4j.model.Property
import net.fortuna.ical4j.model.component.CalendarComponent
import net.fortuna.ical4j.model.component.VEvent
import net.fortuna.ical4j.model.property.DateProperty
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.Temporal

/** Expands the same occurrence identities for calendar pages and reminders. */
object CalendarOccurrenceEngine {
    fun between(
        series: ImportedCalendarSeries,
        from: Instant,
        until: Instant,
        viewZone: ZoneId,
    ): List<CalendarOccurrence> {
        require(from < until)
        val master = event(series.event.calendarData)
        if (master.cancelled()) return emptyList()
        val start = requireNotNull(master.startDateOrNull())
        val changes = series.overrides.map {
            val edit = event(it.calendarData)
            val recurrence = edit.getProperties<Property>().first { p -> p.name == Property.RECURRENCE_ID }
            val original = requireNotNull((recurrence as? DateProperty<*>)?.date)
            val range = recurrence.toString().substringBefore(':').split(';')
                .any { parameter -> parameter.equals("RANGE=THISANDFUTURE", ignoreCase = true) }
            Change(original, edit, range)
        }.sortedBy { instant(it.original, viewZone) }
        val ranges = changes.filter { it.appliesToFollowing }
        val shifts = ranges.mapNotNull { change ->
            change.event.startDateOrNull()?.let { shifted ->
                Duration.between(instant(change.original, viewZone), instant(shifted, viewZone))
            }
        }
        val masterEnd = end(master, start)
        val duration = Duration.between(instant(start, viewZone), instant(masterEnd, viewZone))
        val queryStart = from - maxOf(duration, Duration.ZERO)
            .minus(shifts.filter { !it.isNegative }.maxOrNull() ?: Duration.ZERO)
        val queryEnd = until.minus(shifts.filter { it.isNegative }.minOrNull() ?: Duration.ZERO)
        requireManageableExpansion(master, queryStart, queryEnd)
        val periods = master.calculateRecurrenceSet<Temporal>(
            Period(align(queryStart, start, viewZone), alignEnd(queryEnd, start, viewZone))
        )
        val exact = changes.associateBy { key(it.original, viewZone) }
        val result = mutableMapOf<String, CalendarOccurrence>()
        fun add(original: Temporal, actualStart: Temporal, actualEnd: Temporal, fields: VEvent) {
            val first = instant(actualStart, viewZone)
            val last = instant(actualEnd, viewZone)
            if ((first >= until) || (if (first == last) first < from else last <= from)) return
            val id = key(original, viewZone)
            result[id] = CalendarOccurrence(
                eventId = series.event.id,
                occurrenceKey = id,
                title = fields.propertyValue(Property.SUMMARY) ?: series.event.title,
                description = fields.propertyValue(Property.DESCRIPTION)
                    ?: master.propertyValue(Property.DESCRIPTION).orEmpty(),
                start = first,
                end = last,
                allDay = actualStart is LocalDate,
                displayAlarms = fields.displayAlarms(),
                originalStart = original,
                actualStart = actualStart,
                actualEnd = actualEnd,
                effectiveComponent = fields.toString()
            )
        }
        for (period in periods) {
            val original = period.start
            if (key(original, viewZone) in exact) continue
            val range = ranges.lastOrNull { instant(it.original, viewZone) <= instant(original, viewZone) }
            if (range == null) {
                add(original, original, period.end, master)
            } else if (!range.event.cancelled()) {
                val replacementStart = range.event.startDateOrNull() ?: continue
                val displacement = delta(range.original, replacementStart, viewZone)
                val shifted = original.plus(displacement)
                val replacementEnd = delta(replacementStart, end(range.event, replacementStart), viewZone)
                add(original, shifted, shifted.plus(replacementEnd), range.event)
            }
        }
        // Detached edits can enter a window even if their original start is outside it.
        for (change in changes) {
            if (change.event.cancelled()) continue
            val actual = change.event.startDateOrNull() ?: continue
            val last = if (change.event.propertyValue(Property.DTEND) != null ||
                change.event.propertyValue(Property.DURATION) != null
            ) end(change.event, actual) else actual.plus(delta(start, masterEnd, viewZone))
            add(change.original, actual, last, change.event)
        }
        return result.values.sortedWith(compareBy(CalendarOccurrence::start, CalendarOccurrence::occurrenceKey))
    }

    private fun requireManageableExpansion(event: VEvent, start: Instant, end: Instant) {
        val rule = event.propertyValue(Property.RRULE) ?: return
        val parts = rule.split(';').mapNotNull {
            val pair = it.split('=', limit = 2)
            if (pair.size == 2) pair[0] to pair[1] else null
        }.toMap()
        val maximum = 25_000L
        if ((parts["COUNT"]?.toLongOrNull() ?: Long.MAX_VALUE) <= maximum) return
        val baseSeconds = when (parts["FREQ"]) {
            "SECONDLY" -> 1L
            "MINUTELY" -> 60L
            "HOURLY" -> 3600L
            else -> 86_400L
        }
        val interval = (parts["INTERVAL"]?.toLongOrNull() ?: 1L).coerceAtLeast(1L)
        fun count(key: String) = parts[key]?.split(',')?.size?.toLong() ?: 1L
        val clockSlots = when (baseSeconds) {
            1L -> 1L
            60L -> count("BYSECOND")
            3600L -> count("BYMINUTE") * count("BYSECOND")
            else -> count("BYHOUR") * count("BYMINUTE") * count("BYSECOND")
        }
        val intervalSeconds = baseSeconds * (if (baseSeconds < 86_400L || parts["FREQ"] == "DAILY") interval else 1L)
        val steps = Duration.between(start, end).seconds.coerceAtLeast(0) / intervalSeconds + 2
        require(steps <= maximum / clockSlots) { "Calendar series is too dense for this view" }
    }

    private data class Change(val original: Temporal, val event: VEvent, val appliesToFollowing: Boolean)

    private fun event(calendar: String): VEvent =
        ICalendarCodec.parse(calendar).getComponents<CalendarComponent>().filterIsInstance<VEvent>().single()

    private fun VEvent.cancelled() = propertyValue(Property.STATUS) == "CANCELLED"

    private fun end(event: VEvent, start: Temporal): Temporal =
        event.getEndDate<Temporal>(true).orElse(null)?.date
            ?: if (start is LocalDate) start.plusDays(1) else start

    private fun delta(start: Temporal, end: Temporal, zone: ZoneId): TemporalAmount =
        when {
            start is LocalDate && end is LocalDate -> DatePeriod.between(start, end)
            start is LocalDateTime && end is LocalDateTime -> Duration.between(start, end)
            else -> Duration.between(instant(start, zone), instant(end, zone))
        }

    private fun alignEnd(time: Instant, template: Temporal, zone: ZoneId): Temporal {
        if (template !is LocalDate) return align(time, template, zone)
        val local = time.atZone(zone)
        val day = local.toLocalDate()
        return if (day.atStartOfDay(zone).toInstant() == time) day else day.plusDays(1)
    }

    private fun align(time: Instant, template: Temporal, zone: ZoneId): Temporal = when (template) {
        is LocalDate -> time.atZone(zone).toLocalDate()
        is LocalDateTime -> time.atZone(zone).toLocalDateTime()
        is ZonedDateTime -> time.atZone(template.zone)
        is OffsetDateTime -> time.atOffset(template.offset)
        else -> time
    }

    private fun instant(time: Temporal, zone: ZoneId): Instant = when (time) {
        is LocalDate -> time.atStartOfDay(zone).toInstant()
        is LocalDateTime -> time.atZone(zone).toInstant()
        else -> Instant.from(time)
    }

    private fun key(time: Temporal, zone: ZoneId): String = when (time) {
        is LocalDate -> "D:$time"
        is LocalDateTime -> "L:$time"
        else -> instantOccurrenceKey(instant(time, zone))
    }
}
