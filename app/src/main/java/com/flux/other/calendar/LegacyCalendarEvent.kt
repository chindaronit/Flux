package com.flux.other.calendar

import com.flux.data.model.CalendarEventEntity

import com.flux.data.model.EventModel
import com.flux.data.model.RecurrenceRule
import net.fortuna.ical4j.model.TimeZoneRegistryFactory
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

internal class LegacyCalendarEvent(private val zone: ZoneId) {
    private val timeZone by lazy {
        if (zone.rules.isFixedOffset) null
        else TimeZoneRegistryFactory.getInstance().createRegistry().getTimeZone(zone.id)
    }

    fun convert(event: EventModel, uid: String = legacyUid(event.id)): CalendarEventEntity {
        val original = Instant.ofEpochMilli(event.startDateTime).atZone(zone)
        val weekly = event.recurrence as? RecurrenceRule.Weekly
        val start = if (weekly == null) original else (0L..6L)
            .map(original::plusDays).firstOrNull { it.dayOfWeek.ordinal in weekly.daysOfWeek } ?: original
        val rule = recurrence(event.recurrence, original.dayOfMonth)
        val active = when (val recurrence = event.recurrence) {
            RecurrenceRule.NONE -> false
            is RecurrenceRule.Weekly -> rule != null
            is RecurrenceRule.Custom -> recurrence.everyXDays > 0
            else -> true
        } && (rule == null || event.endDateTime == -1L || start.toInstant().toEpochMilli() <= event.endDateTime)

        val calendar = buildString {
            line("BEGIN:VCALENDAR")
            line("VERSION:2.0")
            line("PRODID:-//Flux//Calendar//EN")
            if (rule != null) timeZone?.vTimeZone?.let { append(it.toString()) }
            line("BEGIN:VEVENT")
            line("UID:" + escape(uid))
            line("DTSTAMP:" + utc.format(original.toInstant()))
            line(dateProperty("DTSTART", start, rule != null))
            line("SUMMARY:" + escape(event.title))
            if (event.description.isNotEmpty()) line("DESCRIPTION:" + escape(event.description))
            if (!active) line("STATUS:CANCELLED")
            if (rule != null && active) {
                val until = if (event.endDateTime == -1L) "" else
                    ";UNTIL=" + utc.format(Instant.ofEpochMilli(event.endDateTime))
                line("RRULE:" + rule + until)
            } else if (event.recurrence == RecurrenceRule.Once && event.endDateTime > event.startDateTime) {
                line(dateProperty("DTEND", Instant.ofEpochMilli(event.endDateTime).atZone(zone), false))
            }
            if (active) {
                val seconds = event.notificationOffset / 1000
                val sign = if (seconds > 0) "-" else ""
                line("BEGIN:VALARM")
                line("ACTION:DISPLAY")
                line("DESCRIPTION:" + escape(event.title.ifBlank { "Reminder" }))
                line("TRIGGER:" + sign + "PT" + kotlin.math.abs(seconds) + "S")
                line("END:VALARM")
            }
            line("END:VEVENT")
            line("END:VCALENDAR")
        }
        return CalendarEventEntity(event.id, event.workspaceId, uid, event.title, calendar)
    }

    fun completionKey(event: EventModel, epochDay: Long): String? {
        val date = runCatching { LocalDate.ofEpochDay(epochDay) }.getOrNull() ?: return null
        val start = Instant.ofEpochMilli(event.startDateTime).atZone(zone)
        if (date < start.toLocalDate()) return null
        val occurrence = if (date == start.toLocalDate()) start else date.atTime(start.toLocalTime()).atZone(zone)
        if (event.endDateTime != -1L && occurrence.toInstant().toEpochMilli() > event.endDateTime) return null
        val matches = when (val rule = event.recurrence) {
            RecurrenceRule.NONE -> false
            RecurrenceRule.Once -> date == start.toLocalDate()
            is RecurrenceRule.Weekly -> date.dayOfWeek.ordinal in rule.daysOfWeek
            RecurrenceRule.Monthly -> date.dayOfMonth == minOf(start.dayOfMonth, date.lengthOfMonth())
            RecurrenceRule.Yearly -> date.month == start.month && date.dayOfMonth == start.dayOfMonth
            is RecurrenceRule.Custom -> rule.everyXDays > 0 &&
                (epochDay - start.toLocalDate().toEpochDay()) % rule.everyXDays == 0L
        }
        return if (matches) instantOccurrenceKey(occurrence.toInstant()) else null
    }

    private fun dateProperty(name: String, time: ZonedDateTime, recurring: Boolean): String {
        val calendarZone = if (recurring) timeZone else null
        return if (calendarZone == null) "$name:" + utc.format(time.toInstant())
        else "$name;TZID=" + calendarZone.id + ":" + local.format(time)
    }

    private fun recurrence(rule: RecurrenceRule, day: Int): String? = when (rule) {
        RecurrenceRule.Once, RecurrenceRule.NONE -> null
        is RecurrenceRule.Custom -> rule.everyXDays.takeIf { it > 0 }?.let { "FREQ=DAILY;INTERVAL=$it" }
        is RecurrenceRule.Weekly -> rule.daysOfWeek.distinct().sorted().mapNotNull(weekdays::getOrNull)
            .takeIf { it.isNotEmpty() }?.joinToString(",", prefix = "FREQ=WEEKLY;BYDAY=")
        RecurrenceRule.Monthly -> when {
            day <= 28 -> "FREQ=MONTHLY"
            day == 31 -> "FREQ=MONTHLY;BYMONTHDAY=-1"
            else -> "FREQ=MONTHLY;BYMONTHDAY=" + (28..day).joinToString(",") + ";BYSETPOS=-1"
        }
        RecurrenceRule.Yearly -> "FREQ=YEARLY"
    }

    private fun StringBuilder.line(value: String) {
        var bytes = 0
        val points = value.codePoints().iterator()
        while (points.hasNext()) {
            val character = String(Character.toChars(points.nextInt()))
            val size = character.toByteArray(Charsets.UTF_8).size
            if (bytes + size > 75) {
                append("\r\n ")
                bytes = 1
            }
            append(character)
            bytes += size
        }
        append("\r\n")
    }

    private fun escape(value: String): String = value
        .replace("\\", "\\\\").replace("\r\n", "\n").replace("\r", "\n").replace("\n", "\\n")
        .replace(";", "\\;").replace(",", "\\,")

    companion object {
        private val local = DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss", Locale.ROOT)
        private val utc = DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss'Z'", Locale.ROOT).withZone(ZoneOffset.UTC)
        private val weekdays = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")

        internal fun legacyUid(id: String): String =
            if (runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false) || id.isBlank()) {
                "$id@flux"
            } else id
    }
}

internal fun instantOccurrenceKey(instant: Instant): String = "T:" + instant.epochSecond
