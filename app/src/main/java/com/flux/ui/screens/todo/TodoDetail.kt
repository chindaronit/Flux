package com.flux.ui.screens.todo

import com.flux.ui.common.readableWidth
import android.app.Activity
import android.webkit.WebView
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.flux.navigation.FluxNavigator
import com.flux.data.model.TodoModel
import com.flux.ui.common.DeleteAlert
import com.flux.ui.common.DetailTabs
import com.flux.ui.events.TodoEvents
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.flux.R
import com.flux.data.model.JournalModel
import com.flux.data.model.NotesModel
import com.flux.data.model.RecurrenceRule
import com.flux.data.model.TodoInstance
import com.flux.data.model.WorkspaceModel
import com.flux.data.model.toHtml
import com.flux.data.model.toMarkdown
import com.flux.data.model.toMarkdownContent
import com.flux.navigation.NavRoutes
import com.flux.other.shared.ConvertType
import com.flux.other.shared.DataCopyType
import com.flux.other.shared.printPdf
import com.flux.other.shared.shareTodo
import com.flux.ui.common.DataCopyDialog
import com.flux.ui.common.TodoDropdownMenu
import com.flux.ui.events.JournalEvents
import com.flux.ui.events.NotesEvents
import com.flux.ui.events.WorkspaceEvents
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import com.flux.ui.screens.notes.ShareDialog

@Composable
fun TodoDetail(
    navController: FluxNavigator,
    radius: Int,
    list: TodoModel,
    workspaces: List<WorkspaceModel>,
    instances: List<TodoInstance>,
    workspaceId: String,
    onTodoEvents: (TodoEvents) -> Unit,
    onNotesEvents: (NotesEvents) -> Unit,
    onJournalEvents: (JournalEvents) -> Unit,
    onWorkspaceEvents: (WorkspaceEvents) -> Unit
) {
    val today = LocalDate.now()
    val todayEpoch = today.toEpochDay()
    val startDate = Instant.ofEpochMilli(list.startDateTime).atZone(ZoneId.systemDefault()).toLocalDate()
    var selectedEpoch by rememberSaveable(list.id) { mutableStateOf(todayEpoch) }
    val selectedDate = LocalDate.ofEpochDay(selectedEpoch)
    var calendarExpanded by rememberSaveable(list.id) { mutableStateOf(false) }
    val context = LocalContext.current
    val currentWorkspace = workspaces.find { it.workspaceId == workspaceId }
    val isReminderOn = list.recurrence is RecurrenceRule.Weekly
    var showDetails by rememberSaveable(list.id) { mutableStateOf(false) }
    val checklistScroll = rememberLazyListState()
    val detailsScroll = rememberLazyListState()
    var showShareDialog by remember { mutableStateOf(false) }
    var showConvertDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showDataCopyDialog by remember { mutableStateOf(false) }
    val todayInstance = instances.find { it.instanceDate == todayEpoch }
    val cloneString = stringResource(R.string.clone_created_successfully)
    val contentCopiedString = stringResource(R.string.content_copied)
    val contentMovedString = stringResource(R.string.content_moved)
    val successString = stringResource(R.string.success)

    val webView = WebView(context)
    webView.settings.javaScriptEnabled = false

    webView.loadDataWithBaseURL(
        null,
        if(isReminderOn) todayInstance?.toHtml(list.title) ?: list.toHtml() else list.toHtml(),
        "text/html",
        "UTF-8",
        null
    )

    if (showDeleteDialog) {
        DeleteAlert(
            { showDeleteDialog = false },
            {
                onTodoEvents(TodoEvents.DeleteList(context,list))
                navController.popBackStack()
                showDeleteDialog = false
            }
        )
    }

    fun isAllowed(epochDay: Long): Boolean {
        val localDate = LocalDate.ofEpochDay(epochDay)
        // Convert to Monday=0, Tuesday=1, ..., Sunday=6 format
        val dayOfWeek = (localDate.dayOfWeek.value + 6) % 7
        return localDate >= startDate && dayOfWeek in (list.recurrence as RecurrenceRule.Weekly).daysOfWeek
    }

    LaunchedEffect(list.id, list.recurrence, todayInstance) {
        if(isReminderOn && isAllowed(todayEpoch) && todayInstance == null){
            onTodoEvents(TodoEvents.CreateInstance(list.id, workspaceId))
        }
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        topBar = {
            CenterAlignedTopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(MaterialTheme.colorScheme.surfaceContainerLow),
                title = {
                    DetailTabs(
                        firstIcon = Icons.Default.Checklist,
                        firstLabel = stringResource(R.string.list_items),
                        secondIcon = Icons.Default.Analytics,
                        secondLabel = stringResource(R.string.todo_details_tab),
                        secondSelected = showDetails,
                        onSelect = { showDetails = it }
                    )
                },
                navigationIcon = {
                    IconButton({ navController.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Default.ArrowBack, null)
                    }
                },
                actions = {
                    IconButton({ navController.navigate(NavRoutes.NewTodoList.withArgs(workspaceId, list.id)) }) {
                        Icon(Icons.Default.Edit, null)
                    }

                    TodoDropdownMenu(
                        (isReminderOn && isAllowed(todayEpoch) && todayInstance!=null) || !isReminderOn,
                        { showShareDialog = true },
                        { printPdf(context as Activity, webView, list.title) },
                        {
                            onTodoEvents(TodoEvents.UpsertList(context, false,TodoModel(items = list.items, recurrence = list.recurrence, workspaceId = list.workspaceId, title = "Clone ${list.title}")))
                            Toast.makeText(context, cloneString, Toast.LENGTH_SHORT).show()
                        },
                        { showDataCopyDialog = true },
                        { showConvertDialog = true },
                        { showDeleteDialog = true}
                    )
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            Modifier.padding(innerPadding).readableWidth(maxWidth = 1040.dp).padding(16.dp).fillMaxWidth(),
            state = if (showDetails) detailsScroll else checklistScroll,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (showDetails) {
                item { TodoDetailedInfo(radius, list, isReminderOn, isReminderOn && isAllowed(todayEpoch), todayInstance) }
                if (isReminderOn) {
                    item { ItemConsistencyCard(radius, list, instances) }
                    item { WeeklyTodoAnalytics(radius, instances) }
                    item { TodoWeeklyProgressChart(radius, instances) }
                    item { MonthlyHabitAnalyticsCard(radius, list, instances) }
                    item { TodoHeatMap(radius, list, instances) }
                }
            } else if (isReminderOn) {
                val selectedInstance = instances.find { it.instanceDate == selectedEpoch }
                item {
                    TodoCalendarCard(radius, selectedDate, today, startDate, instances,
                        isScheduled = { isAllowed(it.toEpochDay()) },
                        expanded = calendarExpanded,
                        onExpand = { calendarExpanded = !calendarExpanded },
                        onSelect = { selectedEpoch = it.toEpochDay(); calendarExpanded = false })
                }
                if (!isAllowed(selectedEpoch)) {
                    item { TodoNotScheduled(selectedDate == today, calendarExpanded) { calendarExpanded = true } }
                } else if (selectedInstance == null) {
                    item {
                        Text(
                            stringResource(R.string.no_checklist_for_date),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                } else {
                    items(selectedInstance.items, key = { it.id }) { todoItem ->
                        MaterialListItem(todoItem = todoItem) {
                            onTodoEvents(TodoEvents.UpsertInstance(selectedInstance.copy(
                                items = selectedInstance.items.map {
                                    if (it.id == todoItem.id) it.copy(isChecked = !it.isChecked) else it
                                }
                            )))
                        }
                    }
                }
            } else {
                items(list.items, key = { it.id }) { todoItem ->
                    MaterialListItem(todoItem = todoItem) {
                        val updatedItems = list.items.map {
                            if (it.id == todoItem.id) it.copy(isChecked = !it.isChecked) else it
                        }
                        onTodoEvents(TodoEvents.UpsertList(context, false, list.copy(items = updatedItems)))
                    }
                }
            }
        }
    }

    if (showShareDialog) {
        ShareDialog(true, {
            shareTodo(
                context = context,
                exportType = it,
                list = list,
                readWebView = webView
            )
            showShareDialog = false
        }) { showShareDialog = false }
    }

    if(showDataCopyDialog){
        DataCopyDialog(
            workspaces.filterNot { it.workspaceId == workspaceId },
            { dataCopyType, selectedWorkspaces ->
                if(selectedWorkspaces.isEmpty()) return@DataCopyDialog
                when(dataCopyType){
                    DataCopyType.COPY -> {
                        selectedWorkspaces.forEach { workspace ->
                            if(!workspace.selectedSpaces.contains(2)){
                                onWorkspaceEvents(WorkspaceEvents.UpsertSpace(workspace.copy(selectedSpaces = workspace.selectedSpaces + 2)))
                            }
                            onTodoEvents(TodoEvents.UpsertList(context, false,TodoModel(items = list.items, recurrence = list.recurrence, workspaceId = workspace.workspaceId, title = list.title)))
                        }

                        Toast.makeText(context, contentCopiedString, Toast.LENGTH_SHORT).show()
                    }
                    DataCopyType.MOVE -> {
                        selectedWorkspaces.forEach { workspace ->
                            if(!workspace.selectedSpaces.contains(2)){
                                onWorkspaceEvents(WorkspaceEvents.UpsertSpace(workspace.copy(selectedSpaces = workspace.selectedSpaces + 2)))
                            }
                            onTodoEvents(TodoEvents.UpsertList(context, false,TodoModel(items = list.items, recurrence = list.recurrence, workspaceId = workspace.workspaceId, title = list.title)))
                        }

                        navController.popBackStack()
                        Toast.makeText(context, contentMovedString, Toast.LENGTH_SHORT).show()
                        onTodoEvents(TodoEvents.DeleteList(context, list))
                    }
                }
            }
        ) { showDataCopyDialog = false }
    }

    if(showConvertDialog){
        ConvertTODODialog ({
            when(it){
                ConvertType.NOTE -> {
                    if(!currentWorkspace!!.selectedSpaces.contains(1)){
                        val newSelectedSpaces = currentWorkspace.selectedSpaces + 1
                        onWorkspaceEvents(WorkspaceEvents.UpsertSpace(currentWorkspace.copy(selectedSpaces = newSelectedSpaces)))
                    }

                    onNotesEvents(
                        NotesEvents.UpsertNote(
                            NotesModel(
                                title = list.title,
                                description = list.toMarkdownContent(),
                                workspaceId = list.workspaceId
                            )
                        )
                    )
                    navController.popBackStack()
                    onTodoEvents(TodoEvents.DeleteList(context,list))
                }
                ConvertType.JOURNAL -> {
                    if(!currentWorkspace!!.selectedSpaces.contains(4)){
                        val newSelectedSpaces = currentWorkspace.selectedSpaces + 4
                        onWorkspaceEvents(WorkspaceEvents.UpsertSpace(currentWorkspace.copy(selectedSpaces = newSelectedSpaces)))
                    }

                    onJournalEvents(
                        JournalEvents.UpsertEntry(
                            JournalModel(
                                text = list.toMarkdown(),
                                workspaceId = list.workspaceId
                            )
                        )
                    )

                    navController.popBackStack()
                    onTodoEvents(TodoEvents.DeleteList(context,list))
                }
                else -> {}
            }

            Toast.makeText(context, successString, Toast.LENGTH_SHORT).show()
            showConvertDialog=false
        }) {
            showConvertDialog=false
        }
    }
}