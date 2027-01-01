package com.flux.data.model

data class ImportedCalendarSeries(
    val event: CalendarEventEntity,
    val overrides: List<CalendarEventOverrideEntity>,
)

