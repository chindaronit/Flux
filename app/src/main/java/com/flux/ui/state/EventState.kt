package com.flux.ui.state

import com.flux.data.model.ImportedCalendarSeries
import com.flux.data.model.EventCompletionEntity
import com.flux.data.model.EventInstanceModel
import com.flux.data.model.EventModel
import java.time.LocalDate
import java.time.YearMonth

data class EventState(
    val isDatedEventLoading: Boolean = true,
    val isAllEventsLoading: Boolean = true,
    val selectedYearMonth: YearMonth = YearMonth.now(),
    val selectedDate: Long = LocalDate.now().toEpochDay(),
    val allEvent: List<EventModel> = emptyList(),
    val calendarSeries: List<ImportedCalendarSeries> = emptyList(),
    val calendarCompletions: Set<EventCompletionEntity> = emptySet(),
    val allEventInstances: List<EventInstanceModel> = emptyList()
)
