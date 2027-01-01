package com.flux.ui.screens.habits

import com.flux.ui.common.workspaceContentWidth
import android.os.Build
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.flux.navigation.FluxNavigator
import com.flux.R
import com.flux.data.model.HabitInstanceModel
import com.flux.data.model.RecurrenceRule
import com.flux.data.model.WorkspaceModel
import com.flux.data.model.isCounted
import com.flux.data.model.isTimed
import com.flux.data.model.isLive
import com.flux.navigation.Loader
import com.flux.navigation.NavRoutes
import com.flux.other.canScheduleReminder
import com.flux.other.isNotificationPermissionGranted
import com.flux.other.openAppNotificationSettings
import com.flux.other.requestExactAlarmPermission
import com.flux.ui.common.EmptyData
import com.flux.ui.common.SpaceSearchBar
import com.flux.ui.common.SpaceTopBar
import com.flux.ui.common.SpacesMenu
import com.flux.ui.events.HabitEvents
import com.flux.ui.screens.todo.move
import com.flux.ui.screens.workspaces.SpacesToolBar
import com.flux.ui.state.HabitState
import com.flux.ui.state.Settings
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState
import java.time.LocalDate
import java.util.UUID

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
fun HabitScreen(
    navController: FluxNavigator,
    state: HabitState,
    settings: Settings,
    workspace: WorkspaceModel,
    onShowSpaceBottomSheet: () -> Unit,
    onSpaceChange: (Int) -> Unit,
    onAddCover: () -> Unit,
    onRemoveCover: () -> Unit,
    onDeleteWorkspace: () -> Unit,
    onToggleLock: () -> Unit,
    onEvent: (HabitEvents) -> Unit,
){
    val context = LocalContext.current
    val workspaceId = workspace.workspaceId
    val isLoading = state.isLoading
    val allInstances = state.allInstances
    val radius = settings.data.cornerRadius
    val is24HourFormat = settings.data.is24HourFormat
    var query by rememberSaveable { mutableStateOf("") }
    val allHabits = state.allHabits
        .filter { it.workspaceId == workspaceId }
        .filter { it.title.contains(query, ignoreCase = true) || it.description.contains(query, ignoreCase = true) }
    val currentHabits = allHabits.filter { it.isLive() }
    val pastHabits = allHabits.filter { !it.isLive() }
    var showSearchBar by rememberSaveable { mutableStateOf(false) }
    var showSpacesMenu by rememberSaveable { mutableStateOf(false) }
    var reorderEnabled by rememberSaveable { mutableStateOf(false) }
    val notificationPermissionLabel = stringResource(R.string.Notification_Permission)
    val reminderPermissionLabel = stringResource(R.string.Reminder_Permission)
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    // Reorderable state for the "current" habits section only
    val habitList = remember(currentHabits) { currentHabits.toMutableStateList() }
    val gridState = rememberLazyGridState()
    val windowWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val columns = if (windowWidth >= 700.dp) 2 else 1

    val reorderState = rememberReorderableLazyGridState(gridState) { from, to ->
        if (!reorderEnabled) return@rememberReorderableLazyGridState

        val fromIndex = habitList.indexOfFirst { it.id == from.key }
        val toIndex = habitList.indexOfFirst { it.id == to.key }

        if (fromIndex in habitList.indices && toIndex in habitList.indices) {
            habitList.move(fromIndex, toIndex)
            onEvent(HabitEvents.UpdateOrder(habitList.map { it.id }))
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
            FloatingActionButton({
                if (!canScheduleReminder(context)) {
                    Toast.makeText(context, reminderPermissionLabel, Toast.LENGTH_SHORT).show()
                    requestExactAlarmPermission(context)
                }
                if (!isNotificationPermissionGranted(context)) {
                    Toast.makeText(context, notificationPermissionLabel, Toast.LENGTH_SHORT).show()
                    openAppNotificationSettings(context)
                }
                if (canScheduleReminder(context) && isNotificationPermissionGranted(context)) {
                    val newId = UUID.randomUUID().toString()
                    navController.navigate(NavRoutes.NewHabit.withArgs(workspaceId, newId))
                }
            }) { Icon(Icons.Default.Add, null) }
        }
    ) { innerPadding ->
        when {
            isLoading -> Loader()
            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    state = gridState,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding).workspaceContentWidth()
                        .padding(vertical = 12.dp)
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            if(showSearchBar){ SpaceSearchBar(query, { query=it }, { showSearchBar=false }) }
                            else {
                                SpacesToolBar(
                                    stringResource(R.string.Habits),
                                    Icons.Default.EventAvailable,
                                    false,
                                    onMainClick = { showSpacesMenu = true },
                                    onEditClick = onShowSpaceBottomSheet
                                )
                                SpacesMenu(showSpacesMenu, workspace, onSpaceChange) { showSpacesMenu = false }
                                Row{
                                    IconButton({ showSearchBar = true }) {
                                        Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.primary)
                                    }
                                    IconButton(onClick = { reorderEnabled = !reorderEnabled }) {
                                        Icon(
                                            imageVector = if (reorderEnabled) Icons.Default.LockOpen else Icons.Default.Lock,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if(allHabits.isEmpty())  item(span = { GridItemSpan(maxLineSpan) }) { EmptyData() }
                    itemsIndexed(
                        habitList,
                        key = { _, habit -> habit.id }
                    ) { _, habit ->
                        ReorderableItem(
                            state = reorderState,
                            key = habit.id
                        ) {
                            val cardDragModifier = if (reorderEnabled) Modifier.longPressDraggableHandle() else Modifier
                            val iconDragModifier = if (reorderEnabled) Modifier.draggableHandle() else Modifier

                            val habitInstances = allInstances.filter { it.habitId == habit.id }
                            HabitPreviewCard(
                                modifier = Modifier.animateItem().then(cardDragModifier),
                                radius = radius,
                                habit = habit,
                                is24HourFormat = is24HourFormat,
                                instances = habitInstances,
                                isReordering = reorderEnabled,
                                dragHandleModifier = iconDragModifier,
                                onClick = { date ->
                                    if (habit.isTimed) {
                                        navController.navigate(NavRoutes.HabitDetails.withArgs(workspaceId, habit.id))
                                    } else if (isDateAllowedForHabit(habit.recurrence, date)) {
                                        val oldInstance = habitInstances.find { it.instanceDate == date }
                                        val count = if(habit.isCounted){
                                            if(oldInstance!=null) oldInstance.count+1
                                            else 1
                                        } else 0

                                        val newInstance = HabitInstanceModel(
                                            instanceDate = date,
                                            habitId = habit.id,
                                            workspaceId = workspaceId,
                                            count = count
                                        )
                                        onEvent(HabitEvents.UpdateInstance(newInstance, habit.habitConfig))
                                    }
                                },
                                onLongPressed = { },
                                onAnalyticsClicked = { navController.navigate(NavRoutes.HabitDetails.withArgs(workspaceId, habit.id)) }
                            )
                        }
                    }
                    if(pastHabits.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                stringResource(R.string.past_habits),
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                    }
                    items(pastHabits, key = { it.id }) { habit ->
                        val habitInstances = allInstances.filter { it.habitId == habit.id }
                        HabitPreviewCard (
                            radius = radius,
                            is24HourFormat = is24HourFormat,
                            habit = habit,
                            instances = habitInstances,
                            onClick = {},
                            onLongPressed = {},
                            onAnalyticsClicked = {
                                navController.navigate(
                                    NavRoutes.HabitDetails.withArgs(
                                        workspaceId,
                                        habit.id
                                    )
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

// Helper function to check if a date is allowed for the habit's recurrence
fun isDateAllowedForHabit(recurrence: RecurrenceRule, epochDay: Long): Boolean {
    return when (recurrence) {
        is RecurrenceRule.Weekly -> {
            val localDate = LocalDate.ofEpochDay(epochDay)
            val dayOfWeek = (localDate.dayOfWeek.value + 6) % 7
            dayOfWeek in recurrence.daysOfWeek
        }
        is RecurrenceRule.Custom -> true
        is RecurrenceRule.Once -> true
        is RecurrenceRule.Monthly -> true
        is RecurrenceRule.Yearly -> true
        else -> false
    }
}