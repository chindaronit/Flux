package com.flux.other.calendar

import com.flux.data.model.ImportedCalendarSeries

import com.flux.data.model.EventModel
import com.flux.data.model.RecurrenceRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class CalendarCompatibilityTest {
    @Test
    fun legacyMonthlyEventKeepsLastDayAndCompletionIdentity() {
        val legacy = EventModel(
            id = "legacy",
            title = "Monthly",
            recurrence = RecurrenceRule.Monthly,
            startDateTime = Instant.parse("2026-01-31T09:00:00Z").toEpochMilli(),
            workspaceId = "workspace",
        )
        val converter = LegacyCalendarEvent(ZoneOffset.UTC)
        val row = converter.convert(legacy)
        val occurrences = CalendarOccurrenceEngine.between(
            ImportedCalendarSeries(row, emptyList()),
            Instant.parse("2026-02-01T00:00:00Z"),
            Instant.parse("2026-04-01T00:00:00Z"),
            ZoneOffset.UTC
        )
        assertEquals("legacy", row.id)
        assertEquals("workspace", row.workspaceId)
        assertEquals(listOf("2026-02-28T09:00:00Z", "2026-03-31T09:00:00Z"),
            occurrences.map { it.start.toString() })
        assertEquals(
            converter.completionKey(legacy, LocalDate.parse("2026-02-28").toEpochDay()),
            occurrences.first().occurrenceKey
        )
    }

    @Test
    fun movedOccurrenceKeepsOriginalIdentityAndRoundTrips() {
        val input = """
            BEGIN:VCALENDAR
            VERSION:2.0
            PRODID:-//Flux//Fixture//EN
            BEGIN:VEVENT
            UID:example@flux.test
            DTSTAMP:20260101T000000Z
            DTSTART:20260101T090000Z
            DTEND:20260101T100000Z
            RRULE:FREQ=DAILY;COUNT=3
            EXDATE:20260102T090000Z
            SUMMARY:Meeting
            LOCATION:Room 2
            END:VEVENT
            BEGIN:VEVENT
            UID:example@flux.test
            DTSTAMP:20260101T000000Z
            RECURRENCE-ID:20260103T090000Z
            DTSTART:20260105T140000Z
            DTEND:20260105T150000Z
            SUMMARY:Moved meeting
            END:VEVENT
            END:VCALENDAR
        """.trimIndent().replace("\n", "\r\n") + "\r\n"
        val series = ICalendarCodec.readSeries(input, "workspace").single()
        val exported = ICalendarCodec.writeSeries(series)
        val parsed = ICalendarCodec.readSeries(exported, "workspace").single()
        val result = CalendarOccurrenceEngine.between(
            parsed,
            Instant.parse("2026-01-02T00:00:00Z"),
            Instant.parse("2026-01-06T00:00:00Z"),
            ZoneOffset.UTC
        ).single()
        assertEquals(Instant.parse("2026-01-05T14:00:00Z"), result.start)
        assertEquals(instantOccurrenceKey(Instant.parse("2026-01-03T09:00:00Z")), result.occurrenceKey)
        assertEquals("Moved meeting", result.title)
        assertTrue(exported.contains("LOCATION:Room 2"))
        assertTrue(exported.contains("EXDATE:20260102T090000Z"))
    }
}
