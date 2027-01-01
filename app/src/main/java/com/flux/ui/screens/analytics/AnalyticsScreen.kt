package com.flux.ui.screens.analytics

import androidx.compose.foundation.layout.widthIn
import com.flux.ui.common.workspaceContentWidth
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.flux.ui.viewModel.ViewModels
import com.flux.ui.state.collectScopedStates
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.flux.navigation.FluxNavigator
import com.flux.R
import com.flux.data.model.HabitInstanceModel
import com.flux.data.model.HabitModel
import com.flux.data.model.JournalModel
import com.flux.data.model.WorkspaceModel
import com.flux.data.model.isCompleted
import com.flux.navigation.NavRoutes
import com.flux.navigation.Loader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.flux.ui.common.HeatMapCard
import com.flux.ui.common.SpaceTopBar
import com.flux.ui.common.SpacesMenu
import com.flux.ui.screens.habits.HabitsWeeklyProgressAnalysis
import com.flux.ui.screens.settings.ActionType
import com.flux.ui.screens.settings.SettingOption
import com.flux.ui.screens.settings.shapeManager
import com.flux.ui.screens.workspaces.SpacesToolBar
import com.flux.ui.state.States
import com.flux.ui.theme.completed
import com.flux.ui.theme.failed
import com.flux.ui.theme.pending
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

@Composable
fun AnalyticScreen(
    navController: FluxNavigator,
    states: States,
    workspace: WorkspaceModel,
    selectedSpaces: List<Int>,
    viewModels: ViewModels,
    onShowSpaceBottomSheet: () -> Unit,
    onSpaceChange: (Int) -> Unit,
    onAddCover: () -> Unit,
    onRemoveCover: () -> Unit,
    onDeleteWorkspace: () -> Unit,
    onToggleLock: () -> Unit,
){
    val workspaceId = workspace.workspaceId
    val today = LocalDate.now()
    val weekStart = today.with(DayOfWeek.MONDAY)
    val yearStart = today.withDayOfYear(1)
    val zone = ZoneId.systemDefault()
    val scoped = states.collectScopedStates(
        viewModels, listOf(workspaceId), selectedSpaces.toSet().intersect(setOf(3, 4, 5)),
        instanceFrom = minOf(weekStart, yearStart).toEpochDay(),
        instanceUntil = yearStart.plusYears(1).toEpochDay(),
        journalFrom = minOf(weekStart, yearStart).atStartOfDay(zone).toInstant().toEpochMilli(),
        journalUntil = yearStart.plusYears(1).atStartOfDay(zone).toInstant().toEpochMilli(),
        legacyWeekStart = weekStart.toEpochDay()
    )
    val totalNotes = if (1 in selectedSpaces) {
        remember(workspaceId, viewModels.notesViewModel) { viewModels.notesViewModel.observeCount(workspaceId) }
            .collectAsStateWithLifecycle(initialValue = null).value
    } else null
    val loading = (1 in selectedSpaces && totalNotes == null) ||
        (3 in selectedSpaces && scoped.eventState.isAllEventsLoading) ||
        (4 in selectedSpaces && scoped.journalState.isLoading) ||
        (5 in selectedSpaces && scoped.habitState.isLoading)
    val radius = states.settings.data.cornerRadius
    val journalEntries = scoped.journalState.data.filter { it.workspaceId == workspaceId }
    val allHabits = scoped.habitState.allHabits.filter { it.workspaceId == workspaceId }
    val allHabitInstances = scoped.habitState.allInstances.filter { it.workspaceId == workspaceId }
    val totalHabits = scoped.habitState.allHabits.filter { it.workspaceId == workspaceId }.size
    var showSpacesMenu by remember { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    val density = LocalDensity.current
    val wideAnalytics = with(density) { LocalWindowInfo.current.containerSize.width.toDp() } >= 600.dp

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        topBar = {
            SpaceTopBar(
                scrollBehavior   = scrollBehavior,
                title            = workspace.title,
                description      = workspace.description,
                cover            = workspace.cover,
                icon             = workspace.icon,
                isLocked         = workspace.isLocked,
                onBackPressed    = { navController.popBackStack() },
                onAddCover       = onAddCover,
                onRemoveCover    = onRemoveCover,
                onToggleLock     = onToggleLock,
                onDeleteWorkspace = onDeleteWorkspace,
                onEditWorkspace   = { navController.navigate(NavRoutes.NewWorkspace.withArgs(workspaceId)) }
            )
        },
    ) { innerPadding ->
        when {
            selectedSpaces.isEmpty() -> EmptyAnalytics()
            loading -> Loader(Modifier.fillMaxSize().padding(innerPadding))
            else -> {
                LazyColumn(
                    Modifier
                        .fillMaxSize()
                        .padding(innerPadding).workspaceContentWidth()
                        .padding(vertical = 12.dp)
                        .nestedScroll(scrollBehavior.nestedScrollConnection)
                ) {
                    item {
                        Row(
                            Modifier.fillMaxWidth().padding(bottom=8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            SpacesToolBar(
                                stringResource(R.string.Analytics),
                                Icons.Default.Analytics,
                                false,
                                onMainClick = { showSpacesMenu = true },
                                onEditClick = onShowSpaceBottomSheet
                            )
                            SpacesMenu(showSpacesMenu, workspace, onSpaceChange) { showSpacesMenu = false }
                        }
                    }
                    if (selectedSpaces.contains(1)){
                        item {
                            AnalyticsContent(wideAnalytics) {
                                SettingOption(
                                    title = stringResource(R.string.Notes),
                                    description = totalNotes.toString(),
                                    icon = Icons.AutoMirrored.Default.Notes,
                                    radius = shapeManager(radius = radius, isBoth = true),
                                    actionType = ActionType.None
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                    if (selectedSpaces.contains(3)) {
                        item {
                            AnalyticsContent(wideAnalytics) {
                                val eventState = scoped.eventState
                                val weeklyStats by produceState<WeeklyEventStats?>(
                                    initialValue = null,
                                    workspaceId,
                                    eventState.allEvent,
                                    eventState.allEventInstances,
                                    eventState.calendarSeries,
                                    eventState.calendarCompletions
                                ) {
                                    value = null
                                    value = withContext(Dispatchers.Default) {
                                        calculateWeeklyStats(
                                            events = eventState.allEvent.filter { it.workspaceId == workspaceId },
                                            instances = eventState.allEventInstances.filter { it.workspaceId == workspaceId },
                                            series = eventState.calendarSeries.filter { it.event.workspaceId == workspaceId },
                                            completions = eventState.calendarCompletions
                                        )
                                    }
                                }
                                val stats = weeklyStats
                                if (stats == null) {
                                    Loader(Modifier.fillMaxWidth().height(96.dp))
                                } else {
                                    ChartCirclePie(radius = radius, weeklyEventStats = stats, wide = wideAnalytics)
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                    if (selectedSpaces.contains(4)) {
                        item {
                            AnalyticsContent(wideAnalytics) {
                                JournalAnalytics(radius, journalEntries)
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                        item {
                            AnalyticsContent(wideAnalytics) {
                                JournalHeatMap(radius, journalEntries)
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                    if (selectedSpaces.contains(5)){
                        item {
                            AnalyticsContent(wideAnalytics) {
                                HabitHeatMap(radius, allHabits, allHabitInstances, totalHabits)
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                    if(selectedSpaces.contains(5)){
                        item {
                            AnalyticsContent(wideAnalytics) {
                                HabitsWeeklyProgressAnalysis(
                                    radius,
                                    habits = allHabits,
                                    habitInstances = allHabitInstances,
                                    modifier = Modifier.padding(horizontal = if (wideAnalytics) 0.dp else 16.dp)
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
            }
        }
    }
}

data class WeeklyEventStats(
    val upcoming: Int,
    val current: Int,
    val completed: Int,
    val failed: Int
)


@Composable
fun JournalHeatMap(
    radius: Int,
    allEntries: List<JournalModel>
){
    val today = LocalDate.now()
    val yearStart = LocalDate.of(today.year, 1, 1)

    // Calculate the offset from Monday for January 1st
    val jan1DayOfWeek = yearStart.dayOfWeek.value // Monday = 1, Sunday = 7
    val offsetFromMonday = jan1DayOfWeek - 1 // 0 for Monday, 6 for Sunday

    val totalDays = yearStart.lengthOfYear()
    val allDates = (0 until totalDays).map { yearStart.plusDays(it.toLong()) }

    val heatMap = remember(allEntries) {
        allEntries
            .groupingBy {
                Instant.ofEpochMilli(it.dateTime)
                    .atZone(ZoneId.systemDefault())
                    .toLocalDate()
            }
            .eachCount()
    }

    // Create week columns with proper day alignment
    val weekColumns = mutableListOf<List<LocalDate?>>()
    var currentWeek = MutableList<LocalDate?>(7) { null }

    // Fill the first week with nulls for days before January 1st
    for (i in 0 until offsetFromMonday) {
        currentWeek[i] = null
    }

    // Add all dates starting from the correct day of week
    allDates.forEachIndexed { index, date ->
        val dayIndex = (offsetFromMonday + index) % 7
        currentWeek[dayIndex] = date

        // When we complete a week (reach Sunday) or it's the last date
        if (dayIndex == 6 || index == allDates.size - 1) {
            weekColumns.add(currentWeek.toList())
            currentWeek = MutableList(7) { null }
        }
    }

    val boxSize = 24.dp
    val lazyListState = rememberLazyListState()

    // Calculate the index of the current month's first week
    val currentWeekIndex = remember(weekColumns, today) {
        weekColumns.indexOfFirst { today in it }.coerceAtLeast(0)
    }

    // Auto-scroll to current month on first composition
    LaunchedEffect(today.year) {
        lazyListState.scrollToItem(index = (currentWeekIndex - 2).coerceAtLeast(0))
    }

    HeatMapCard(
        radius,
        stringResource(R.string.journal_heat_map),
        "",
        boxSize,
        5,
        lazyListState,
        weekColumns,
        heatMap.toMap()
    )
}

@Composable
fun HabitHeatMap(radius: Int, habits: List<HabitModel>, allHabitInstances: List<HabitInstanceModel>, totalHabits: Int) {
    val today = LocalDate.now()
    val yearStart = LocalDate.of(today.year, 1, 1)

    // Calculate the offset from Monday for January 1st
    val jan1DayOfWeek = yearStart.dayOfWeek.value // Monday = 1, Sunday = 7
    val offsetFromMonday = jan1DayOfWeek - 1 // 0 for Monday, 6 for Sunday

    val totalDays = yearStart.lengthOfYear()
    val allDates = (0 until totalDays).map { yearStart.plusDays(it.toLong()) }

    val habitMapById = remember(habits) {
        habits.associateBy { it.id }
    }

    val heatMap = remember(allHabitInstances, habits) {
        allHabitInstances
            .groupBy { LocalDate.ofEpochDay(it.instanceDate) }
            .mapValues { [_, instances] ->
                instances.count { instance ->
                    val habit = habitMapById[instance.habitId] ?: return@count false
                    instance.isCompleted(habit)
                }
            }
    }

    // Create week columns with proper day alignment
    val weekColumns = mutableListOf<List<LocalDate?>>()
    var currentWeek = MutableList<LocalDate?>(7) { null }

    // Fill the first week with nulls for days before January 1st
    for (i in 0 until offsetFromMonday) {
        currentWeek[i] = null
    }

    // Add all dates starting from the correct day of week
    allDates.forEachIndexed { index, date ->
        val dayIndex = (offsetFromMonday + index) % 7
        currentWeek[dayIndex] = date

        // When we complete a week (reach Sunday) or it's the last date
        if (dayIndex == 6 || index == allDates.size - 1) {
            weekColumns.add(currentWeek.toList())
            currentWeek = MutableList(7) { null }
        }
    }

    val boxSize = 24.dp
    val lazyListState = rememberLazyListState()

    // Calculate the index of the current month's first week
    val currentWeekIndex = remember(weekColumns, today) {
        weekColumns.indexOfFirst { today in it }.coerceAtLeast(0)
    }

    val todayHabit = allHabitInstances.count { it.instanceDate == today.toEpochDay() }

    // Auto-scroll to current month on first composition
    LaunchedEffect(today.year) {
        lazyListState.scrollToItem(index = (currentWeekIndex - 2).coerceAtLeast(0))
    }

    HeatMapCard(
        radius,
        stringResource(R.string.HeatMap),
        "${stringResource(R.string.Completed_Today)}: $todayHabit/$totalHabits",
        boxSize,
        totalHabits,
        lazyListState,
        weekColumns,
        heatMap.toMap()
    )
}

data class ChartModel(
    val value: Float,
    val color: Color,
)

@Composable
private fun AnalyticsContent(wide: Boolean, content: @Composable () -> Unit) {
    if (wide) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = 820.dp).fillMaxWidth()) { content() }
        }
    } else {
        content()
    }
}

@Composable
private fun ChartCirclePie(
    radius: Int,
    modifier: Modifier = Modifier,
    weeklyEventStats: WeeklyEventStats,
    size: Dp = 120.dp,
    strokeWidth: Dp = 16.dp,
    wide: Boolean = false
) {
    val upcomingEvents = weeklyEventStats.upcoming
    val currentEvents = weeklyEventStats.current
    val completedEvents = weeklyEventStats.completed
    val failedEvents = weeklyEventStats.failed
    val total = upcomingEvents + currentEvents + completedEvents + failedEvents
    val currentColor = MaterialTheme.colorScheme.tertiary

    val charts = if (total == 0) {
        listOf(
            ChartModel(0.25f, pending),
            ChartModel(0.25f, currentColor),
            ChartModel(0.25f, completed),
            ChartModel(0.25f, failed)
        )
    } else {
        listOf(
            ChartModel(upcomingEvents.toFloat() / total, pending),
            ChartModel(currentEvents.toFloat() / total, currentColor),
            ChartModel(completedEvents.toFloat() / total, completed),
            ChartModel(failedEvents.toFloat() / total, failed)
        )
    }

    Card(
        shape = shapeManager(radius = radius),
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(
                4.dp
            )
        ),
        onClick = {}
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = if (wide) 28.dp else 24.dp),
            horizontalArrangement = if (wide) Arrangement.spacedBy(32.dp, Alignment.CenterHorizontally) else Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Canvas(
                modifier = modifier.size(if (wide) size + 28.dp else size),
                onDraw = {
                    var startAngle = -90f
                    charts.forEach { chart ->
                        val sweepAngle = chart.value * 360f
                        drawArc(
                            color = chart.color,
                            startAngle = startAngle,
                            sweepAngle = sweepAngle,
                            useCenter = false,
                            style = Stroke(
                                width = strokeWidth.toPx(),
                                cap = StrokeCap.Round
                            )
                        )
                        startAngle += sweepAngle
                    }
                }
            )

            if (!wide) Spacer(modifier = Modifier.width(16.dp))

            Column {
                Text(
                    stringResource(R.string.This_Week),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(width = 30.dp, height = 10.dp)
                            .background(pending)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${stringResource(R.string.Upcoming)}: $upcomingEvents",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(width = 30.dp, height = 10.dp)
                            .background(currentColor)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${stringResource(R.string.Current)}: $currentEvents",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(width = 30.dp, height = 10.dp)
                            .background(completed)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${stringResource(R.string.Completed)}: $completedEvents",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(width = 30.dp, height = 10.dp)
                            .background(failed)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${stringResource(R.string.Failed)}: $failedEvents",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
fun JournalAnalytics(radius: Int, entries: List<JournalModel>) {
    val [thisWeek, thisMonth] = countJournalsThisWeekAndMonth(entries)
    val daysInMonth = LocalDate.now().lengthOfMonth()

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        JournalAnalyticsCard(
            radius = radius,
            modifier = Modifier.weight(0.5f),
            progress = thisWeek / 7f,
            title = stringResource(R.string.This_Week),
            bestStreak = calculateWeeklyStreak(entries),
            journalsWritten = thisWeek
        )

        JournalAnalyticsCard(
            radius = radius,
            modifier = Modifier.weight(0.5f),
            progress = thisMonth.toFloat() / daysInMonth.toFloat(),
            title = stringResource(R.string.This_Month),
            bestStreak = calculateMonthlyStreak(entries),
            journalsWritten = thisMonth
        )
    }
}

@Composable
fun JournalAnalyticsCard(
    radius: Int,
    modifier: Modifier = Modifier,
    title: String = stringResource(R.string.This_Week),
    progress: Float,
    journalsWritten: Int,
    bestStreak: Int
) {
    Card(
        shape = shapeManager(radius = radius),
        modifier = modifier,
        onClick = {},
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(
                4.dp
            )
        )
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
            CircularProgressIndicator(
                progress = { progress },
                modifier = Modifier.size(100.dp),
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 8.dp,
                trackColor = MaterialTheme.colorScheme.primary.copy(0.35f),
                strokeCap = StrokeCap.Round,
            )
            Row(
                Modifier
                    .align(Alignment.Start)
                    .padding(start = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(Icons.Default.AutoStories, null, modifier = Modifier.size(18.dp))
                Text(
                    stringResource(R.string.journals_written, journalsWritten),
                    style = MaterialTheme.typography.labelMedium
                )
            }
            Row(
                Modifier
                    .align(Alignment.Start)
                    .padding(start = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(Icons.Default.LocalFireDepartment, null, modifier = Modifier.size(18.dp))
                Text(
                    stringResource(R.string.best_streak, bestStreak),
                    style = MaterialTheme.typography.labelMedium
                )
            }

            Row(
                Modifier
                    .align(Alignment.Start)
                    .padding(start = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(Icons.Default.DoneAll, null, modifier = Modifier.size(18.dp))
                Text(
                    stringResource(R.string.completion_percentage, (progress * 100).toInt()),
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}

fun calculateWeeklyStreak(entries: List<JournalModel>): Int {
    val zoneId = ZoneId.systemDefault()
    val today = LocalDate.now(zoneId)
    val startOfWeek = today.with(DayOfWeek.MONDAY)
    val endOfWeek = today.with(DayOfWeek.SUNDAY)

    // Extract distinct dates within this week
    val entryDatesThisWeek = entries
        .map {
            Instant.ofEpochMilli(it.dateTime).atZone(zoneId).toLocalDate()
        }
        .filter { it in startOfWeek..endOfWeek }
        .toSet()

    // Count consecutive streaks starting from Monday to Sunday
    var currentStreak = 0
    var maxStreak = 0

    for (i in 0..6) {
        val date = startOfWeek.plusDays(i.toLong())
        if (entryDatesThisWeek.contains(date)) {
            currentStreak++
            maxStreak = maxOf(maxStreak, currentStreak)
        } else {
            currentStreak = 0
        }
    }

    return maxStreak
}

fun calculateMonthlyStreak(entries: List<JournalModel>): Int {
    val zoneId = ZoneId.systemDefault()
    val today = LocalDate.now(zoneId)
    val startOfMonth = today.withDayOfMonth(1)
    val endOfMonth = today.withDayOfMonth(today.lengthOfMonth())

    // Extract distinct journal dates in current month
    val entryDatesInMonth = entries
        .map { Instant.ofEpochMilli(it.dateTime).atZone(zoneId).toLocalDate() }
        .filter { it in startOfMonth..endOfMonth }
        .distinct()
        .sorted()

    if (entryDatesInMonth.isEmpty()) return 0

    var maxStreak = 1
    var currentStreak = 1

    for (i in 1 until entryDatesInMonth.size) {
        val prev = entryDatesInMonth[i - 1]
        val curr = entryDatesInMonth[i]
        if (prev.plusDays(1) == curr) {
            currentStreak++
            maxStreak = maxOf(maxStreak, currentStreak)
        } else {
            currentStreak = 1
        }
    }

    return maxStreak
}

fun countJournalsThisWeekAndMonth(entries: List<JournalModel>): Pair<Int, Int> {
    val zoneId = ZoneId.systemDefault()
    val today = LocalDate.now(zoneId)

    val startOfWeek = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val startOfMonth = today.withDayOfMonth(1)

    var journalsThisWeek = 0
    var journalsThisMonth = 0

    for (entry in entries) {
        val date = Instant.ofEpochMilli(entry.dateTime)
            .atZone(zoneId)
            .toLocalDate()

        if (date in startOfMonth..today) {
            journalsThisMonth++
            if (date in startOfWeek..today) {
                journalsThisWeek++
            }
        }
    }

    return journalsThisWeek to journalsThisMonth
}

@Composable
fun EmptyAnalytics() {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Default.Analytics,
            contentDescription = null,
            modifier = Modifier.size(48.dp)
        )
        Text(stringResource(R.string.Empty_Analytics))
    }
}
