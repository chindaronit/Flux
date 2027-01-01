package com.flux.other.calendar

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class CalendarDisplayAlarmTest {
    @Test
    fun choosesRepeatedEndRelativeDisplayAlarmOverEmailAlarm() {
        val input = """
            BEGIN:VCALENDAR
            VERSION:2.0
            PRODID:-//Flux//Fixture//EN
            BEGIN:VEVENT
            UID:meeting@fixture
            DTSTAMP:20260101T000000Z
            DTSTART:20260102T100000Z
            DTEND:20260102T110000Z
            SUMMARY:Meeting
            BEGIN:VALARM
            ACTION:DISPLAY
            TRIGGER;RELATED=END:-PT20M
            DESCRIPTION:Meeting ends soon
            REPEAT:2
            DURATION:PT5M
            END:VALARM
            BEGIN:VALARM
            ACTION:EMAIL
            TRIGGER:-PT30M
            DESCRIPTION:Email alarm
            SUMMARY:Email alarm
            ATTENDEE:mailto:fixture@example.org
            END:VALARM
            END:VEVENT
            END:VCALENDAR
        """.trimIndent().replace("\n", "\r\n") + "\r\n"
        val series = ICalendarCodec.readSeries(input, "workspace").single()
        val candidate = CalendarDisplayAlarmEngine.next(
            series,
            Instant.parse("2026-01-02T10:42:00Z"),
            Instant.parse("2026-01-02T11:00:00Z"),
            ZoneOffset.UTC,
        )
        assertEquals(Instant.parse("2026-01-02T10:45:00Z"), candidate?.trigger)
        assertEquals("Meeting ends soon", candidate?.description)
        assertEquals(instantOccurrenceKey(Instant.parse("2026-01-02T10:00:00Z")), candidate?.occurrenceKey)
    }
}
