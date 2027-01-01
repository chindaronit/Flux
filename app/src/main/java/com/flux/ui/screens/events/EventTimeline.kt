package com.flux.ui.screens.events

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import java.time.format.TextStyle as DateTextStyle
import com.flux.navigation.Loader
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBackIos
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import com.flux.ui.common.DatePickerModal
import java.time.ZoneOffset
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.flux.R
import com.flux.data.model.CalendarOccurrence
import com.flux.other.calendar.CalendarOccurrenceEngine
import com.flux.data.model.ImportedCalendarSeries
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val hourHeight = 54.dp
private const val MINUTES_PER_DAY = 24 * 60

internal data class TimelineResult(
    val occurrences: List<CalendarOccurrence> = emptyList(),
    val failed: Boolean = false,
    val isLoading: Boolean = false
)

@Composable
internal fun EventTimeline(
    selected: LocalDate,
    week: Boolean,
    series: List<ImportedCalendarSeries>,
    query: String,
    use24HourClock: Boolean,
    onDateChange: (LocalDate) -> Unit,
    onOpen: (CalendarOccurrence, LocalDate) -> Unit,
    suppliedOccurrences: List<CalendarOccurrence>? = null
) {
    val zone = ZoneId.systemDefault()
    val first = if (week) selected.minusDays((selected.dayOfWeek.value % 7).toLong()) else selected
    val length = if (week) 7 else 1
    val days = (0L until length.toLong()).map(first::plusDays)
    val result = if (suppliedOccurrences == null) calendarOccurrences(series, first, first.plusDays(length.toLong()), zone)
        else TimelineResult(suppliedOccurrences)
    val matching = result.occurrences.filter { it.title.contains(query, ignoreCase = true) }
    val dayFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    val clockFormat = DateTimeFormatter.ofPattern(if (use24HourClock) "HH:mm" else "h a")
    val eventTimeFormat = DateTimeFormatter.ofPattern(if (use24HourClock) "HH:mm" else "h:mm a")

    var chooseDate by remember { mutableStateOf(false) }
    if (chooseDate) {
        DatePickerModal(
            initialSelectedDateMillis = selected.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            onDateSelected = { millis ->
                millis?.let { onDateChange(Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).toLocalDate()) }
            },
            onDismiss = { chooseDate = false }
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onDateChange(selected.minusDays(length.toLong())) },
                colors = IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Icon(Icons.AutoMirrored.Default.ArrowBackIos, stringResource(R.string.calendar_previous), Modifier.size(18.dp))
            }
            Surface(onClick = { chooseDate = true }, shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CalendarToday, null, Modifier.size(18.dp))
                    Text(
                        if (week) "${first.format(dayFormat)} – ${first.plusDays(6).format(dayFormat)}"
                        else selected.format(dayFormat),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1
                    )
                    Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(18.dp))
                }
            }
            IconButton(onClick = { onDateChange(selected.plusDays(length.toLong())) },
                colors = IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Icon(Icons.AutoMirrored.Default.ArrowForwardIos, stringResource(R.string.calendar_next), Modifier.size(18.dp))
            }
        }
        if (result.isLoading) {
            Loader(Modifier.fillMaxWidth().height(96.dp))
        } else if (week) {
            WeekTimeline(days, selected, zone, matching, clockFormat, eventTimeFormat, onDateChange, onOpen)

        } else {
            TimelineDay(first, zone, matching, dayFormat, clockFormat, eventTimeFormat, Modifier.fillMaxWidth(), false, onOpen)
        }
    }
}

@Composable
private fun WeekTimeline(
    days: List<LocalDate>,
    selected: LocalDate,
    zone: ZoneId,
    occurrences: List<CalendarOccurrence>,
    clockFormat: DateTimeFormatter,
    eventTimeFormat: DateTimeFormatter,
    onDateChange: (LocalDate) -> Unit,
    onOpen: (CalendarOccurrence, LocalDate) -> Unit
) {
    val headerHeight = 66.dp
    val allDayRows = days.associateWith { date ->
        occurrences.filter { it.allDay && it.overlaps(date, zone) }
    }
    val allDayCount = allDayRows.values.maxOfOrNull { it.size } ?: 0
    val allDayHeight = if (allDayCount == 0) 0.dp else 30.dp * allDayCount + 8.dp
    val horizontalState = rememberScrollState()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val timeRailWidth = 48.dp
        val minimumDayWidth = if (maxWidth >= 620.dp) 88.dp else 108.dp
        val dayWidth = ((maxWidth - timeRailWidth) / days.size).coerceAtLeast(minimumDayWidth)
        Row(Modifier.fillMaxWidth()) {
            Column(Modifier.width(timeRailWidth)) {
                Spacer(Modifier.height(headerHeight + allDayHeight))
                repeat(24) { hour ->
                    Text(LocalTime.of(hour, 0).format(clockFormat), Modifier.height(hourHeight),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Column(Modifier.weight(1f).horizontalScroll(horizontalState)) {
                Row {
                    days.forEach { date ->
                        val isSelected = date == selected
                        val isToday = date == LocalDate.now(zone)
                        Column(
                            Modifier.width(dayWidth).height(headerHeight).clickable { onDateChange(date) },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                date.dayOfWeek.getDisplayName(DateTextStyle.SHORT, LocalConfiguration.current.locales[0]),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Box(
                                Modifier.size(32.dp).clip(CircleShape).background(
                                    if (isSelected) MaterialTheme.colorScheme.primary
                                    else if (isToday) MaterialTheme.colorScheme.primaryContainer
                                    else Color.Transparent
                                ), contentAlignment = Alignment.Center
                            ) {
                                Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.titleSmall,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                                    else if (isToday) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
                if (allDayCount > 0) {
                    Row(Modifier.height(allDayHeight)) {
                        days.forEach { date ->
                            Column(Modifier.width(dayWidth).padding(horizontal = 2.dp)) {
                                allDayRows.getValue(date).forEach { event ->
                                    Text(event.title,
                                        modifier = Modifier.fillMaxWidth().height(28.dp).padding(bottom = 2.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(MaterialTheme.colorScheme.secondaryContainer)
                                            .clickable { onOpen(event, date) }.padding(horizontal = 5.dp, vertical = 4.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
                Row {
                    days.forEach { date ->
                        val dayStart = date.atStartOfDay(zone).toInstant()
                        val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant()
                        val spans = assignLanes(occurrences.filter { !it.allDay && it.overlaps(date, zone) }.map { event ->
                            val from = minute(event.start, dayStart, dayEnd, zone)
                            val displayStart = if (event.start == event.end) from.coerceAtMost(MINUTES_PER_DAY - 45) else from
                            val until = maxOf(displayStart + 45, minute(event.end, dayStart, dayEnd, zone))
                                .coerceAtMost(MINUTES_PER_DAY)
                            TimelineSpan(event, displayStart, until)
                        })
                        BoxWithConstraints(Modifier.width(dayWidth).height(hourHeight * 24)) {
                            Column {
                                repeat(24) {
                                    Box(Modifier.fillMaxWidth().height(hourHeight)) {
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                                    }
                                }
                            }
                            val laneCount = maxOf(1, (spans.maxOfOrNull { it.lane } ?: 0) + 1)
                            val laneWidth = maxWidth / laneCount
                            spans.forEach { span ->
                                Row(
                                    Modifier.offset(x = laneWidth * span.lane, y = hourHeight * (span.start / 60f))
                                        .width(laneWidth).height(hourHeight * ((span.end - span.start) / 60f))
                                        .padding(end = 2.dp, bottom = 2.dp).clip(RoundedCornerShape(6.dp))
                                        .background(MaterialTheme.colorScheme.primaryContainer)
                                        .clickable { onOpen(span.occurrence, date) }
                                ) {
                                    Box(Modifier.width(3.dp).height(hourHeight * ((span.end - span.start) / 60f))
                                        .background(MaterialTheme.colorScheme.primary))
                                    Column(Modifier.weight(1f).padding(horizontal = 4.dp, vertical = 2.dp)) {
                                        Text(span.occurrence.title, style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        if (span.end - span.start >= 60 && laneCount == 1) {
                                            Text(span.occurrence.start.atZone(zone).format(eventTimeFormat),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
                                                maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineDay(
    date: LocalDate,
    zone: ZoneId,
    occurrences: List<CalendarOccurrence>,
    dayFormat: DateTimeFormatter,
    clockFormat: DateTimeFormatter,
    eventTimeFormat: DateTimeFormatter,
    modifier: Modifier,
    week: Boolean,
    onOpen: (CalendarOccurrence, LocalDate) -> Unit
) {
    val start = date.atStartOfDay(zone).toInstant()
    val end = date.plusDays(1).atStartOfDay(zone).toInstant()
    val today = occurrences.filter {
        it.start < end && (it.end > start || (it.end == it.start && it.start >= start))
    }
    val spans = assignLanes(today.filterNot { it.allDay }.map { occurrence ->
        val startMinute = minute(occurrence.start, start, end, zone)
        val displayStart = if (occurrence.start == occurrence.end) startMinute.coerceAtMost(MINUTES_PER_DAY - 45) else startMinute
        val endMinute = maxOf(displayStart + 45, minute(occurrence.end, start, end, zone))
            .coerceAtMost(MINUTES_PER_DAY)
        TimelineSpan(occurrence, displayStart, endMinute)
    })
    Column(modifier.padding(horizontal = 4.dp)) {
        if (week) Text(date.format(dayFormat), style = MaterialTheme.typography.titleSmall)
        today.filter { it.allDay }.forEach { occurrence ->
            Text(
                text = occurrence.title,
                modifier = Modifier.fillMaxWidth().clickable { onOpen(occurrence, date) }.padding(4.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Row {
            Column(Modifier.width(47.dp)) {
                repeat(24) { hour ->
                    Text(LocalTime.of(hour, 0).format(clockFormat), Modifier.height(hourHeight),
                        style = MaterialTheme.typography.labelSmall)
                }
            }
            BoxWithConstraints(Modifier.weight(1f).height(hourHeight * 24)) {
                Column {
                    repeat(24) {
                        Box(Modifier.height(hourHeight).fillMaxWidth()) { HorizontalDivider() }
                    }
                }
                val lanes = maxOf(1, (spans.maxOfOrNull { it.lane } ?: 0) + 1)
                val laneWidth = maxWidth / lanes
                for (span in spans) {
                    val occurrence = span.occurrence
                    Row(
                        modifier = Modifier
                            .offset(x = laneWidth * span.lane, y = hourHeight * (span.start / 60f))
                            .width(laneWidth)
                            .height(hourHeight * ((span.end - span.start) / 60f))
                            .padding(end = 2.dp, bottom = 2.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .clickable { onOpen(occurrence, date) }
                    ) {
                        Box(Modifier.width(4.dp).height(hourHeight * ((span.end - span.start) / 60f))
                            .background(MaterialTheme.colorScheme.primary))
                        Column(Modifier.weight(1f).padding(horizontal = 6.dp, vertical = 3.dp)) {
                            Text(occurrence.title, color = MaterialTheme.colorScheme.onPrimaryContainer,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (span.end - span.start >= 45) {
                                Text(
                                    if (occurrence.start == occurrence.end) occurrence.start.atZone(zone).format(eventTimeFormat)
                                    else "${occurrence.start.atZone(zone).format(eventTimeFormat)} – ${occurrence.end.atZone(zone).format(eventTimeFormat)}",
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
                                    style = MaterialTheme.typography.labelSmall, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun calendarOccurrences(
    series: List<ImportedCalendarSeries>,
    first: LocalDate,
    end: LocalDate,
    zone: ZoneId
): TimelineResult {
    val result by produceState(TimelineResult(isLoading = true), first, end, series, zone) {
        value = TimelineResult(isLoading = true)
        value = withContext(Dispatchers.Default) {
            val from = first.atStartOfDay(zone).toInstant()
            val until = end.atStartOfDay(zone).toInstant()
            val events = mutableListOf<CalendarOccurrence>()
            var failed = false
            for (item in series) {
                try {
                    events += CalendarOccurrenceEngine.between(item, from, until, zone)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    failed = true
                }
            }
            TimelineResult(events, failed)
        }
    }
    return result
}

private data class TimelineSpan(
    val occurrence: CalendarOccurrence,
    val start: Int,
    val end: Int,
    val lane: Int = 0
)

internal fun CalendarOccurrence.overlaps(date: LocalDate, zone: ZoneId): Boolean {
    val from = date.atStartOfDay(zone).toInstant()
    val until = date.plusDays(1).atStartOfDay(zone).toInstant()
    return start < until && (end > from || (start == end && start >= from))
}

private fun minute(time: Instant, start: Instant, end: Instant, zone: ZoneId): Int = when {
    time <= start -> 0
    time >= end -> MINUTES_PER_DAY
    else -> time.atZone(zone).toLocalTime().toSecondOfDay() / 60
}

private fun assignLanes(spans: List<TimelineSpan>): List<TimelineSpan> {
    val ends = mutableListOf<Int>()
    return spans.sortedBy { it.start }.map { span ->
        val lane = ends.indexOfFirst { it <= span.start }
        if (lane == -1) {
            ends.add(span.end)
            span.copy(lane = ends.lastIndex)
        } else {
            ends[lane] = span.end
            span.copy(lane = lane)
        }
    }
}
