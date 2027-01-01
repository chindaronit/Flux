package com.flux.other.calendar

import com.flux.data.model.CalendarEventEntity
import com.flux.data.model.CalendarEventOverrideEntity
import com.flux.data.model.CalendarOccurrence
import com.flux.data.model.ImportedCalendarSeries

import java.time.ZonedDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import net.fortuna.ical4j.data.CalendarBuilder
import net.fortuna.ical4j.model.Calendar
import net.fortuna.ical4j.model.ComponentList
import net.fortuna.ical4j.model.Property
import net.fortuna.ical4j.model.component.CalendarComponent
import net.fortuna.ical4j.model.component.VEvent
import net.fortuna.ical4j.model.property.Description
import net.fortuna.ical4j.model.property.Summary
import java.io.StringReader
import java.time.temporal.Temporal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID

object ICalendarCodec {
    private const val MAX_INPUT_LENGTH = 8 * 1024 * 1024

    fun parse(input: String): Calendar {
        require(input.length <= MAX_INPUT_LENGTH) { "Calendar is too large" }
        return CalendarBuilder().build(StringReader(input))
    }

    fun readSeries(input: String, workspaceId: String): List<ImportedCalendarSeries> {
        val calendar = parse(input)
        val components = calendar.getComponents<CalendarComponent>()
        val retained = components.filterNot { it is VEvent }
        return components.filterIsInstance<VEvent>().groupBy { event ->
            requireNotNull(event.propertyValue(Property.UID)?.takeIf(String::isNotBlank)) {
                "Event is missing a UID"
            }
        }.map { [uid, series] ->
            val master = requireNotNull(series.singleOrNull {
                it.propertyValue(Property.RECURRENCE_ID) == null
            }) { "Expected one master event for UID $uid" }
            require(master.startDateOrNull() != null) { "Event is missing a start date" }
            val id = UUID.randomUUID().toString()
            val event = CalendarEventEntity(
                id = id,
                workspaceId = workspaceId,
                uid = uid,
                title = master.propertyValue(Property.SUMMARY).orEmpty(),
                calendarData = serialize(calendar, retained + master),
                isImported = true
            )
            val overrides = series.filter { it !== master }.map { override ->
                val key = requireNotNull(override.propertyValue(Property.RECURRENCE_ID))
                CalendarEventOverrideEntity(id, key, serialize(calendar, retained + override))
            }
            require(overrides.map { it.recurrenceId }.toSet().size == overrides.size) {
                "Duplicate recurrence identifier for UID $uid"
            }
            ImportedCalendarSeries(event, overrides)
        }
    }

    fun draftOverride(
        series: ImportedCalendarSeries, occurrence: CalendarOccurrence, following: Boolean
    ): String {
        require(series.event.id == occurrence.eventId)
        val original = requireNotNull(occurrence.originalStart)
        val start = requireNotNull(occurrence.actualStart)
        val end = requireNotNull(occurrence.actualEnd)
        val calendar = parse(writeSeries(series))
        val components = calendar.getComponents<CalendarComponent>()
        val previous = components.filterIsInstance<VEvent>().firstOrNull { event ->
            val recurrence = event.getProperties<Property>().firstOrNull { it.name == Property.RECURRENCE_ID }
                as? net.fortuna.ical4j.model.property.DateProperty<*>
            recurrence?.date?.let { sameRecurrence(it, original) } == true
        }
        require(following || previous?.getProperties<Property>()?.none {
            it.name == Property.RECURRENCE_ID && it.toString().substringBefore(':').contains("RANGE=THISANDFUTURE", ignoreCase = true)
        } != false) { "This occurrence anchors an existing change to following events." }
        val lines = requireNotNull(occurrence.effectiveComponent)
            .replace(Regex("\r?\n[ \t]"), "").lineSequence().filter { it.isNotBlank() }
        val replacement = buildString {
            var insideAlarm = false
            for (line in lines) {
                val name = line.substringBefore(':').substringBefore(';')
                if (line == "BEGIN:VALARM") insideAlarm = true
                if (insideAlarm || name !in overrideFields) {
                    if (line == "END:VEVENT") {
                        append(temporalLine("RECURRENCE-ID", original, if (following) ";RANGE=THISANDFUTURE" else ""))
                        append(temporalLine("DTSTART", start))
                        if (start != end) append(temporalLine("DTEND", end))
                    }
                    append(line).append("\r\n")
                }
                if (line == "END:VALARM") insideAlarm = false
            }
        }
        return serialize(calendar, components.filter { it !== previous })
            .substringBeforeLast("END:VCALENDAR") + replacement + "END:VCALENDAR\r\n"
    }

    fun cancelOccurrence(
        series: ImportedCalendarSeries, occurrence: CalendarOccurrence, following: Boolean, zone: ZoneId
    ): String {
        val original = requireNotNull(occurrence.originalStart)
        val draft = parse(draftOverride(series, occurrence, following))
        val components = draft.getComponents<CalendarComponent>()
        val target = components.filterIsInstance<VEvent>().single {
            val recurrence = it.getProperties<Property>().firstOrNull { property -> property.name == Property.RECURRENCE_ID }
                as? net.fortuna.ical4j.model.property.DateProperty<*>
            recurrence?.date?.let { date -> sameRecurrence(date, original) } == true
        }
        target.setPropertyList(target.propertyList.replace(net.fortuna.ical4j.model.property.Status("CANCELLED")))
        val kept = if (!following) components else components.filter { component ->
            if (component !is VEvent || component === target) true
            else {
                val recurrence = component.getProperties<Property>().firstOrNull { it.name == Property.RECURRENCE_ID }
                    as? net.fortuna.ical4j.model.property.DateProperty<*>
                recurrence?.date?.asInstant(zone)?.let { it < original.asInstant(zone) } ?: true
            }
        }
        return serialize(draft, kept)
    }

    private val overrideFields = setOf("DTSTART", "DTEND", "DURATION", "RRULE", "RDATE", "EXDATE", "EXRULE", "RECURRENCE-ID")

    private fun sameRecurrence(a: Temporal, b: Temporal): Boolean =
        if (a is LocalDate || a is LocalDateTime || b is LocalDate || b is LocalDateTime) a == b
        else Instant.from(a) == Instant.from(b)

    private fun temporalLine(name: String, time: Temporal, extra: String = ""): String {
        val date = DateTimeFormatter.BASIC_ISO_DATE
        val dateTime = DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss", Locale.ROOT)
        return when (time) {
            is LocalDate -> "$name;VALUE=DATE$extra:${date.format(time)}\r\n"
            is LocalDateTime -> "$name$extra:${dateTime.format(time)}\r\n"
            is ZonedDateTime -> if (time.zone is ZoneOffset) {
                "$name$extra:${dateTime.withZone(ZoneOffset.UTC).format(time)}Z\r\n"
            } else {
                "$name;TZID=${time.zone.id}$extra:${dateTime.format(time)}\r\n"
            }
            else -> "$name$extra:${dateTime.withZone(ZoneOffset.UTC).format(Instant.from(time))}Z\r\n"
        }
    }

    fun writeWorkspace(series: List<ImportedCalendarSeries>): String {
        require(series.isNotEmpty()) { "No events to export" }
        val calendars = series.map { parse(writeSeries(it)) }
        val components = calendars.flatMap { it.getComponents<CalendarComponent>() }
        val retained = components.filterNot { it is VEvent }.distinctBy { it.toString() }
        require(retained.filter { it.name == "VTIMEZONE" }.groupBy { zone ->
            zone.getProperties<Property>().firstOrNull { it.name == "TZID" }?.value
        }.values.none { it.size > 1 }) { "Conflicting timezone definitions" }
        return serialize(calendars.first(), retained + components.filterIsInstance<VEvent>())
    }

    fun writeSeries(series: ImportedCalendarSeries): String {
        val master = parse(series.event.calendarData)
        val components = master.getComponents<CalendarComponent>() + series.overrides.flatMap {
            parse(it.calendarData).getComponents<CalendarComponent>().filterIsInstance<VEvent>()
        }
        return serialize(master, components)
    }

    internal fun editImportedText(row: CalendarEventEntity, title: String, description: String): CalendarEventEntity {
        val calendar = parse(row.calendarData)
        val master = calendar.getComponents<CalendarComponent>().filterIsInstance<VEvent>().single()
        master.setPropertyList(master.propertyList.replace(Summary(title)).replace(Description(description)))
        return row.copy(title = title, calendarData = calendar.toString())
    }

    private fun serialize(calendar: Calendar, components: List<CalendarComponent>): String =
        Calendar(calendar.propertyList, ComponentList(components)).toString()
}

internal fun VEvent.propertyValue(name: String): String? =
    getProperties<Property>().firstOrNull { it.name == name }?.value

internal fun Temporal.asInstant(zone: ZoneId): Instant = when (this) {
    is LocalDate -> atStartOfDay(zone).toInstant()
    is LocalDateTime -> atZone(zone).toInstant()
    else -> Instant.from(this)
}

internal fun VEvent.startDateOrNull(): Temporal? =
    getDateTimeStart<Temporal>()?.date
