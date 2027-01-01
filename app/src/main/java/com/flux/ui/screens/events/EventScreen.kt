package com.flux.ui.screens.events

import com.flux.ui.common.workspaceContentWidth
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.material3.Checkbox
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarViewMonth
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Create
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.flux.navigation.FluxNavigator
import com.flux.ui.common.SpaceFabMenu
import com.flux.R
import com.flux.data.model.EventCompletionEntity
import com.flux.data.model.ImportedCalendarSeries
import com.flux.data.model.RecurrenceRule
import com.flux.data.model.WorkspaceModel
import com.flux.navigation.Loader
import com.flux.navigation.NavRoutes
import com.flux.ui.common.EmptyData
import com.flux.ui.common.SpaceSearchBar
import com.flux.ui.common.SpaceTopBar
import com.flux.ui.common.SpacesMenu
import com.flux.ui.events.SettingEvents
import com.flux.ui.events.TaskEvents
import com.flux.ui.screens.workspaces.SpacesToolBar
import com.flux.ui.state.EventState
import com.flux.ui.state.Settings
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

private enum class EventCalendarMode { MONTH, AGENDA }

@RequiresApi(Build.VERSION_CODES.TIRAMISU, Build.VERSION_CODES.S)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventScreen(
    navController: FluxNavigator,
    state: EventState,
    settings: Settings,
    workspace: WorkspaceModel,
    onShowSpaceBottomSheet: () -> Unit,
    onSpaceChange: (Int) -> Unit,
    onAddCover: () -> Unit,
    onRemoveCover: () -> Unit,
    onDeleteWorkspace: () -> Unit,
    onToggleLock: () -> Unit,
    onSettingEvents: (SettingEvents) -> Unit,
    onEvent: (TaskEvents) -> Unit
){
    val context = LocalContext.current
    val workspaceId = workspace.workspaceId
    val selectedDate = state.selectedDate
    val isLoading = state.isDatedEventLoading
    val is24HourFormat = settings.data.is24HourFormat
    val radius = settings.data.cornerRadius
    val zone = ZoneId.systemDefault()
    val selectedMonth = state.selectedYearMonth
    var calendarMode by rememberSaveable(workspaceId) {
        mutableStateOf(if (settings.data.isCalendarMonthlyView) EventCalendarMode.MONTH else EventCalendarMode.AGENDA)
    }
    val showTimeline = false
    val calendarSeries = remember(state.calendarSeries, workspaceId) {
        state.calendarSeries.filter { it.event.workspaceId == workspaceId }
    }
    var query by rememberSaveable { mutableStateOf("") }
    var showSearchBar by rememberSaveable { mutableStateOf(false) }
    var showSpacesMenu by rememberSaveable { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    var isActionButtonExpanded by rememberSaveable { mutableStateOf(false) }
    var importPreview by remember { mutableStateOf<List<ImportedCalendarSeries>?>(null) }
    val importLauncher = rememberIcsImportLauncher(context, workspaceId) { importPreview = it }
    val selected = LocalDate.ofEpochDay(selectedDate)
    val rangeStart = if (calendarMode == EventCalendarMode.MONTH) selectedMonth.atDay(1) else selected
    val rangeEnd = if (calendarMode == EventCalendarMode.MONTH) selectedMonth.plusMonths(1).atDay(1) else selected.plusDays(1)
    val occurrences = if (showTimeline) TimelineResult() else calendarOccurrences(calendarSeries, rangeStart, rangeEnd, zone)
    val agenda = occurrences.occurrences.filter { it.overlaps(selected, zone) && it.title.contains(query, ignoreCase = true) }
        .sortedBy { it.start }
    val monthlyEventCount = if (calendarMode == EventCalendarMode.MONTH) {
        (1..selectedMonth.lengthOfMonth()).associate { day ->
            val date = selectedMonth.atDay(day)
            date to occurrences.occurrences.count { it.overlaps(date, zone) }
        }
    } else emptyMap()
    val knownByUid = calendarSeries.associateBy { it.event.uid }
    importPreview?.let { preview ->
        val available = preview.count { it.event.uid !in knownByUid }
        var replaceExisting by remember(preview) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { importPreview = null },
            title = { Text(stringResource(R.string.calendar_import_preview)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.calendar_import_summary, available, preview.size - available))
                    LazyColumn(Modifier.height(144.dp)) {
                        items(preview) { incoming ->
                            val existing = knownByUid[incoming.event.uid]
                            Text(incoming.event.title.ifBlank { stringResource(R.string.Events) })
                            if (existing != null) {
                                Text(stringResource(R.string.calendar_import_existing, existing.event.title),
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    if (available < preview.size) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(replaceExisting, { replaceExisting = it })
                            Text(stringResource(R.string.calendar_replace_matching))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = available > 0 || replaceExisting, onClick = {
                    onEvent(TaskEvents.ImportIcsEvents(context, preview, replaceExisting))
                    importPreview = null
                }) { Text(stringResource(R.string.Import)) }
            },
            dismissButton = { TextButton(onClick = { importPreview = null }) { Text(stringResource(R.string.calendar_close)) } }
        )
    }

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
        floatingActionButton = {
            SpaceFabMenu(
                expanded = isActionButtonExpanded,
                onExpandedChange = { isActionButtonExpanded = it }
            ) {
                FloatingActionButtonMenuItem(
                    onClick = {
                        isActionButtonExpanded = false
                        importLauncher.launch(arrayOf("text/calendar", "application/ics", "application/octet-stream"))
                    },
                    icon = { Icon(Icons.Outlined.Download, contentDescription = null) },
                    text = { Text(stringResource(R.string.Import)) }
                )
                FloatingActionButtonMenuItem(
                    onClick = {
                        isActionButtonExpanded = false
                        val localDate = LocalDate.ofEpochDay(selectedDate)
                        val currentTime = LocalTime.now()
                        val zonedDateTime = ZonedDateTime.of(localDate, currentTime, ZoneId.systemDefault())
                        navController.navigate(NavRoutes.NewEvent.withArgs(workspaceId, "new", zonedDateTime.toInstant().toEpochMilli()))
                    },
                    icon = { Icon(Icons.Outlined.Create, contentDescription = null) },
                    text = { Text(stringResource(R.string.create)) }
                )
            }
        }
    ) { innerPadding ->
        when {
            isLoading -> { Loader() }
            else ->
                LazyColumn(Modifier
                    .fillMaxSize()
                    .padding(innerPadding).workspaceContentWidth()
                    .padding(vertical = 12.dp)
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    item {
                        if(showSearchBar){ SpaceSearchBar(query, { query=it }, { showSearchBar=false }) }
                        else {
                            Row(
                                Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                SpacesToolBar(
                                    stringResource(R.string.Events),
                                    Icons.Default.Event,
                                    false,
                                    onMainClick = { showSpacesMenu = true },
                                    onEditClick = onShowSpaceBottomSheet
                                )
                                SpacesMenu(
                                    showSpacesMenu,
                                    workspace,
                                    onSpaceChange
                                ) { showSpacesMenu = false }

                                Row {
                                    IconButton({ showSearchBar = true }) {
                                        Icon(
                                            Icons.Default.Search,
                                            null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }

                                    IconButton(onClick = {
                                        val nextMode = if (calendarMode == EventCalendarMode.MONTH) {
                                            EventCalendarMode.AGENDA
                                        } else {
                                            EventCalendarMode.MONTH
                                        }
                                        calendarMode = nextMode
                                        onSettingEvents(SettingEvents.UpdateSettings(
                                            settings.data.copy(isCalendarMonthlyView = nextMode == EventCalendarMode.MONTH)
                                        ))
                                    }) {
                                        Icon(
                                            imageVector = if (calendarMode == EventCalendarMode.MONTH) {
                                                Icons.Default.CalendarViewMonth
                                            } else {
                                                Icons.AutoMirrored.Outlined.FormatListBulleted
                                            },
                                            contentDescription = stringResource(
                                                if (calendarMode == EventCalendarMode.MONTH) R.string.calendar_agenda
                                                else R.string.calendar_month
                                            ),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (calendarMode == EventCalendarMode.MONTH) {
                        item {
                            MonthlyViewCalendar(
                                selectedMonth, selectedDate, monthlyEventCount,
                                onMonthChange = { onEvent(TaskEvents.ChangeMonth(it)) },
                                onDateChange = { onEvent(TaskEvents.ChangeDate(it)) },
                                sundayFirst = true
                            )
                            Spacer(Modifier.height(6.dp))
                        }
                    } else {
                        item {
                            DailyViewCalendar(selectedMonth, selectedDate, {onEvent(TaskEvents.ChangeDate(it))}){
                                onEvent(TaskEvents.ChangeMonth(it))
                            }
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                    run {
                        if (occurrences.isLoading) item {
                            Loader(Modifier.fillMaxWidth().height(96.dp))
                        } else if (agenda.isEmpty()) item { EmptyData() }
                        items(agenda, key = { it.eventId + ":" + it.occurrenceKey }) { occurrence ->
                            val done = EventCompletionEntity(occurrence.eventId, occurrence.occurrenceKey) in state.calendarCompletions
                            val open = {
                                navController.navigate(NavRoutes.EventDetails.withArgs(workspaceId, occurrence.eventId, selectedDate) + "?occurrenceKey=" + android.net.Uri.encode(occurrence.occurrenceKey))
                            }
                            EventCard(
                                radius = radius,
                                is24HourFormat = is24HourFormat,
                                isPending = !done,
                                title = occurrence.title,
                                repeat = RecurrenceRule.NONE,
                                startDateTime = occurrence.start.toEpochMilli(),
                                occurrence = occurrence,
                                series = calendarSeries.firstOrNull { it.event.id == occurrence.eventId },
                                onChangeStatus = { onEvent(TaskEvents.ToggleCalendarCompletion(occurrence.eventId, occurrence.occurrenceKey, selectedDate, !done)) },
                                onClick = open,
                                onLongPressed = open
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
        }
    }
}