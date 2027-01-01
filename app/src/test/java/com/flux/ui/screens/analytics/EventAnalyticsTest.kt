package com.flux.ui.screens.analytics

import com.flux.data.model.EventCompletionEntity
import com.flux.data.model.EventInstanceModel
import com.flux.data.model.EventModel
import com.flux.data.model.RecurrenceRule
import com.flux.other.calendar.ICalendarCodec
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class EventAnalyticsTest {
    private val now = Instant.parse("2026-12-23T11:30:00Z")
    private val zone = ZoneOffset.UTC

    @Test
    fun calendarOccurrencesAndLegacyEventsAreCountedWithoutDuplicates() {
        val series = ICalendarCodec.readSeries(
            """
            BEGIN:VCALENDAR
            VERSION:2.0
            PRODID:-//Flux//Fixture//EN
            BEGIN:VEVENT
            UID:analytics@flux.test
            DTSTAMP:20261201T000000Z
            DTSTART:20261223T100000Z
            DTEND:20261223T103000Z
            RRULE:FREQ=HOURLY;COUNT=4
            EXDATE:20261223T130000Z
            SUMMARY:Calendar event
            END:VEVENT
            BEGIN:VEVENT
            UID:analytics@flux.test
            DTSTAMP:20261201T000000Z
            RECURRENCE-ID:20261223T110000Z
            DTSTART:20261223T140000Z
            DTEND:20261223T143000Z
            SUMMARY:Moved event
            END:VEVENT
            END:VCALENDAR
            """.trimIndent().replace("\n", "\r\n") + "\r\n",
            "workspace",
        ).single()

        val legacyShadow = EventModel(
            id = series.event.id,
            workspaceId = "workspace",
            recurrence = RecurrenceRule.Once,
            startDateTime = Instant.parse("2026-12-23T10:00:00Z").toEpochMilli()
        )
        val legacyOnly = EventModel(
            id = "legacy",
            workspaceId = "workspace",
            recurrence = RecurrenceRule.Once,
            startDateTime = Instant.parse("2026-12-22T10:00:00Z").toEpochMilli()
        )
        val day = LocalDate.parse("2026-12-23").toEpochDay()
        val legacyInstances = listOf(EventInstanceModel(series.event.id, "workspace", day))
        val completedKey = "T:" + Instant.parse("2026-12-23T10:00:00Z").epochSecond

        val stats = calculateWeeklyStats(
            events = listOf(legacyShadow, legacyOnly),
            instances = legacyInstances,
            series = listOf(series),
            completions = setOf(EventCompletionEntity(series.event.id, completedKey)),
            now = now,
            zone = zone
        )

        // 10:00 completed, 12:00 and the moved 14:00 upcoming, legacy Tuesday missed.
        assertEquals(WeeklyEventStats(upcoming = 2, current = 0, completed = 1, failed = 1), stats)
    }

    @Test
    fun legacyCompletionIsCountedWhenThereIsNoCalendarSeries() {
        val event = EventModel(
            id = "old",
            workspaceId = "workspace",
            recurrence = RecurrenceRule.Once,
            startDateTime = Instant.parse("2026-12-22T10:00:00Z").toEpochMilli()
        )
        val instance = EventInstanceModel("old", "workspace", LocalDate.parse("2026-12-22").toEpochDay())

        assertEquals(
            WeeklyEventStats(upcoming = 0, current = 0, completed = 1, failed = 0),
            calculateWeeklyStats(listOf(event), listOf(instance), emptyList(), emptySet(), now, zone)
        )
    }
}
