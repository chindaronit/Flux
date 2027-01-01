package com.flux.ui.screens.events

import com.flux.ui.common.readableWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Pending
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.flux.navigation.FluxNavigator
import com.flux.R
import com.flux.data.model.CalendarOccurrence
import com.flux.data.model.RecurrenceRule
import com.flux.data.model.WorkspaceModel
import com.flux.data.model.isActiveOn
import com.flux.data.model.isCompleted
import com.flux.navigation.NavRoutes
import com.flux.ui.common.EmptyData
import com.flux.ui.screens.journal.JournalCardHeader
import com.flux.ui.screens.journal.JournalPreview
import com.flux.ui.screens.journal.TimelineBody
import com.flux.ui.state.HabitState
import com.flux.ui.state.JournalState
import com.flux.ui.state.LabelState
import com.flux.ui.state.TodoState
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private data class CalendarEntry(
    val id: String,
    val workspaceId: String,
    val title: String,
    val instant: Instant,
    val completed: Boolean? = null
)

@Composable
internal fun OtherCalendarContent(
    content: CalendarContent,
    date: LocalDate,
    month: YearMonth,
    mode: String,
    workspaces: List<WorkspaceModel>,
    habits: HabitState,
    todos: TodoState,
    journals: JournalState,
    labels: LabelState,
    radius: Int,
    use24HourClock: Boolean,
    query: String,
    onDateChange: (LocalDate) -> Unit,
    onMonthChange: (YearMonth) -> Unit,
    navController: FluxNavigator
) {
    val zone = ZoneId.systemDefault()
    val publicIds = remember(workspaces) { workspaces.filterNot { it.isLocked }.map { it.workspaceId }.toSet() }
    val names = remember(workspaces) { workspaces.associate { it.workspaceId to it.title } }
    val days = remember(date, month, mode) {
        when (mode) {
            "MONTH" -> (1..month.lengthOfMonth()).map(month::atDay)
            "WEEK" -> {
                val first = date.minusDays((date.dayOfWeek.value % 7).toLong())
                (0L..6L).map(first::plusDays)
            }
            else -> listOf(date)
        }
    }
    val entries = remember(content, days, habits, todos, journals, publicIds, query, zone) {
        val items = mutableListOf<CalendarEntry>()
        when (content) {
            CalendarContent.HABITS -> for (habit in habits.allHabits) {
                if (habit.workspaceId !in publicIds || !habit.title.contains(query, true)) continue
                val start = Instant.ofEpochMilli(habit.startDateTime).atZone(zone)
                val end = habit.endDateTime.takeIf { it >= 0 }?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
                for (day in days) {
                    if (end != null && day > end) continue
                    if (!runCatching { habit.recurrence.isActiveOn(day, start.toLocalDate()) }.getOrDefault(false)) continue
                    val instance = habits.allInstances.firstOrNull { it.habitId == habit.id && it.instanceDate == day.toEpochDay() }
                    items += CalendarEntry(habit.id, habit.workspaceId, habit.title,
                        day.atTime(start.toLocalTime()).atZone(zone).toInstant(), instance?.isCompleted(habit) == true)
                }
            }
            CalendarContent.TODOS -> for (todo in todos.allLists) {
                if (todo.workspaceId !in publicIds || !todo.title.contains(query, true)) continue
                val start = Instant.ofEpochMilli(todo.startDateTime).atZone(zone)
                for (day in days) {
                    val instance = todos.allInstances.firstOrNull { it.todoId == todo.id && it.instanceDate == day.toEpochDay() }
                    val scheduled = when (todo.recurrence) {
                        RecurrenceRule.NONE -> day == start.toLocalDate()
                        else -> runCatching { todo.recurrence.isActiveOn(day, start.toLocalDate()) }.getOrDefault(false)
                    }
                    if (!scheduled) continue
                    items += CalendarEntry(todo.id, todo.workspaceId, todo.title,
                        day.atTime(start.toLocalTime()).atZone(zone).toInstant(),
                        if (todo.recurrence is RecurrenceRule.NONE) {
                            todo.items.all { it.isChecked }
                        } else {
                            val today = LocalDate.now(zone).toEpochDay()
                            val todayInstance = todos.allInstances.firstOrNull {
                                it.todoId == todo.id && it.instanceDate == today
                            }
                            todayInstance == null || todayInstance.items.all { it.isChecked }
                        })
                }
            }
            CalendarContent.JOURNALS -> for (journal in journals.data) {
                if (journal.workspaceId !in publicIds || !journal.text.contains(query, true)) continue
                val time = Instant.ofEpochMilli(journal.dateTime)
                if (time.atZone(zone).toLocalDate() in days) items += CalendarEntry(journal.journalId,
                    journal.workspaceId, journal.text, time)
            }
            CalendarContent.EVENTS -> Unit
        }
        items.sortedBy { it.instant }
    }
    val journalById = remember(journals.data) { journals.data.associateBy { it.journalId } }
    val entriesByKey = remember(entries) { entries.associateBy { it.workspaceId + ":" + it.id + ":" + it.instant } }
    fun open(entry: CalendarEntry) {
        val route = when (content) {
            CalendarContent.HABITS -> NavRoutes.HabitDetails.withArgs(entry.workspaceId, entry.id)
            CalendarContent.TODOS -> NavRoutes.TodoDetail.withArgs(entry.workspaceId, entry.id)
            CalendarContent.JOURNALS -> NavRoutes.EditJournal.withArgs(entry.workspaceId, entry.id, 0L)
            CalendarContent.EVENTS -> return
        }
        navController.navigate(route)
    }
    if (mode == "DAY" || mode == "WEEK") {
        val occurrences = entries.map { entry ->
            val key = entry.workspaceId + ":" + entry.id + ":" + entry.instant
            CalendarOccurrence(key, key, if (content == CalendarContent.JOURNALS)
                entry.title.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().take(80)
                else entry.title, "", entry.instant, entry.instant, false)
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().readableWidth(
                maxWidth = if (mode == "WEEK") 1380.dp else 960.dp,
                compactGutter = 12.dp
            ),
            contentPadding = PaddingValues(bottom = 112.dp)
        ) {
            item {
                EventTimeline(date, mode == "WEEK", emptyList(), "", use24HourClock, onDateChange,
                    { occurrence, _ -> entriesByKey[occurrence.eventId]?.let(::open) }, suppliedOccurrences = occurrences)
            }
        }
        return
    }
    val counts = remember(entries, zone) { entries.groupingBy { it.instant.atZone(zone).toLocalDate() }.eachCount() }
    val selected = entries.filter { it.instant.atZone(zone).toLocalDate() == date }
    CalendarContentLayout(splitMonth = mode == "MONTH", selectedDate = date, datePicker = {
        if (mode == "MONTH") {
            MonthlyViewCalendar(month, date.toEpochDay(), counts, onMonthChange,
                { onDateChange(LocalDate.ofEpochDay(it)) }, sundayFirst = true)
        } else {
            DailyViewCalendar(month, date.toEpochDay(),
                { onDateChange(LocalDate.ofEpochDay(it)) }, onMonthChange)
        }
    }) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (selected.isEmpty()) EmptyData()
                if (content == CalendarContent.JOURNALS) {
                    selected.forEachIndexed { index, entry ->
                        val journal = journalById[entry.id] ?: return@forEachIndexed
                        val stamp = entry.instant.atZone(zone).format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))
                        JournalCardHeader(stamp + " · " + names[entry.workspaceId].orEmpty())
                        Row(Modifier.height(IntrinsicSize.Min)) {
                            TimelineBody(isLast = index == selected.lastIndex)
                            JournalPreview(radius, journal.text,
                                labels.allLabels.filter { it.workspaceId == entry.workspaceId && it.labelId in journal.labels },
                                { open(entry) }, { open(entry) })
                        }
                    }
                } else {
                    selected.groupBy { it.workspaceId }.forEach { (workspaceId, workspaceEntries) ->
                        Text(names[workspaceId].orEmpty(), Modifier.padding(start = 8.dp, top = 8.dp),
                            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        workspaceEntries.forEach { entry ->
                            Card(
                                onClick = { open(entry) }, modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.large,
                                colors = CardDefaults.cardColors(containerColor = if (entry.completed == true)
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                    else MaterialTheme.colorScheme.surfaceContainerHigh)
                            ) {
                                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                                        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                                            Icon(if (content == CalendarContent.HABITS) Icons.Default.EventAvailable else Icons.Default.TaskAlt,
                                                null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
                                        }
                                    }
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(entry.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.AccessTime, null, Modifier.size(14.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text(entry.instant.atZone(zone).format(DateTimeFormatter.ofPattern(if (use24HourClock) "HH:mm" else "h:mm a")),
                                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    Icon(if (entry.completed == true) Icons.Default.CheckCircle else Icons.Outlined.Pending,
                                        contentDescription = stringResource(if (entry.completed == true) R.string.Status_Completed else R.string.Status_Pending),
                                        modifier = Modifier.size(20.dp),
                                        tint = if (entry.completed == true) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.outline)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
