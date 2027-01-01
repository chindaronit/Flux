package com.flux.ui.screens.search

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import com.flux.ui.common.readableWidth
import androidx.compose.material3.ListItem
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.Folder
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.flux.data.model.NoteFolder
import com.flux.ui.screens.notes.folderPath
import com.flux.ui.state.collectScopedStates
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.flux.navigation.FluxNavigator
import com.flux.R
import android.net.Uri
import com.flux.data.model.CalendarOccurrence
import com.flux.data.model.ImportedCalendarSeries
import com.flux.data.model.EventCompletionEntity
import com.flux.data.model.RecurrenceRule
import com.flux.ui.screens.events.TimelineResult
import com.flux.ui.screens.events.calendarOccurrences
import com.flux.data.model.HabitInstanceModel
import com.flux.data.model.HabitModel
import com.flux.data.model.JournalModel
import com.flux.data.model.LabelModel
import com.flux.data.model.NotesModel
import com.flux.data.model.ProgressBoardModel
import com.flux.data.model.Space
import com.flux.data.model.TodoModel
import com.flux.data.model.WorkspaceModel
import com.flux.data.model.getSpacesList
import com.flux.data.model.isCounted
import com.flux.data.model.isTimed
import com.flux.data.model.isLive
import com.flux.navigation.Loader
import com.flux.navigation.NavRoutes
import com.flux.other.canScheduleReminder
import com.flux.other.isNotificationPermissionGranted
import com.flux.other.openAppNotificationSettings
import com.flux.other.requestExactAlarmPermission
import com.flux.ui.common.WorkspaceFloatingToolbar
import com.flux.ui.common.CategoryRow
import com.flux.ui.common.EmptyData
import com.flux.ui.common.GeneralSearchBar
import com.flux.ui.common.MultiOptionRow
import com.flux.ui.common.SearchFilterCategory
import com.flux.ui.common.SearchFilterOption
import com.flux.ui.common.SelectWorkspaceDialog
import com.flux.ui.common.SelectionType
import com.flux.ui.common.convertMillisToDate
import com.flux.ui.common.convertMillisToTime
import com.flux.ui.events.HabitEvents
import com.flux.ui.events.ProgressBoardEvents
import com.flux.ui.events.TaskEvents
import com.flux.ui.events.TodoEvents
import com.flux.ui.events.WorkspaceEvents
import com.flux.ui.screens.events.DailyViewCalendar
import com.flux.ui.screens.events.EventCard
import com.flux.ui.screens.events.MonthlyViewCalendar
import com.flux.ui.screens.habits.HabitPreviewCard
import com.flux.ui.screens.habits.isDateAllowedForHabit
import com.flux.ui.screens.journal.JournalCardHeader
import com.flux.ui.screens.journal.JournalPreview
import com.flux.ui.screens.journal.TimelineBody
import com.flux.ui.screens.notes.NotesPreviewCard
import com.flux.ui.screens.progressBoard.BoardContainer
import com.flux.ui.screens.progressBoard.NewBoardItemSheet
import com.flux.ui.screens.todo.TodoExpandableCard
import com.flux.ui.state.States
import com.flux.ui.theme.completed
import com.flux.ui.theme.failed
import com.flux.ui.theme.pending
import com.flux.ui.viewModel.ViewModels
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import kotlin.collections.plus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(navController: FluxNavigator, baseStates: States, viewModels: ViewModels){
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    val allSpaces = getSpacesList().filter { it.id!=6 }
    val lockedWorkspace = baseStates.workspaceState.allWorkspaces.filter { it.isLocked }.map { it.workspaceId }
    var filterState by remember(baseStates.workspaceState.isLoading) {
        mutableStateOf(
            FilterState(
                selectedWorkspaceIds = baseStates.workspaceState.allWorkspaces
                    .filterNot { lockedWorkspace.contains(it.workspaceId) }
                    .map { it.workspaceId }
                    .toSet(),

                selectedSpacesIds = allSpaces
                    .map { it.id.toString() }
                    .toSet()
            )
        )
    }
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    val selectedWorkspaceIds = baseStates.workspaceState.allWorkspaces
        .filterNot { lockedWorkspace.contains(it.workspaceId) }
        .filter { it.workspaceId in filterState.selectedWorkspaceIds }.map { it.workspaceId }
    val selectedSpaces = allSpaces.filter { it.id.toString() in filterState.selectedSpacesIds }

    val selectedSpace = rememberSaveable { mutableIntStateOf(1) }
    val activeSpace = selectedSpace.intValue.takeIf { id -> selectedSpaces.any { it.id == id } }
        ?: selectedSpaces.firstOrNull()?.id
    val states = baseStates.collectScopedStates(
        viewModels, selectedWorkspaceIds, setOfNotNull(activeSpace),
        loadLabels = activeSpace == 1 || activeSpace == 4
    )
    val notesPreviewMode = states.settings.data.notesPreviewMode
    val radius = states.settings.data.cornerRadius
    val is24HourFormat = states.settings.data.is24HourFormat
    val isMonthlyView = states.settings.data.isCalendarMonthlyView
    val isLoading = baseStates.workspaceState.isLoading || when (activeSpace) {
        1 -> states.notesState.isLoading || states.labelState.isLoading
        2 -> states.todoState.isLoading
        3 -> states.eventState.isAllEventsLoading
        4 -> states.journalState.isLoading || states.labelState.isLoading
        5 -> states.habitState.isLoading
        7 -> states.progressBoardState.isLoading
        else -> false
    }

    val labels = states.labelState.allLabels
        .filterNot { lockedWorkspace.contains(it.workspaceId) }
        .filter { selectedWorkspaceIds.contains(it.workspaceId) }

    val labelMap = remember(labels) { labels.associateBy { it.labelId } }
    var isToolsSheetVisible by remember { mutableStateOf(false) }

    val folders = key(selectedWorkspaceIds, activeSpace) {
        if (activeSpace == 1) {
            remember(selectedWorkspaceIds) { viewModels.notesViewModel.observeFoldersForWorkspaces(selectedWorkspaceIds) }
                .collectAsStateWithLifecycle(initialValue = emptyList()).value
        } else emptyList()
    }
    val matchingFolders = if (query.isNotBlank()) folders.filter { it.name.contains(query, true) } else emptyList()
    val notes = states.notesState.allNotes
        .filter { selectedWorkspaceIds.contains(it.workspaceId) }
        .filter { note ->
            val matchesText = note.title.contains(query, true) || note.description.contains(query, true)
            val matchesLabel = note.labels.any { labelId -> labelMap[labelId]?.value?.contains(query, true) == true }

            matchesText || matchesLabel
        }
        .filterNot { lockedWorkspace.contains(it.workspaceId) }

    val todoLists = states.todoState.allLists
        .filter { selectedWorkspaceIds.contains(it.workspaceId) }
        .filter { it.title.contains(query, ignoreCase = true) || it.items.any { item -> item.value.contains(query, ignoreCase = true) } }
        .filterNot { lockedWorkspace.contains(it.workspaceId) }

    val expandedTODOIds = rememberSaveable { mutableStateOf<Set<String>>(emptySet()) }

    val journals = states.journalState.data
        .filter { selectedWorkspaceIds.contains(it.workspaceId) }
        .filter { entry ->
            val matchesText = entry.text.contains(query, ignoreCase = true)
            val matchesTime = convertMillisToTime(entry.dateTime).contains(query, ignoreCase = true) ||
                    convertMillisToDate(entry.dateTime).contains(query, ignoreCase = true)

            val matchesLabel = entry.labels.any { labelId -> labelMap[labelId]?.value?.contains(query, true) == true }

            matchesText || matchesLabel || matchesTime
        }.filterNot { lockedWorkspace.contains(it.workspaceId) }

    val habits = states.habitState.allHabits
        .filter { selectedWorkspaceIds.contains(it.workspaceId) }
        .filter {
            it.title.contains(query, ignoreCase = true) ||
            it.description.contains(query, ignoreCase = true)
        }.filterNot { lockedWorkspace.contains(it.workspaceId) }

    val searchWindowWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val habitColumns = if (searchWindowWidth >= 700.dp) 2 else 1
    val currentHabits = habits.filter { it.isLive() }
    val pastHabits = habits.filter { !it.isLive() }
    val selectedDate = states.eventState.selectedDate
    val selectedMonth = states.eventState.selectedYearMonth
    val boardItems = states.progressBoardState.allItems
        .filter { selectedWorkspaceIds.contains(it.workspaceId) }
        .filter {
            it.title.contains(query, ignoreCase = true) ||
            convertMillisToDate(it.startDate).contains(query, ignoreCase = true) ||
            convertMillisToDate(it.endDate).contains(query, ignoreCase = true) }
        .filterNot { lockedWorkspace.contains(it.workspaceId) }

    val notStartedItems = boardItems.filter { it.status == 0 }
    val inProgressItems = boardItems.filter { it.status == 1 }
    val completedItems = boardItems.filter { it.status == 2 }
    var selectedProgressBoardItem by remember { mutableStateOf<ProgressBoardModel?>(null) }
    val eventZone = ZoneId.systemDefault()
    val eventDay = LocalDate.ofEpochDay(selectedDate)
    val eventSeries = remember(states.eventState.calendarSeries, selectedWorkspaceIds, lockedWorkspace) {
        states.eventState.calendarSeries.filter {
            it.event.workspaceId in selectedWorkspaceIds && it.event.workspaceId !in lockedWorkspace
        }
    }
    val seriesById = remember(eventSeries) { eventSeries.associateBy { it.event.id } }
    val eventResults = if (selectedSpace.intValue == 3) {
        val monthView = states.settings.data.isCalendarMonthlyView
        val from = if (monthView) selectedMonth.atDay(1) else eventDay
        val until = if (monthView) selectedMonth.plusMonths(1).atDay(1) else eventDay.plusDays(1)
        calendarOccurrences(eventSeries, from, until, eventZone)
    } else TimelineResult()
    val matchingEvents = remember(eventResults, query) {
        eventResults.occurrences.filter {
            it.title.contains(query, ignoreCase = true) || it.description.contains(query, ignoreCase = true)
        }
    }
    fun CalendarOccurrence.onDay(day: LocalDate): Boolean {
        val from = day.atStartOfDay(eventZone).toInstant()
        val until = day.plusDays(1).atStartOfDay(eventZone).toInstant()
        return start < until && (end > from || start == end && start >= from)
    }
    val matchingDayEvents = matchingEvents.filter { it.onDay(eventDay) }
    val monthlyEventCount = remember(matchingEvents, selectedMonth, eventZone) {
        (1..selectedMonth.lengthOfMonth()).associate { number ->
            val day = selectedMonth.atDay(number)
            day to matchingEvents.count { it.onDay(day) }
        }
    }

    val workspacesLabel = stringResource(R.string.workspaces)
    val spacesLabel = stringResource(R.string.spaces)
    var showWorkspaceSelectorDialog by remember { mutableStateOf(false) }
    val notificationPermissionLabel = stringResource(R.string.Notification_Permission)
    val reminderPermissionLabel = stringResource(R.string.Reminder_Permission)

    LaunchedEffect(query) {
        if(query.isNotBlank() && expandedTODOIds.value.isEmpty()){
            expandedTODOIds.value = todoLists.map { it.id }.toSet()
        }
        else if(query.isBlank()) { expandedTODOIds.value = emptySet() }
    }

    LaunchedEffect(selectedSpaces) {
        val availableIds = selectedSpaces.filter { it.id != 6 }.map { it.id }
        if (availableIds.isNotEmpty() && selectedSpace.intValue !in availableIds) {
            selectedSpace.intValue = availableIds.first()
        }
    }

    fun hasOrAppendSpace(workspaceId: String, spaceId: Int){
        val workspaces = baseStates.workspaceState.allWorkspaces
        val selectedWorkspace = workspaces.find { it.workspaceId == workspaceId }
        val currentSpaces = selectedWorkspace!!.selectedSpaces

        if(!currentSpaces.contains(spaceId)){
            val updatedWorkspace = selectedWorkspace.copy(selectedSpaces = currentSpaces.plus(spaceId))
            viewModels.workspaceViewModel.onEvent(WorkspaceEvents.UpsertSpace(updatedWorkspace))
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun navigateToCreateNewSpaceEntry(selectedWorkspaceId: String){
        val newId = UUID.randomUUID().toString()
        val localDate = LocalDate.ofEpochDay(selectedDate)
        val currentTime = LocalTime.now()
        val zonedDateTime = ZonedDateTime.of(localDate, currentTime, ZoneId.systemDefault())
        val selectedDateMillis = zonedDateTime.toInstant().toEpochMilli()

        hasOrAppendSpace(selectedWorkspaceId, selectedSpace.intValue)

        when(selectedSpace.intValue){
            1-> navController.navigate(NavRoutes.NoteDetails.withArgs(selectedWorkspaceId, newId))
            2-> navController.navigate(NavRoutes.NewTodoList.withArgs(selectedWorkspaceId, newId))
            3-> navController.navigate(NavRoutes.NewEvent.withArgs(selectedWorkspaceId, "new", selectedDateMillis))
            4-> navController.navigate(NavRoutes.EditJournal.withArgs(selectedWorkspaceId, newId, System.currentTimeMillis()))
            5-> {
                if (!canScheduleReminder(context)) {
                    Toast.makeText(context, reminderPermissionLabel, Toast.LENGTH_SHORT).show()
                    requestExactAlarmPermission(context)
                }
                if (!isNotificationPermissionGranted(context)) {
                    Toast.makeText(context, notificationPermissionLabel, Toast.LENGTH_SHORT).show()
                    openAppNotificationSettings(context)
                }
                if (canScheduleReminder(context) && isNotificationPermissionGranted(context)) {
                    navController.navigate(NavRoutes.NewHabit.withArgs(selectedSpace, newId))
                }
            }
            7-> navController.navigate(NavRoutes.NewProgressItem.withArgs(selectedWorkspaceId, newId))
            else -> {}
        }

        showWorkspaceSelectorDialog = false
    }

    if(showWorkspaceSelectorDialog){
        SelectWorkspaceDialog(
            workspaces = baseStates.workspaceState.allWorkspaces,
            onDismiss = { showWorkspaceSelectorDialog = false },
            onConfirm = {
                navigateToCreateNewSpaceEntry(it)
                showWorkspaceSelectorDialog = false
            }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        topBar = {
            GeneralSearchBar(
                leadingIcon = Icons.Default.Search,
                trailingIcon = Icons.Default.FilterList,
                textFieldState = TextFieldState(query),
                onSearch = { query = it },
                onAddClicked = { showWorkspaceSelectorDialog = true },
                onTrailingIconClicked = { isToolsSheetVisible=true },
                onCloseClicked = { query = "" }
            )
        }
    ) { innerPadding ->
        Box(Modifier
            .fillMaxSize()
            .padding(innerPadding)) {
            when {
                isLoading -> Loader()
                else -> {
                    LazyColumn(
                        Modifier
                            .fillMaxSize()
                            .readableWidth(maxWidth = 1060.dp, compactGutter = 12.dp),
                        contentPadding = PaddingValues(
                            top = 16.dp,
                            bottom = 112.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if(selectedSpaces.isEmpty()){ item { EmptyData() } }
                        else {
                            item {
                                LazyRow(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    items(selectedSpaces){ space->
                                        FilterChip(
                                            onClick = { selectedSpace.intValue = space.id },
                                            label = { Text(space.title, style = MaterialTheme.typography.labelLarge) },
                                            selected = selectedSpace.intValue == space.id,
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = if (selectedSpace.intValue == space.id) Icons.Filled.Done else space.icon,
                                                    contentDescription = "Done icon",
                                                    modifier = Modifier.size(FilterChipDefaults.IconSize)
                                                )
                                            },
                                        )
                                    }
                                }
                            }

                            when(selectedSpace.intValue) {
                                1 -> {
                                    items(matchingFolders, key = { "folder:" + it.id }) { folder ->
                                        val path = folderPath(folders, folder.id).joinToString(" / ") { it.name }
                                        ListItem(
                                            headlineContent = { Text(path) },
                                            leadingContent = { Icon(Icons.Default.Folder, null) },
                                            modifier = Modifier.clickable {
                                                navController.navigate(NavRoutes.WorkspaceHome.withArgs(folder.workspaceId) + "?spaceId=1")
                                                navController.setResult("openNoteFolder:${folder.workspaceId}", folder.id)
                                            }
                                        )
                                    }
                                    if (notes.isEmpty() && matchingFolders.isEmpty()) item { EmptyData() }
                                    searchedNotes(navController, notesPreviewMode, radius, notes, labels, folders)
                                }
                                2 -> searchedTodo(navController, radius, context, expandedTODOIds.value, todoLists, { id->
                                    val todoItem = todoLists.first { it.id == id }
                                    val workspaceId = todoItem.workspaceId

                                    if(todoItem.recurrence is RecurrenceRule.NONE){
                                        expandedTODOIds.value =
                                            if (id in expandedTODOIds.value) expandedTODOIds.value - id
                                            else expandedTODOIds.value + id
                                    }
                                    else{ navController.navigate(NavRoutes.TodoDetail.withArgs(workspaceId, id)) }
                                }, viewModels.todoViewModel::onEvent)
                                3 -> searchedEvent(navController, radius, is24HourFormat,matchingDayEvents, seriesById, states.eventState.calendarCompletions, eventResults.isLoading, selectedDate, selectedMonth, isMonthlyView, monthlyEventCount, viewModels.eventViewModel::onEvent)
                                4 -> searchedJournal(navController, radius, journals, labels)
                                5 -> searchedHabits(navController, radius, is24HourFormat, currentHabits, pastHabits, states.habitState.allInstances, viewModels.habitViewModel::onEvent, habitColumns)
                                7 -> searchedProgressBoard(navController, radius, notStartedItems, inProgressItems, completedItems)
                                else -> {}
                            }
                        }
                    }
                    WorkspaceFloatingToolbar(
                        navController = navController,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                    )
                }
            }
        }
    }

    selectedProgressBoardItem?.let { item ->
        NewBoardItemSheet(
            true,
            sheetState,
            item,
            { selectedProgressBoardItem = null },
            { viewModels.progressBoardViewModel.onEvent(ProgressBoardEvents.UpsertProgressItem(it)) }
        ) { viewModels.progressBoardViewModel.onEvent(ProgressBoardEvents.DeleteProgressItem(it)) }
    }

    if(isToolsSheetVisible){
        FilterSheet(
            filterState,
            baseStates.workspaceState.allWorkspaces.filterNot { lockedWorkspace.contains(it.workspaceId) },
            allSpaces,
            sheetState,
            { isToolsSheetVisible=false }
        ) { map ->

            filterState = FilterState(
                selectedWorkspaceIds = map[workspacesLabel] ?: emptySet(),
                selectedSpacesIds = map[spacesLabel] ?: emptySet()
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
fun LazyListScope.searchedNotes(
    navController: FluxNavigator,
    notesPreviewMode: Int,
    radius: Int,
    notes: List<NotesModel>,
    labels: List<LabelModel>,
    folders: List<NoteFolder>
) {
    items(notes, key = { it.notesId }) { note ->
        Column {
            val path = folderPath(folders, note.folderId).joinToString(" / ") { it.name }
            if (path.isNotEmpty()) Text(path, style = MaterialTheme.typography.labelSmall)
            NotesPreviewCard(
                radius = radius,
                isSelected = false,
                note = note,
                notesPreviewMode = notesPreviewMode,
                labels = labels.filter { note.labels.contains(it.labelId) }.map { it.value },
                onClick = { navController.navigate(NavRoutes.NoteDetails.withArgs(note.workspaceId, note.notesId)) },
                onLongPressed = {
                    navController.navigate(NavRoutes.WorkspaceHome.withArgs(note.workspaceId) + "?spaceId=1")
                    navController.setResult("openNoteFolder:${note.workspaceId}", note.folderId)
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
fun LazyListScope.searchedJournal(navController: FluxNavigator, radius: Int, allEntries: List<JournalModel>, labels: List<LabelModel>){
    if(allEntries.isEmpty()) item { EmptyData() }
    items(allEntries, key = { it.journalId }) { journal ->
        JournalCardHeader(convertMillisToDate(journal.dateTime) + ", " + convertMillisToTime(journal.dateTime))
        Row(modifier = Modifier.height(IntrinsicSize.Min)) {
            TimelineBody(isLast = false)
            JournalPreview(
                radius,
                journal.text,
                labels.filter { journal.labels.contains(it.labelId) },{
                    navController.navigate(
                        NavRoutes.EditJournal.withArgs(
                            journal.workspaceId,
                            journal.journalId,
                            0L
                        )
                    )
                }) {
                navController.navigate(NavRoutes.WorkspaceHome.withArgs(journal.workspaceId) + "?spaceId=4")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
fun LazyListScope.searchedHabits(
    navController: FluxNavigator,
    radius: Int,
    is24HourFormat: Boolean,
    currentHabits: List<HabitModel>,
    pastHabits: List<HabitModel>,
    instances: List<HabitInstanceModel>,
    onEvent: (HabitEvents) -> Unit,
    columns: Int
) {
    if((currentHabits+pastHabits).isEmpty())  item { EmptyData() }
    items(currentHabits.chunked(columns), key = { row -> "current:" + row.first().workspaceId + ":" + row.first().id }) { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            row.forEach { habit ->
                androidx.compose.runtime.key(habit.workspaceId, habit.id) {
                    Box(Modifier.weight(1f)) {
        val habitInstances = instances.filter { it.habitId == habit.id }
        HabitPreviewCard(
            radius = radius,
            habit = habit,
            is24HourFormat = is24HourFormat,
            instances = habitInstances,
            onClick = { date ->
                if (habit.isTimed) {
                    navController.navigate(NavRoutes.HabitDetails.withArgs(habit.workspaceId, habit.id))
                } else if (isDateAllowedForHabit(habit.recurrence, date)) {
                    val oldInstance = habitInstances.find { it.instanceDate == date }
                    val count = if(habit.isCounted){
                        if(oldInstance!=null) oldInstance.count+1
                        else 1
                    } else 0

                    val newInstance = HabitInstanceModel(
                        instanceDate = date,
                        habitId = habit.id,
                        workspaceId = habit.workspaceId,
                        count = count
                    )
                    onEvent(HabitEvents.UpdateInstance(newInstance, habit.habitConfig))
                }
            },
            onLongPressed = { navController.navigate(NavRoutes.WorkspaceHome.withArgs(habit.workspaceId) + "?spaceId=5") },
            onAnalyticsClicked = { navController.navigate(NavRoutes.HabitDetails.withArgs(habit.workspaceId, habit.id)) }
        )
                    }
                }
            }
            if (columns == 2 && row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
    if(pastHabits.isNotEmpty()) {
        item {
            Text(
                stringResource(R.string.past_habits),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }
    }
    items(pastHabits.chunked(columns), key = { row -> "past:" + row.first().workspaceId + ":" + row.first().id }) { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            row.forEach { habit ->
                androidx.compose.runtime.key(habit.workspaceId, habit.id) {
                    Box(Modifier.weight(1f)) {
        val habitInstances = instances.filter { it.habitId == habit.id }
        HabitPreviewCard (
            radius = radius,
            is24HourFormat = is24HourFormat,
            habit = habit,
            instances = habitInstances,
            onClick = {},
            onLongPressed = { navController.navigate(NavRoutes.WorkspaceHome.withArgs(habit.workspaceId) + "?spaceId=5") },
            onAnalyticsClicked = {
                navController.navigate(
                    NavRoutes.HabitDetails.withArgs(
                        habit.workspaceId,
                        habit.id
                    )
                )
            }
        )
                    }
                }
            }
            if (columns == 2 && row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
fun LazyListScope.searchedEvent(
    navController: FluxNavigator,
    radius: Int,
    is24HourFormat: Boolean,
    occurrences: List<CalendarOccurrence>,
    seriesById: Map<String, ImportedCalendarSeries>,
    completions: Set<EventCompletionEntity>,
    loading: Boolean,
    selectedDate: Long,
    selectedMonth: YearMonth,
    isMonthlyView: Boolean,
    monthlyEventCount: Map<LocalDate, Int>,
    onEvent: (TaskEvents) -> Unit
) {
    if (isMonthlyView) {
        item {
            MonthlyViewCalendar(
                selectedMonth, selectedDate, monthlyEventCount,
                onMonthChange = { onEvent(TaskEvents.ChangeMonth(it)) },
                onDateChange = { onEvent(TaskEvents.ChangeDate(it)) }
            )
        }
    } else {
        item {
            DailyViewCalendar(selectedMonth, selectedDate, { onEvent(TaskEvents.ChangeDate(it))}){
                onEvent(TaskEvents.ChangeMonth(it) )
            }
        }
    }

    if (loading) {
        item { Loader(Modifier.fillMaxWidth().height(96.dp)) }
    } else if (occurrences.isEmpty()) {
        item { EmptyData() }
    }
    items(occurrences, key = { "event:${it.eventId}:${it.occurrenceKey}" }) { occurrence ->
        val series = seriesById[occurrence.eventId] ?: return@items
        val workspaceId = series.event.workspaceId
        val pending = EventCompletionEntity(occurrence.eventId, occurrence.occurrenceKey) !in completions
        EventCard(
            radius = radius,
            is24HourFormat = is24HourFormat,
            isPending = pending,
            title = occurrence.title,
            repeat = RecurrenceRule.NONE,
            startDateTime = occurrence.start.toEpochMilli(),
            onChangeStatus = {
                onEvent(TaskEvents.ToggleCalendarCompletion(occurrence.eventId, occurrence.occurrenceKey, selectedDate, pending))
            },
            onClick = {
                val route = NavRoutes.EventDetails.withArgs(workspaceId, occurrence.eventId, selectedDate)
                navController.navigate(route + "?occurrenceKey=" + Uri.encode(occurrence.occurrenceKey))
            },
            onLongPressed = { navController.navigate(NavRoutes.WorkspaceHome.withArgs(workspaceId) + "?spaceId=3") },
            occurrence = occurrence,
            series = series
        )
        Spacer(Modifier.height(8.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
fun LazyListScope.searchedProgressBoard(
    navController: FluxNavigator,
    radius: Int,
    notStartedItems: List<ProgressBoardModel>,
    inProgressItems: List<ProgressBoardModel>,
    completedItems: List<ProgressBoardModel>
) {
    item(key = "progress-status-results") {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wide = maxWidth >= 600.dp
            val laneWidth = ((maxWidth - 24.dp) / 3).coerceAtLeast(220.dp)
            val openItem: (ProgressBoardModel) -> Unit = {
                navController.navigate(NavRoutes.NewProgressItem.withArgs(it.workspaceId, it.itemId))
            }
            val openWorkspace: (ProgressBoardModel) -> Unit = {
                navController.navigate(NavRoutes.WorkspaceHome.withArgs(it.workspaceId) + "?spaceId=7")
            }
            if (wide) {
                if (notStartedItems.isEmpty() && inProgressItems.isEmpty() && completedItems.isEmpty()) {
                    EmptyData()
                } else {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        if (notStartedItems.isNotEmpty()) {
                            BoardContainer(failed, stringResource(R.string.not_started), radius, notStartedItems,
                                onClick = openItem, modifier = Modifier.width(laneWidth), onLongPressed = openWorkspace)
                        }
                        if (inProgressItems.isNotEmpty()) {
                            BoardContainer(pending, stringResource(R.string.in_progress), radius, inProgressItems,
                                onClick = openItem, modifier = Modifier.width(laneWidth), onLongPressed = openWorkspace)
                        }
                        if (completedItems.isNotEmpty()) {
                            BoardContainer(completed, stringResource(R.string.Completed), radius, completedItems,
                                onClick = openItem, modifier = Modifier.width(laneWidth), onLongPressed = openWorkspace)
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (notStartedItems.isNotEmpty()) {
                        BoardContainer(failed, stringResource(R.string.not_started), radius, notStartedItems,
                            onClick = openItem, onLongPressed = openWorkspace)
                    }
                    if (inProgressItems.isNotEmpty()) {
                        BoardContainer(pending, stringResource(R.string.in_progress), radius, inProgressItems,
                            onClick = openItem, onLongPressed = openWorkspace)
                    }
                    if (completedItems.isNotEmpty()) {
                        BoardContainer(completed, stringResource(R.string.Completed), radius, completedItems,
                            onClick = openItem, onLongPressed = openWorkspace)
                    }
                    if (notStartedItems.isEmpty() && inProgressItems.isEmpty() && completedItems.isEmpty()) {
                        EmptyData()
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
fun LazyListScope.searchedTodo(
    navController: FluxNavigator,
    radius: Int,
    context: Context,
    expandedTODOIds: Set<String>,
    todoList: List<TodoModel>,
    onExpandToggle: (String) -> Unit,
    onEvent: (TodoEvents) -> Unit
) {
    if(todoList.isEmpty()) item { EmptyData() }
    items(todoList, key = { it.id }) { todoItem ->
        TodoExpandableCard(
            navController = navController,
            radius = radius,
            item = todoItem,
            context = context,
            workspaceId = todoItem.workspaceId,
            isExpanded = todoItem.id in expandedTODOIds,
            onExpandToggle = onExpandToggle,
            onTodoEvents = onEvent,
            isReordering = false,
            onLongPressed = { navController.navigate(NavRoutes.WorkspaceHome.withArgs(todoItem.workspaceId) + "?spaceId=2") },
        )
    }
}

fun buildSearchFilterCategories(context: Context, workspaces: List<WorkspaceModel>, spaces: List<Space>): List<SearchFilterCategory> {
    return listOf(
        SearchFilterCategory(
            name = context.getString(R.string.workspaces),
            options = workspaces.map { SearchFilterOption(it.workspaceId, it.title) },
            type = SelectionType.MULTIPLE
        ),
        SearchFilterCategory(
            name = context.getString(R.string.spaces),
            options = spaces.map { SearchFilterOption(it.id.toString(), it.title) },
            type = SelectionType.MULTIPLE
        )
    )
}

data class FilterState(
    val selectedWorkspaceIds: Set<String>,
    val selectedSpacesIds: Set<String>
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilterSheet(
    filterState: FilterState,
    workspaces: List<WorkspaceModel>,
    spaces: List<Space>,
    sheetState: SheetState,
    onDismiss: () -> Unit = {},
    onApply: (Map<String, Set<String>>) -> Unit
) {
    val context = LocalContext.current
    val windowInfo = LocalWindowInfo.current
    val density = LocalDensity.current
    val maxHeight = with(density) { windowInfo.containerSize.height.toDp() } * 0.4f
    val categories = remember(workspaces, spaces) {
        buildSearchFilterCategories(context, workspaces, spaces)
    }
    val workspacesLabel = stringResource(R.string.workspaces)
    val spacesLabel = stringResource(R.string.spaces)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        // key resets all remembered state whenever filterState changes
        key(filterState) {
            var selectedCategory by remember { mutableStateOf(categories.first()) }

            val multiSelections = remember {
                mutableStateMapOf<String, SnapshotStateList<String>>().apply {
                    categories.forEach { category ->
                        val selected = when (category.name) {
                            workspacesLabel -> filterState.selectedWorkspaceIds
                            spacesLabel     -> filterState.selectedSpacesIds
                            else         -> emptySet()
                        }
                        put(category.name, mutableStateListOf<String>().apply { addAll(selected) })
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .padding(top = 8.dp)
            ) {
                Row(modifier = Modifier.weight(1f)) {
                    // LEFT PANEL
                    LazyColumn(
                        modifier = Modifier
                            .width(150.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        items(categories) { category ->
                            CategoryRow(
                                label = category.name,
                                isSelected = category.name == selectedCategory.name,
                                onClick = { selectedCategory = category }
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .width(0.5.dp)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.onSurface)
                    )

                    // RIGHT PANEL
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        if (selectedCategory.options.isEmpty()) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    contentAlignment = Alignment.Center
                                ) { Text(stringResource(R.string.no_options_available)) }
                            }
                        }

                        items(selectedCategory.options) { option ->
                            when (selectedCategory.type) {
                                SelectionType.MULTIPLE -> {
                                    val list = multiSelections[selectedCategory.name] ?: return@items
                                    val isSelected = option.id in list
                                    MultiOptionRow(
                                        label = option.label,
                                        isSelected = isSelected,
                                        onClick = {
                                            if (isSelected) list.remove(option.id)
                                            else list.add(option.id)
                                        }
                                    )
                                }
                                else -> {}
                            }
                        }
                    }
                }

                HorizontalDivider()

                // FOOTER
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            categories.forEach { category ->
                                val list = multiSelections[category.name] ?: return@forEach
                                list.clear()
                                list.addAll(category.options.map { it.id })
                            }
                        }
                    ) { Text(stringResource(R.string.reset)) }

                    Button(
                        modifier = Modifier.weight(2f),
                        onClick = {
                            onApply(multiSelections.mapValues { it.value.toSet() })
                            onDismiss()
                        }
                    ) { Text(stringResource(R.string.Confirm)) }
                }

                Spacer(Modifier.navigationBarsPadding())
            }
        }
    }
}
