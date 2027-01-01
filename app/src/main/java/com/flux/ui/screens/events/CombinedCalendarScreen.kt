package com.flux.ui.screens.events

import com.flux.ui.common.readableWidth
import com.flux.ui.viewModel.ViewModels
import com.flux.ui.state.collectScopedStates
import com.flux.ui.state.States
import com.flux.navigation.Loader
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.flux.navigation.FluxNavigator
import com.flux.R
import com.flux.data.model.EventCompletionEntity
import com.flux.data.model.CalendarOccurrence
import com.flux.data.model.RecurrenceRule
import com.flux.data.model.WorkspaceModel
import com.flux.navigation.NavRoutes
import com.flux.ui.common.EmptyData
import com.flux.ui.common.SpaceSearchBar
import com.flux.ui.common.WorkspaceFloatingToolbar
import com.flux.ui.events.TaskEvents
import com.flux.ui.state.Settings
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

internal enum class CalendarContent(val label: Int) {
    EVENTS(R.string.Events), HABITS(R.string.Habits),
    TODOS(R.string.To_Do), JOURNALS(R.string.Journal)
}

private enum class CombinedCalendarMode(val label: Int) {
    MONTH(R.string.calendar_month), AGENDA(R.string.calendar_agenda),
    DAY(R.string.calendar_day), WEEK(R.string.calendar_week)
}

@Composable
fun CombinedCalendarScreen(
    navController: FluxNavigator,
    states: States,
    viewModels: ViewModels,
    settings: Settings,
    workspaces: List<WorkspaceModel>,
    workspaceLoading: Boolean,
    onEvent: (TaskEvents) -> Unit
) {
    var selectedDay by rememberSaveable { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    var selectedMonth by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var mode by rememberSaveable { mutableStateOf(CombinedCalendarMode.MONTH) }
    var showModes by remember { mutableStateOf(false) }
    var content by rememberSaveable { mutableStateOf(CalendarContent.EVENTS) }
    var chooseContent by remember { mutableStateOf(false) }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val date = LocalDate.ofEpochDay(selectedDay)
    val month = YearMonth.parse(selectedMonth)
    val zone = ZoneId.systemDefault()
    val weekStart = date.minusDays((date.dayOfWeek.value % 7).toLong())
    val from = when (mode) {
        CombinedCalendarMode.MONTH -> month.atDay(1)
        CombinedCalendarMode.WEEK -> weekStart
        else -> date
    }
    val until = when (mode) {
        CombinedCalendarMode.MONTH -> month.plusMonths(1).atDay(1)
        CombinedCalendarMode.WEEK -> weekStart.plusDays(7)
        else -> date.plusDays(1)
    }
    val today = LocalDate.now()
    val scoped = states.collectScopedStates(
        viewModels,
        workspaces.filterNot { it.isLocked }.map { it.workspaceId },
        setOf(when (content) {
            CalendarContent.EVENTS -> 3
            CalendarContent.HABITS -> 5
            CalendarContent.TODOS -> 2
            CalendarContent.JOURNALS -> 4
        }),
        loadLabels = content == CalendarContent.JOURNALS,
        loadTodoInstances = content == CalendarContent.TODOS,
        instanceFrom = when (content) {
            CalendarContent.TODOS -> minOf(from, today).toEpochDay()
            CalendarContent.HABITS -> from.toEpochDay()
            else -> Long.MIN_VALUE
        },
        instanceUntil = when (content) {
            CalendarContent.TODOS -> maxOf(until, today.plusDays(1)).toEpochDay()
            CalendarContent.HABITS -> until.toEpochDay()
            else -> Long.MAX_VALUE
        },
        journalFrom = if (content == CalendarContent.JOURNALS) from.atStartOfDay(zone).toInstant().toEpochMilli() else Long.MIN_VALUE,
        journalUntil = if (content == CalendarContent.JOURNALS) until.atStartOfDay(zone).toInstant().toEpochMilli() else Long.MAX_VALUE
    )
    val state = scoped.eventState
    val habitState = scoped.habitState
    val todoState = scoped.todoState
    val journalState = scoped.journalState
    val labels = scoped.labelState
    val isLoading = workspaceLoading || when (content) {
        CalendarContent.EVENTS -> state.isAllEventsLoading
        CalendarContent.HABITS -> habitState.isLoading
        CalendarContent.TODOS -> todoState.isLoading
        CalendarContent.JOURNALS -> journalState.isLoading || labels.isLoading
    }
    val visibleSeries = remember(workspaces, state.calendarSeries) {
        val publicIds = workspaces.filterNot { it.isLocked }.map { it.workspaceId }.toSet()
        state.calendarSeries.filter { it.event.workspaceId in publicIds }
    }
    val byId = remember(visibleSeries) { visibleSeries.associateBy { it.event.id } }
    val workspaceNames = remember(workspaces) { workspaces.associate { it.workspaceId to it.title } }
    val timeline = mode == CombinedCalendarMode.DAY || mode == CombinedCalendarMode.WEEK
    val first = if (mode == CombinedCalendarMode.MONTH) month.atDay(1) else date
    val last = if (mode == CombinedCalendarMode.MONTH) month.plusMonths(1).atDay(1) else date.plusDays(1)
    val occurrences = if (timeline) TimelineResult() else calendarOccurrences(visibleSeries, first, last, zone)
    val start = date.atStartOfDay(zone).toInstant()
    val end = date.plusDays(1).atStartOfDay(zone).toInstant()
    val agenda = occurrences.occurrences.filter {
        it.title.contains(query, ignoreCase = true) &&
            it.start < end && (it.end > start || it.start == it.end && it.start >= start)
    }.sortedBy { it.start }
    val counts = if (mode == CombinedCalendarMode.MONTH) (1..month.lengthOfMonth()).associate { day ->
        val current = month.atDay(day)
        val from = current.atStartOfDay(zone).toInstant()
        val until = current.plusDays(1).atStartOfDay(zone).toInstant()
        current to occurrences.occurrences.count {
            it.start < until && (it.end > from || it.start == it.end && it.start >= from)
        }
    } else emptyMap()
    fun changeDate(newDate: LocalDate) {
        selectedDay = newDate.toEpochDay()
        selectedMonth = YearMonth.from(newDate).toString()
    }
    fun open(occurrence: CalendarOccurrence, day: LocalDate) {
        val workspace = byId[occurrence.eventId]?.event?.workspaceId ?: return
        val route = NavRoutes.EventDetails.withArgs(workspace, occurrence.eventId, day.toEpochDay())
        navController.navigate(route + "?occurrenceKey=" + Uri.encode(occurrence.occurrenceKey))
    }
    if (chooseContent) {
        AlertDialog(
            onDismissRequest = { chooseContent = false },
            title = { Text(stringResource(R.string.calendar_show)) },
            text = {
                Column {
                    CalendarContent.entries.forEach { choice ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = content == choice, onClick = {
                                content = choice
                                chooseContent = false
                            })
                            TextButton(onClick = { content = choice; chooseContent = false }) {
                                Text(stringResource(choice.label))
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { chooseContent = false }) { Text(stringResource(R.string.Cancel)) } }
        )
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        topBar = {
            TopAppBar(colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ), title = {
                if (showSearch) {
                    SpaceSearchBar(query, { query = it }, { showSearch = false; query = "" })
                } else Text(stringResource(R.string.combined_calendar_title))
            }, actions = {
                if (!showSearch) {
                    IconButton(onClick = { showSearch = true }) {
                        Icon(Icons.Default.Search, stringResource(R.string.Search_Here), tint = MaterialTheme.colorScheme.primary)
                    }
                }
                IconButton(onClick = { chooseContent = true }) {
                    Icon(Icons.Default.FilterList, stringResource(R.string.calendar_show), tint = MaterialTheme.colorScheme.primary)
                }
                Box {
                    IconButton(onClick = { showModes = true }) {
                        Icon(Icons.Default.Visibility, stringResource(R.string.calendar_view), tint = MaterialTheme.colorScheme.primary)
                    }
                    DropdownMenu(showModes, { showModes = false }) {
                        CombinedCalendarMode.entries.forEach { choice ->
                            DropdownMenuItem(text = { Text(stringResource(choice.label)) }, onClick = {
                                mode = choice
                                showModes = false
                            })
                        }
                    }
                }
            })
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                isLoading -> Loader()
                content != CalendarContent.EVENTS -> {
                    OtherCalendarContent(
                        content = content,
                        date = date,
                        month = month,
                        mode = mode.name,
                        workspaces = workspaces,
                        habits = habitState,
                        todos = todoState,
                        journals = journalState,
                        labels = labels,
                        radius = settings.data.cornerRadius,
                        use24HourClock = settings.data.is24HourFormat,
                        query = query,
                        onDateChange = ::changeDate,
                        onMonthChange = { selectedMonth = it.toString() },
                        navController = navController
                    )
                }
                timeline -> LazyColumn(
                    modifier = Modifier.fillMaxSize().readableWidth(
                        maxWidth = if (mode == CombinedCalendarMode.WEEK) 1380.dp else 960.dp,
                        compactGutter = 12.dp
                    ),
                    contentPadding = PaddingValues(bottom = 112.dp)
                ) {
                    item {
                        EventTimeline(date, mode == CombinedCalendarMode.WEEK, visibleSeries, query,
                            settings.data.is24HourFormat, ::changeDate, ::open)
                    }
                }
                else -> CalendarContentLayout(
                    splitMonth = mode == CombinedCalendarMode.MONTH,
                    selectedDate = date,
                    datePicker = {
                        if (mode == CombinedCalendarMode.MONTH) {
                            MonthlyViewCalendar(month, selectedDay, counts,
                                onMonthChange = { selectedMonth = it.toString() },
                                onDateChange = { changeDate(LocalDate.ofEpochDay(it)) },
                                sundayFirst = true)
                        } else {
                            DailyViewCalendar(month, selectedDay,
                                onDateChange = { changeDate(LocalDate.ofEpochDay(it)) },
                                onMonthChange = { selectedMonth = it.toString() })
                        }
                    }
                ) {
                    if (occurrences.isLoading) item {
                        Loader(Modifier.fillMaxWidth().height(96.dp))
                    } else if (agenda.isEmpty()) item { EmptyData() }
                    agenda.groupBy { byId[it.eventId]?.event?.workspaceId.orEmpty() }
                        .forEach { (workspaceId, workspaceEvents) ->
                            item(key = "workspace:$workspaceId", contentType = "workspaceHeader") {
                                Text(
                                    workspaceNames[workspaceId].orEmpty(),
                                    Modifier.padding(start = 8.dp, top = 8.dp, bottom = 2.dp),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            items(workspaceEvents, key = { it.eventId + ":" + it.occurrenceKey }) { occurrence ->
                                val series = byId[occurrence.eventId]
                                val done = EventCompletionEntity(occurrence.eventId, occurrence.occurrenceKey) in state.calendarCompletions
                                EventCard(
                                    radius = settings.data.cornerRadius,
                                    is24HourFormat = settings.data.is24HourFormat,
                                    isPending = !done,
                                    title = occurrence.title,
                                    repeat = RecurrenceRule.NONE,
                                    startDateTime = occurrence.start.toEpochMilli(),
                                    onChangeStatus = {
                                        onEvent(TaskEvents.ToggleCalendarCompletion(occurrence.eventId,
                                            occurrence.occurrenceKey, selectedDay, !done))
                                    },
                                    onClick = { open(occurrence, date) },
                                    onLongPressed = { open(occurrence, date) },
                                    occurrence = occurrence,
                                    series = series
                                )
                            }
                        }
                }
            }
            WorkspaceFloatingToolbar(
                navController = navController,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}
