package com.flux.other.calendar

import com.flux.data.model.RecurrenceRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class ReminderOccurrenceTest {
    private val start = Instant.parse("2026-07-01T10:00:00Z").toEpochMilli()
    private val now = Instant.parse("2026-07-01T09:45:00Z").toEpochMilli()
    private val leadTime = 30 * 60 * 1000L

    @Test
    fun oneOffWithExpiredLeadTimeHasNoNextReminder() {
        assertNull(getNextOccurrence(RecurrenceRule.Once, start, now + leadTime))
    }

    @Test
    fun expiredLeadTimeKeepsNextReminderAnchoredToOriginalSeries() {
        val next = getNextOccurrence(RecurrenceRule.Custom(everyXDays = 2), start, now + leadTime)
        assertEquals(Instant.parse("2026-07-03T10:00:00Z").toEpochMilli(), next)
    }
}
