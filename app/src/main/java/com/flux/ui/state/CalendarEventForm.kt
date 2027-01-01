package com.flux.ui.state

import com.flux.R
import com.flux.data.model.CalendarOccurrence
import com.flux.data.model.ImportedCalendarSeries
import com.flux.other.calendar.ICalendarCodec
import com.flux.other.calendar.propertyValue
import com.flux.other.calendar.startDateOrNull

import java.time.OffsetDateTime
import net.fortuna.ical4j.model.Property
import net.fortuna.ical4j.model.component.CalendarComponent
import net.fortuna.ical4j.model.component.VEvent
import net.fortuna.ical4j.model.property.Description
import net.fortuna.ical4j.model.property.Summary
import net.fortuna.ical4j.model.property.Location
import java.net.URI
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.Temporal
import java.util.Locale
import java.util.UUID

internal class CalendarFormValidationException(val messageRes: Int) : IllegalArgumentException()

internal enum class EventEditScope { SERIES, OCCURRENCE, FOLLOWING }

internal enum class MonthlyPattern { DAY_OF_MONTH, LAST_DAY, ORDINAL_WEEKDAY, IMPORTED }

internal data class CalendarEventForm(
    val title: String,
    val description: String,
    val start: LocalDateTime,
    val end: LocalDateTime,
    val allDay: Boolean,
    val zone: String,
    val frequency: String,
    val interval: String = "1",
    val count: String = "",
    val until: LocalDate? = null,
    val weekdays: Set<String> = emptySet(),
    val reminders: List<Long> = emptyList(),
    val noEndTime: Boolean = false,
    val monthlyPattern: MonthlyPattern = MonthlyPattern.DAY_OF_MONTH,
    val monthDay: Int? = null,
    val monthOrdinal: Int? = null,
    val monthWeekday: String? = null,
    val location: String = "",
    val link: String = ""
)

internal class CalendarFormSession private constructor(
    private val document: String,
    private val target: VEvent,
    val initial: CalendarEventForm,
    val scope: EventEditScope,
    val canChooseScope: Boolean,
    val hasOtherAlarms: Boolean
) {
    fun build(form: CalendarEventForm): String {
        if (form.title.isBlank()) throw CalendarFormValidationException(R.string.event_validation_title)
        if (!form.noEndTime && if (form.allDay) form.end.toLocalDate() < form.start.toLocalDate() else form.end < form.start) {
            throw CalendarFormValidationException(R.string.event_validation_end)
        }
        val zone = if (form.zone.isEmpty()) null else ZoneId.of(form.zone)
        if (!form.allDay && zone != null) {
            if (zone.rules.getValidOffsets(form.start).isEmpty() ||
                (!form.noEndTime && zone.rules.getValidOffsets(form.end).isEmpty())) {
                throw CalendarFormValidationException(R.string.event_validation_timezone)
            }
        }
        val updates = linkedMapOf("SUMMARY" to Summary(form.title.trim()).toString().trimEnd(),
            "DESCRIPTION" to Description(form.description).toString().trimEnd())
        if (form.location != initial.location) {
            updates["LOCATION"] = form.location.trim().takeIf(String::isNotEmpty)
                ?.let { Location(it).toString().trimEnd() }.orEmpty()
        }
        if (form.link != initial.link) {
            val link = form.link.trim()
            updates["URL"] = if (link.isEmpty()) "" else {
                val uri = runCatching { URI(link) }.getOrNull()
                val normalized = if (uri?.isAbsolute == true) uri else runCatching { URI("https://$link") }.getOrNull()
                if (normalized == null || (normalized.scheme in listOf("http", "https") && normalized.host == null)) {
                    throw CalendarFormValidationException(R.string.event_validation_link)
                }
                "URL:${normalized.toASCIIString()}"
            }
        }
        val startChanged = form.start != initial.start || form.allDay != initial.allDay || form.zone != initial.zone
        val endChanged = form.noEndTime != initial.noEndTime || form.end != initial.end || form.allDay != initial.allDay || form.zone != initial.zone ||
            startChanged && (target.propertyValue(Property.DURATION) != null || !form.allDay && form.end == form.start)
        if (startChanged) updates["DTSTART"] = dateLine("DTSTART", form.start, form.allDay, zone)
        if (endChanged) {
            updates["DTEND"] = if (form.noEndTime || !form.allDay && form.end == form.start) "" else
                dateLine("DTEND", if (form.allDay) form.end.plusDays(1) else form.end, form.allDay, zone)
            updates["DURATION"] = ""
        }
        val monthChanged = form.monthlyPattern != initial.monthlyPattern || form.monthDay != initial.monthDay ||
            form.frequency == "MONTHLY" && form.monthlyPattern == MonthlyPattern.DAY_OF_MONTH &&
                form.monthDay == null && form.start.dayOfMonth != initial.start.dayOfMonth ||
            form.monthOrdinal != initial.monthOrdinal || form.monthWeekday != initial.monthWeekday
        if (scope == EventEditScope.SERIES &&
            (form.frequency != initial.frequency || form.interval != initial.interval ||
                form.count != initial.count || form.until != initial.until || form.weekdays != initial.weekdays ||
                monthChanged || startChanged && form.until != null)
        ) {
            updates["RRULE"] = if (form.frequency.isBlank()) "" else {
                val interval = form.interval.toIntOrNull()?.takeIf { it > 0 }
                    ?: throw CalendarFormValidationException(R.string.event_validation_interval)
                val rule = if (form.frequency == initial.frequency) ruleParts(target) else linkedMapOf()
                rule["FREQ"] = form.frequency
                if (interval > 1) rule["INTERVAL"] = interval.toString() else rule.remove("INTERVAL")
                rule.remove("COUNT")
                val previousUntil = rule.remove("UNTIL")
                if (form.count.isNotBlank()) {
                    val count = form.count.toIntOrNull()?.takeIf { it > 0 }
                        ?: throw CalendarFormValidationException(R.string.event_validation_count)
                    rule["COUNT"] = count.toString()
                } else if (form.until != null) {
                    if (form.until < form.start.toLocalDate()) throw CalendarFormValidationException(R.string.event_validation_until)
                    rule["UNTIL"] = when {
                        previousUntil != null && form.until == initial.until && form.zone == initial.zone && form.allDay == initial.allDay -> previousUntil
                        form.allDay -> date.format(form.until)
                        zone == null -> dateTime.format(form.until.atTime(23, 59, 59))
                        else -> utc.format(form.until.plusDays(1).atStartOfDay(zone).minusSeconds(1).toInstant())
                    }
                }
                if (form.frequency == "WEEKLY") {
                    if (form.weekdays.isEmpty()) rule.remove("BYDAY")
                    else rule["BYDAY"] = form.weekdays.joinToString(",")
                }
                if (form.frequency == "MONTHLY" && (monthChanged || form.frequency != initial.frequency)) {
                    rule.remove("BYDAY")
                    rule.remove("BYMONTHDAY")
                    rule.remove("BYSETPOS")
                    when (form.monthlyPattern) {
                        MonthlyPattern.DAY_OF_MONTH -> rule["BYMONTHDAY"] = (form.monthDay ?: form.start.dayOfMonth).toString()
                        MonthlyPattern.LAST_DAY -> rule["BYMONTHDAY"] = "-1"
                        MonthlyPattern.ORDINAL_WEEKDAY -> {
                            val ordinal = form.monthOrdinal ?: ((form.start.dayOfMonth - 1) / 7 + 1).let { if (it > 4) -1 else it }
                            val weekday = form.monthWeekday ?: form.start.dayOfWeek.name.take(2)
                            rule["BYDAY"] = "$ordinal$weekday"
                        }
                        MonthlyPattern.IMPORTED -> Unit
                    }
                }
                "RRULE:" + rule.entries.joinToString(";") { "${it.key}=${it.value}" }
            }
        }
        val original = target.toString()
        val components = unfold(original).lineSequence().filter { it.isNotEmpty() }.toList()
        val replaceAlarms = form.reminders != initial.reminders
        val output = mutableListOf<String>()
        var index = 0
        while (index < components.size) {
            val line = components[index++]
            if (line == "BEGIN:VALARM") {
                val alarm = mutableListOf(line)
                while (index < components.size) {
                    val next = components[index++]
                    alarm += next
                    if (next == "END:VALARM") break
                }
                if (!replaceAlarms || simpleReminder(alarm) == null) output += alarm
            } else if (line == "END:VEVENT") {
                output += updates.values.filter(String::isNotEmpty)
                if (replaceAlarms) for (minutes in form.reminders.distinct()) {
                    output += listOf("BEGIN:VALARM", "ACTION:DISPLAY",
                        "TRIGGER:${if (minutes == 0L) "PT0S" else "-PT${minutes}M"}",
                        Description(form.title.trim()).toString().trimEnd(), "END:VALARM")
                }
                output += line
            } else if (line.substringBefore(':').substringBefore(';') !in updates) {
                output += line
            }
        }
        // Reparse and serialize below the repository boundary so malformed input never reaches Room.
        val normalized = ICalendarCodec.parse(document).toString()
        require(original in normalized) { "Could not locate the event to update." }
        return normalized.replaceFirst(original, output.joinToString("\r\n", postfix = "\r\n"))
    }

    companion object {
        private val date = DateTimeFormatter.BASIC_ISO_DATE
        private val dateTime = DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss", Locale.ROOT)
        private val utc = DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss'Z'", Locale.ROOT).withZone(ZoneOffset.UTC)

        fun open(
            series: ImportedCalendarSeries?,
            occurrence: CalendarOccurrence?,
            scope: EventEditScope,
            start: Instant
        ): CalendarFormSession {
            val deviceZone = ZoneId.systemDefault()
            val initialStart = start.atZone(deviceZone).toLocalDateTime().withSecond(0).withNano(0)
            val document = when {
                series == null -> listOf("BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//Flux//Calendar//EN",
                    "BEGIN:VEVENT", "UID:${UUID.randomUUID()}@flux", "DTSTAMP:${utc.format(Instant.now())}",
                    dateLine("DTSTART", initialStart, false, deviceZone),
                    dateLine("DTEND", initialStart.plusHours(1), false, deviceZone),
                    "END:VEVENT", "END:VCALENDAR", "").joinToString("\r\n")
                scope == EventEditScope.SERIES -> ICalendarCodec.writeSeries(series)
                else -> ICalendarCodec.draftOverride(series, requireNotNull(occurrence), scope == EventEditScope.FOLLOWING)
            }
            val events = ICalendarCodec.parse(document).getComponents<CalendarComponent>().filterIsInstance<VEvent>()
            val master = events.first { it.propertyValue(Property.RECURRENCE_ID) == null }
            val target = if (scope == EventEditScope.SERIES) master else events.last()
            val temporal = requireNotNull(target.startDateOrNull())
            val allDay = temporal is LocalDate
            val zone = if (series == null) ZoneId.systemDefault().id else when (temporal) {
                is LocalDate, is LocalDateTime -> ""
                is ZonedDateTime -> temporal.zone.id
                is OffsetDateTime -> temporal.offset.id
                else -> "UTC"
            }
            val displayZone = zone.takeIf(String::isNotBlank)?.let(ZoneId::of) ?: ZoneId.systemDefault()
            fun local(value: Temporal) = when (value) {
                is LocalDate -> value.atStartOfDay()
                is LocalDateTime -> value
                else -> Instant.from(value).atZone(displayZone).toLocalDateTime()
            }
            val first = local(temporal)
            val last = target.getEndDate<Temporal>(true).orElse(null)?.date?.let(::local)
                ?.let { if (allDay) it.minusDays(1) else it } ?: first
            val rule = ruleParts(target)
            val until = rule["UNTIL"]?.let { value ->
                runCatching {
                    if (value.endsWith("Z")) Instant.from(utc.parse(value)).atZone(displayZone).toLocalDate()
                    else LocalDate.parse(value.take(8), date)
                }.getOrNull()
            }
            val monthDay = rule["BYMONTHDAY"]?.toIntOrNull()
            val ordinalDay = Regex("(-1|[1-4])(SU|MO|TU|WE|TH|FR|SA)").matchEntire(rule["BYDAY"].orEmpty())
            val monthPattern = when {
                rule["FREQ"] != "MONTHLY" -> MonthlyPattern.DAY_OF_MONTH
                rule["BYSETPOS"] != null -> MonthlyPattern.IMPORTED
                monthDay == -1 && rule["BYDAY"] == null -> MonthlyPattern.LAST_DAY
                ordinalDay != null && rule["BYMONTHDAY"] == null -> MonthlyPattern.ORDINAL_WEEKDAY
                rule["BYDAY"] == null && (rule["BYMONTHDAY"] == null || monthDay in 1..31) -> MonthlyPattern.DAY_OF_MONTH
                else -> MonthlyPattern.IMPORTED
            }
            val alarms = Regex("BEGIN:VALARM[\\s\\S]*?END:VALARM").findAll(unfold(target.toString()))
                .map { simpleReminder(it.value.lines()) }.toList()
            return CalendarFormSession(document, target, CalendarEventForm(
                target.propertyValue(Property.SUMMARY).orEmpty(), target.propertyValue(Property.DESCRIPTION).orEmpty(),
                first, maxOf(first, last), allDay, zone, rule["FREQ"].orEmpty(), rule["INTERVAL"] ?: "1",
                rule["COUNT"].orEmpty(), until,
                rule["BYDAY"].orEmpty().split(',').filter(String::isNotBlank).toSet(),
                alarms.filterNotNull(),
                noEndTime = target.propertyValue(Property.DTEND) == null && target.propertyValue(Property.DURATION) == null,
                monthlyPattern = monthPattern,
                monthDay = monthDay?.takeIf { it in 1..31 && it != first.dayOfMonth },
                monthOrdinal = ordinalDay?.groupValues?.get(1)?.toIntOrNull(),
                monthWeekday = ordinalDay?.groupValues?.get(2),
                location = target.propertyValue(Property.LOCATION).orEmpty(),
                link = target.propertyValue(Property.URL).orEmpty()
            ), scope, occurrence != null && (master.propertyValue(Property.RRULE) != null || master.propertyValue(Property.RDATE) != null),
                alarms.any { it == null })
        }

        private fun ruleParts(event: VEvent) = event.propertyValue(Property.RRULE).orEmpty().split(';')
            .mapNotNull { part -> part.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }
            .toMap(linkedMapOf())

        private fun unfold(value: String) = value.replace(Regex("\r?\n[ \t]"), "")
        private fun simpleReminder(lines: List<String>): Long? {
            if (lines.none { it == "ACTION:DISPLAY" } || lines.any {
                    it.startsWith("REPEAT") || it.startsWith("DURATION") || it.startsWith("TRIGGER;")
                }) return null
            val trigger = lines.firstOrNull { it.startsWith("TRIGGER:") }?.substringAfter(':') ?: return null
            val duration = runCatching { Duration.parse(trigger) }.getOrNull() ?: return null
            return if (duration.seconds <= 0 && duration.seconds % 60 == 0L && duration.nano == 0)
                -duration.toMinutes() else null
        }
        private fun dateLine(name: String, value: LocalDateTime, allDay: Boolean, zone: ZoneId?): String =
            when {
                allDay -> "$name;VALUE=DATE:${date.format(value.toLocalDate())}"
                zone == null -> "$name:${dateTime.format(value)}"
                zone is ZoneOffset || zone.id in setOf("UTC", "GMT", "UT") -> "$name:${utc.format(value.atZone(zone).toInstant())}"
                else -> "$name;TZID=${zone.id}:${dateTime.format(value)}"
            }
    }
}
