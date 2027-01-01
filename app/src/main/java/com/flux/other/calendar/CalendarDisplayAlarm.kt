package com.flux.other.calendar

import com.flux.data.model.CalendarDisplayAlarm
import com.flux.data.model.ImportedCalendarSeries

import net.fortuna.ical4j.model.Component
import net.fortuna.ical4j.model.Property
import net.fortuna.ical4j.model.component.CalendarComponent
import net.fortuna.ical4j.model.component.VEvent
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class CalendarReminderCandidate(
    val occurrenceKey: String,
    val occurrenceStart: Instant,
    val title: String,
    val description: String,
    val trigger: Instant,
)

internal object CalendarDisplayAlarmEngine {
    fun next(
        series: ImportedCalendarSeries,
        after: Instant,
        before: Instant,
        zone: ZoneId
    ): CalendarReminderCandidate? {
        val events = listOf(series.event.calendarData) + series.overrides.map { it.calendarData }
        val parsed = events.map { text ->
            ICalendarCodec.parse(text).getComponents<CalendarComponent>().asSequence().filterIsInstance<VEvent>().single()
        }.filterNot { it.propertyValue(Property.STATUS) == "CANCELLED" }
        val rules = parsed.flatMap(VEvent::displayAlarms).distinct()
        val relative = rules.filter { it.relative != null }
        val exact = parsed.flatMap { event ->
            val start = event.startDateOrNull() ?: return@flatMap emptyList()
            val instant = start.asInstant(zone)
            val original = (event.getProperties<Property>().firstOrNull { it.name == Property.RECURRENCE_ID }
                as? net.fortuna.ical4j.model.property.DateProperty<*>)?.date ?: start
            val key = when (original) {
                is LocalDate -> "D:$original"
                is LocalDateTime -> "L:$original"
                else -> instantOccurrenceKey(original.asInstant(zone))
            }
            event.displayAlarms().mapNotNull { alarm ->
                val base = alarm.absolute ?: return@mapNotNull null
                val trigger = alarm.nextAfter(after, base)?.takeIf { it < before } ?: return@mapNotNull null
                CalendarReminderCandidate(key, instant, event.propertyValue(Property.SUMMARY) ?: series.event.title,
                    alarm.description, trigger)
            }
        }
        val earliestAbsolute = exact.minByOrNull { it.trigger }
        if (relative.isEmpty()) return earliestAbsolute

        val maxLead = relative.maxOf { requireNotNull(it.relative).negated() }.coerceAtLeast(Duration.ZERO)
        val maxDelay = relative.maxOf {
            requireNotNull(it.relative) + it.interval.multipliedBy(it.repeat.toLong())
        }.coerceAtLeast(Duration.ZERO)
        // Engine includes occurrences overlapping the window, including end-relative alarms.
        val from = after.minus(maxDelay).minusSeconds(1)
        val until = before.plus(maxLead)
        val occurrences = CalendarOccurrenceEngine.between(series, from, until, zone)
        val earliestRelative = occurrences.asSequence().flatMap { occurrence ->
            occurrence.displayAlarms.asSequence().mapNotNull { alarm ->
                val offset = alarm.relative ?: return@mapNotNull null
                val anchor = if (alarm.relatedToEnd) occurrence.end else occurrence.start
                val trigger = alarm.nextAfter(after, anchor.plus(offset))?.takeIf { it < before }
                    ?: return@mapNotNull null
                CalendarReminderCandidate(occurrence.occurrenceKey, occurrence.start, occurrence.title,
                    alarm.description.ifEmpty { occurrence.description }, trigger)
            }
        }.minByOrNull { it.trigger }

        return listOfNotNull(earliestAbsolute, earliestRelative).minByOrNull { it.trigger }
    }
}

internal fun VEvent.displayAlarms(): List<CalendarDisplayAlarm> =
    componentList.all.filter { it.name == Component.VALARM }.mapNotNull { alarm ->
        val properties = alarm.getProperties<Property>()
        fun value(name: String) = properties.firstOrNull { it.name == name }?.value

        if (value(Property.ACTION) != "DISPLAY") return@mapNotNull null
        val trigger = properties.firstOrNull { it.name == Property.TRIGGER } ?: return@mapNotNull null
        val absolute = runCatching { LocalDateTime.parse(trigger.value, utcTrigger).toInstant(ZoneOffset.UTC) }.getOrNull()
        val relative = if (absolute == null) parseDuration(trigger.value) ?: return@mapNotNull null else null
        val interval = value(Property.DURATION)?.let(::parseDuration)?.takeIf { !it.isNegative } ?: Duration.ZERO
        CalendarDisplayAlarm(
            relative = relative,
            absolute = absolute,
            relatedToEnd = trigger.toString().substringBefore(':').split(';')
                .any { it.equals("RELATED=END", ignoreCase = true) },
            description = value(Property.DESCRIPTION).orEmpty(),
            repeat = value(Property.REPEAT)?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
            interval = interval
        )
    }

private val utcTrigger = DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss'Z'", Locale.ROOT)
private val weeks = Regex("([+-]?)P(\\d+)W", RegexOption.IGNORE_CASE)
private fun parseDuration(value: String): Duration? = runCatching {
    val week = weeks.matchEntire(value)
    if (week == null) Duration.parse(value)
    else Duration.ofDays(week.groupValues[2].toLong() * if (week.groupValues[1] == "-") -7 else 7)
}.getOrNull()
