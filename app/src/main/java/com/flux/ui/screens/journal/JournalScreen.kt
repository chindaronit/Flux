package com.flux.ui.screens.journal

import com.flux.ui.common.workspaceContentWidth
import java.time.ZonedDateTime
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.CalendarViewMonth
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Create
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.flux.navigation.FluxNavigator
import com.flux.ui.common.SpaceFabMenu
import com.flux.R
import com.flux.data.model.JournalModel
import com.flux.data.model.LabelModel
import com.flux.data.model.WorkspaceModel
import com.flux.navigation.Loader
import com.flux.navigation.NavRoutes
import com.flux.ui.common.EmptyData
import com.flux.ui.common.SpaceSearchBar
import com.flux.ui.common.SpaceTopBar
import com.flux.ui.common.SpacesMenu
import com.flux.ui.common.convertMillisToDate
import com.flux.ui.common.convertMillisToTime
import com.flux.ui.events.JournalEvents
import com.flux.ui.screens.workspaces.SpacesToolBar
import com.flux.ui.screens.events.MonthlyViewCalendar
import com.flux.ui.state.JournalState
import com.flux.ui.state.Settings
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID

data class FilterState(
    val sort: String? = null,
    val selectedDate: Long? = null,
    val selectedLabelIds: Set<String> = emptySet()
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JournalScreen(
    navController: FluxNavigator,
    state: JournalState,
    settings: Settings,
    workspace: WorkspaceModel,
    allLabels: List<LabelModel>,
    onShowSpaceBottomSheet: () -> Unit,
    onSpaceChange: (Int) -> Unit,
    onAddCover: () -> Unit,
    onRemoveCover: () -> Unit,
    onDeleteWorkspace: () -> Unit,
    onToggleLock: () -> Unit,
    onEvent: (JournalEvents) -> Unit
){
    val workspaceId = workspace.workspaceId
    val isLoading = state.isLoading
    val is24HoursFormat = settings.data.is24HourFormat
    val radius = settings.data.cornerRadius
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var showSpacesMenu by rememberSaveable { mutableStateOf(false) }
    var showSearchBar by rememberSaveable { mutableStateOf(false) }
    var isToolsSheetVisible by rememberSaveable { mutableStateOf(false) }
    var isActionButtonExpanded by rememberSaveable { mutableStateOf(false) }
    val importSuccess = stringResource(R.string.import_success)
    val importFailed = stringResource(R.string.import_failed)
    val futureDateNotAllowed = stringResource(R.string.future_journal_entries_not_allowed)
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var filterState by remember { mutableStateOf(FilterState()) }
    var showMonth by rememberSaveable(workspaceId) { mutableStateOf(false) }
    var selectedDay by rememberSaveable(workspaceId) { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    val selectedDate = LocalDate.ofEpochDay(selectedDay)
    val selectedMonth = YearMonth.from(selectedDate)
    val labelMap = remember(allLabels) { allLabels.associateBy { it.labelId } }
    val sortByLabel = stringResource(R.string.sort_by)
    val labelName = stringResource(R.string.labels)

    val filteredEntries = state.data
        .filter { it.workspaceId==workspaceId }
        // 🔍 Search
        .filter { entry ->
            val matchesText = entry.text.contains(query, ignoreCase = true)
            val matchesTime = convertMillisToTime(entry.dateTime).contains(query, ignoreCase = true) ||
                    convertMillisToDate(entry.dateTime).contains(query, ignoreCase = true)

            val matchesLabel =
                entry.labels.any { labelId ->
                    labelMap[labelId]?.value
                        ?.contains(query, true) == true
                }

            matchesText || matchesLabel || matchesTime
        }

        // 🏷 Label filter
        .let { entry ->
            if (filterState.selectedLabelIds.isEmpty()) entry
            else entry.filter { e ->
                e.labels.any { it in filterState.selectedLabelIds }
            }
        }

        // 🔄 Sorting
        .let { entries ->
            when (filterState.sort) {
                "latest" -> entries.sortedByDescending { it.dateTime }
                "oldest" -> entries.sortedBy { it.dateTime }
                else -> entries
            }
        }

    val monthlyCounts = remember(filteredEntries) {
        filteredEntries.groupingBy { entry ->
            Instant.ofEpochMilli(entry.dateTime).atZone(ZoneId.systemDefault()).toLocalDate()
        }.eachCount()
    }
    val allEntries = if (showMonth) {
        filteredEntries.filter { entry ->
            Instant.ofEpochMilli(entry.dateTime).atZone(ZoneId.systemDefault()).toLocalDate() == selectedDate
        }
    } else filteredEntries
        .let { list ->
            filterState.selectedDate?.let { selected ->
                val zone = ZoneId.systemDefault()

                val selectedDay = Instant.ofEpochMilli(selected)
                    .atZone(zone)
                    .toLocalDate()
                    .toEpochDay()

                list.filter { item ->
                    val itemDay = Instant.ofEpochMilli(item.dateTime)
                        .atZone(zone)
                        .toLocalDate()
                        .toEpochDay()

                    itemDay == selectedDay
                }
            } ?: list
        }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            try {
                val contentResolver = context.contentResolver
                val inputStream = contentResolver.openInputStream(uri)
                val content = inputStream?.bufferedReader()?.use { it.readText() } ?: ""

                // Create a new note
                val newEntry = JournalModel(
                    text = content,
                    workspaceId = workspaceId,
                    dateTime = System.currentTimeMillis()
                )

                onEvent(JournalEvents.UpsertEntry(newEntry))
                Toast.makeText(context, importSuccess, Toast.LENGTH_SHORT).show()

            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(context, importFailed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        topBar = {
            SpaceTopBar(
                scrollBehavior = scrollBehavior,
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
                        importLauncher.launch(arrayOf("text/markdown", "text/plain"))
                    },
                    icon = { Icon(Icons.Outlined.Download, contentDescription = null) },
                    text = { Text(stringResource(R.string.Import)) }
                )
                FloatingActionButtonMenuItem(
                    onClick = {
                        isActionButtonExpanded = false
                        val now = ZonedDateTime.now()
                        if (showMonth && selectedDate.isAfter(now.toLocalDate())) {
                            Toast.makeText(context, futureDateNotAllowed, Toast.LENGTH_SHORT).show()
                        } else {
                            val dateTime = if (showMonth) {
                                selectedDate.atTime(now.toLocalTime()).atZone(now.zone).toInstant().toEpochMilli()
                            } else {
                                now.toInstant().toEpochMilli()
                            }
                            val newId = UUID.randomUUID().toString()
                            navController.navigate(NavRoutes.EditJournal.withArgs(workspaceId, newId, dateTime))
                        }
                    },
                    icon = { Icon(Icons.Outlined.Create, contentDescription = null) },
                    text = { Text(stringResource(R.string.create)) }
                )
            }
        }
    ) { innerPadding ->
        when {
            isLoading -> Loader()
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
                            if(showSearchBar){ SpaceSearchBar(query, { query=it }, { showSearchBar=false }) }
                            else {
                                SpacesToolBar(
                                    stringResource(R.string.Journal),
                                    Icons.Default.AutoStories,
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
                                    IconButton({ isToolsSheetVisible = true }) {
                                        Icon(
                                            Icons.Default.FilterList,
                                            null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    IconButton(onClick = { showMonth = !showMonth }) {
                                        Icon(
                                            imageVector = if (showMonth) Icons.Default.CalendarViewMonth
                                                else Icons.AutoMirrored.Outlined.FormatListBulleted,
                                            contentDescription = stringResource(
                                                if (showMonth) R.string.calendar_agenda else R.string.calendar_month
                                            ),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (showMonth) {
                        item {
                            MonthlyViewCalendar(
                                currentMonth = selectedMonth,
                                selectedDate = selectedDay,
                                monthlyJournalCount = monthlyCounts,
                                onMonthChange = { month ->
                                    selectedDay = month.atDay(selectedDate.dayOfMonth.coerceAtMost(month.lengthOfMonth())).toEpochDay()
                                },
                                onDateChange = { selectedDay = it },
                                sundayFirst = true
                            )
                        }
                    }
                    if(allEntries.isEmpty()) item { EmptyData() }
                    items(allEntries) { entry->
                        JournalCardHeader("${convertMillisToDay(entry.dateTime)}, ${
                            convertMillisToDate(entry.dateTime)
                        }, ${
                            convertMillisToTime(
                                entry.dateTime,
                                is24Hour = is24HoursFormat
                            )
                        }")
                        Row(modifier = Modifier.height(IntrinsicSize.Min)) {
                            TimelineBody(isLast = false)
                            JournalPreview(radius, entry.text, allLabels.filter { entry.labels.contains(it.labelId) }, {
                                navController.navigate(
                                    NavRoutes.EditJournal.withArgs(
                                        workspaceId,
                                        entry.journalId,
                                        0L
                                    )
                                )
                            }) {}
                        }
                    }
                }
            }
        }
    }

    if(isToolsSheetVisible) {
        JournalFilterSheet(
            filterState,
            allLabels,
            rememberBottomSheetState(initialValue = SheetValue.Hidden),
            onDismiss = { isToolsSheetVisible = false },
        ) { single, multi, date ->
            filterState = FilterState(
                sort = single[sortByLabel],
                selectedLabelIds = multi[labelName] ?: emptySet(),
                selectedDate = date
            )
        }
    }
}

fun convertMillisToDay(millis: Long): String {
    return Instant.ofEpochMilli(millis)
        .atZone(ZoneId.systemDefault())
        .dayOfWeek
        .getDisplayName(TextStyle.FULL, Locale.getDefault())
}
