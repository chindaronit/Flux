package com.flux.ui.screens.workspaces

import com.flux.ui.state.collectScopedStates
import java.time.LocalDate
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.flux.navigation.FluxNavigator
import com.flux.data.model.WorkspaceModel
import com.flux.data.model.getSpacesList
import com.flux.data.model.lockWith
import com.flux.data.model.removePasskey
import com.flux.other.shared.ensureStorageRoot
import com.flux.ui.common.DeleteAlert
import com.flux.ui.events.HabitEvents
import com.flux.ui.events.JournalEvents
import com.flux.ui.events.NotesEvents
import com.flux.ui.events.ProgressBoardEvents
import com.flux.ui.events.TaskEvents
import com.flux.ui.events.TodoEvents
import com.flux.ui.events.WorkspaceEvents
import com.flux.ui.screens.analytics.AnalyticScreen
import com.flux.ui.screens.events.EventScreen
import com.flux.ui.screens.habits.HabitScreen
import com.flux.ui.screens.journal.JournalScreen
import com.flux.ui.screens.notes.NotesScreen
import com.flux.ui.screens.progressBoard.ProgressTrackerScreen
import com.flux.ui.screens.todo.TodoScreen
import com.flux.ui.state.States
import com.flux.ui.viewModel.ViewModels
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier

private const val VIRTUAL_PAGE_COUNT = 100_000

/**
 * Circular horizontal pager over [spaces].
 * Swipe left -> next space, swipe right -> previous space, wrapping at both ends.
 */
@Composable
fun CircularSpacePager(
    spaces: List<Int>,
    selectedSpaceId: Int,
    onPageSettled: (Int) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (spaceId: Int) -> Unit
) {
    val size = spaces.size
    if (size == 0) return

    // Rebuild the pager when spaces are added/removed
    key(spaces) {
        val circular = size > 1
        val startIndex = spaces.indexOf(selectedSpaceId).coerceAtLeast(0)
        val initialPage = if (circular) {
            val mid = VIRTUAL_PAGE_COUNT / 2
            mid - (mid % size) + startIndex
        } else 0

        val pagerState = rememberPagerState(initialPage = initialPage) {
            if (circular) VIRTUAL_PAGE_COUNT else 1
        }

        // Pager -> selection
        LaunchedEffect(pagerState) {
            snapshotFlow { pagerState.settledPage }
                .collect { onPageSettled(spaces[it.mod(size)]) }
        }

        // Selection -> pager (e.g. a chip/tab inside a screen calls onSpaceChange)
        LaunchedEffect(selectedSpaceId) {
            if (!circular || pagerState.isScrollInProgress) return@LaunchedEffect
            val target = spaces.indexOf(selectedSpaceId)
            val current = pagerState.currentPage
            val currentIdx = current.mod(size)
            if (target < 0 || target == currentIdx) return@LaunchedEffect

            var delta = target - currentIdx
            if (delta > size / 2) delta -= size
            else if (delta < -size / 2) delta += size // shortest circular path
            // Jump over intermediate spaces when selecting a non-adjacent destination.
            if (kotlin.math.abs(delta) > 1) {
                pagerState.scrollToPage(current + delta)
            } else {
                pagerState.animateScrollToPage(current + delta)
            }
        }

        HorizontalPager(
            state = pagerState,
            modifier = modifier,
            userScrollEnabled = circular,
            key = { it }
        ) { page ->
            content(spaces[page.mod(size)])
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceDetails(
    navController: FluxNavigator,
    states: States,
    workspace: WorkspaceModel,
    viewModels: ViewModels,
    initialSpaceId: Int = -1
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val workspaceId = workspace.workspaceId
    val selectedSpaceId = rememberSaveable {
        mutableIntStateOf(
            when {
                initialSpaceId != -1 -> initialSpaceId
                workspace.selectedSpaces.isEmpty() -> -1
                else -> workspace.selectedSpaces.first()
            }
        )
    }
    var isDeleteDialogVisible by remember { mutableStateOf(false) }
    var isPasskeyDialogVisible by remember { mutableStateOf(false) }
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    val spacesList = getSpacesList()
    var showBottomSheet by remember { mutableStateOf(false) }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
        onResult = { uri: Uri? ->
            uri?.let {
                viewModels.workspaceViewModel.onEvent(WorkspaceEvents.ChangeCover(context, uri, workspace))
            }
        }
    )

    val rootPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        viewModels.settingsViewModel.saveRootUri(uri)
    }

    // Shared callbacks, used by both the empty state and the pager pages
    val onAddCover: () -> Unit = {
        ensureStorageRoot(
            scope = scope,
            settingsViewModel = viewModels.settingsViewModel,
            rootPicker = rootPicker
        ) { imagePickerLauncher.launch("image/*") }
    }
    val onRemoveCover: () -> Unit = {
        viewModels.workspaceViewModel.onEvent(WorkspaceEvents.UpsertSpace(workspace.copy(cover = "")))
    }
    val onDeleteWorkspace: () -> Unit = { isDeleteDialogVisible = true }
    val onToggleLock: () -> Unit = {
        if (workspace.isLocked) {
            viewModels.workspaceViewModel.onEvent(WorkspaceEvents.UpsertSpace(workspace.removePasskey()))
        } else {
            isPasskeyDialogVisible = true
        }
    }
    val onShowSpaceBottomSheet: () -> Unit = { showBottomSheet = true }

    if (workspace.selectedSpaces.isEmpty()) {
        SpaceMapper(
            navController = navController,
            workspace = workspace,
            spaceId = -1,
            states = states,
            viewModels = viewModels,
            onAddCover = onAddCover,
            onRemoveCover = onRemoveCover,
            onDeleteWorkspace = onDeleteWorkspace,
            onToggleLock = onToggleLock,
            onSpaceChange = {},
            onShowSpaceBottomSheet = onShowSpaceBottomSheet,
        )
    } else {
        CircularSpacePager(
            spaces = workspace.selectedSpaces,
            selectedSpaceId = selectedSpaceId.intValue,
            onPageSettled = { selectedSpaceId.intValue = it },
        ) { id ->
            SpaceMapper(
                navController = navController,
                workspace = workspace,
                spaceId = id,
                states = states,
                viewModels = viewModels,
                onAddCover = onAddCover,
                onRemoveCover = onRemoveCover,
                onDeleteWorkspace = onDeleteWorkspace,
                onToggleLock = onToggleLock,
                onSpaceChange = { selectedSpaceId.intValue = it },
                onShowSpaceBottomSheet = onShowSpaceBottomSheet,
            )
        }
    }

    if (isPasskeyDialogVisible) {
        SetPasskeyDialog(
            onConfirmRequest = {
                viewModels.workspaceViewModel.onEvent(WorkspaceEvents.UpsertSpace(workspace.lockWith(it)))
            },
            onDismissRequest = { isPasskeyDialogVisible = false }
        )
    }

    if (isDeleteDialogVisible) {
        DeleteAlert(
            onConfirmation = {
                isDeleteDialogVisible = false
                navController.popBackStack()
                clearWorkspace(context, workspace, viewModels)
            },
            onDismissRequest = { isDeleteDialogVisible = false }
        )
    }

    AddNewSpacesBottomSheet(
        isVisible = showBottomSheet,
        sheetState = sheetState,
        selectedSpaces = spacesList.filter { workspace.selectedSpaces.contains(it.id) },
        onDismiss = { showBottomSheet = false },
        onRemove = { spaceId ->
            val newSelected = workspace.selectedSpaces.firstOrNull { it != spaceId } ?: -1
            selectedSpaceId.intValue = newSelected

            viewModels.workspaceViewModel.onEvent(
                WorkspaceEvents.UpsertSpace(
                    workspace.copy(selectedSpaces = workspace.selectedSpaces.minus(spaceId))
                )
            )

            removeSpaceData(workspaceId, spaceId, context, viewModels)
        },
        onSelect = {
            if (selectedSpaceId.intValue == -1) selectedSpaceId.intValue = it
            viewModels.workspaceViewModel.onEvent(
                WorkspaceEvents.UpsertSpace(
                    workspace.copy(selectedSpaces = workspace.selectedSpaces.plus(it))
                )
            )
        }
    )
}

fun clearWorkspace(context: Context, workspace: WorkspaceModel, viewModels: ViewModels) {
    viewModels.workspaceViewModel.onEvent(WorkspaceEvents.DeleteSpace(workspace))
    workspace.selectedSpaces.forEach { spaceId ->
        removeSpaceData(workspace.workspaceId, spaceId, context, viewModels)
    }
}

fun removeSpaceData(
    workspaceId: String,
    spaceId: Int,
    context: Context,
    viewModels: ViewModels
) {
    when (spaceId) {
        1 -> viewModels.notesViewModel.onEvent(NotesEvents.DeleteAllWorkspaceNotes(workspaceId))
        2 -> viewModels.todoViewModel.onEvent(TodoEvents.DeleteAllWorkspaceLists(context, workspaceId))
        3 -> viewModels.eventViewModel.onEvent(TaskEvents.DeleteAllWorkspaceEvents(workspaceId, context))
        4 -> viewModels.journalViewModel.onEvent(JournalEvents.DeleteWorkspaceEntries(workspaceId))
        5 -> viewModels.habitViewModel.onEvent(HabitEvents.DeleteAllWorkspaceHabits(workspaceId, context))
        7 -> viewModels.progressBoardViewModel.onEvent(ProgressBoardEvents.DeleteBoardItemsByWorkspace(workspaceId))
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
fun SpaceMapper(
    navController: FluxNavigator,
    workspace: WorkspaceModel,
    spaceId: Int,
    states: States,
    viewModels: ViewModels,
    onAddCover: () -> Unit,
    onRemoveCover: () -> Unit,
    onDeleteWorkspace: () -> Unit,
    onToggleLock: () -> Unit,
    onSpaceChange: (Int) -> Unit,
    onShowSpaceBottomSheet: () -> Unit,
) {
    val scoped = states.collectScopedStates(
        viewModels, listOf(workspace.workspaceId), if (spaceId == 1) emptySet() else setOf(spaceId),
        loadLabels = spaceId == 1 || spaceId == 4,
        loadTodoInstances = spaceId == 2,
        instanceFrom = if (spaceId == 2) LocalDate.now().toEpochDay() else Long.MIN_VALUE,
        instanceUntil = if (spaceId == 2) LocalDate.now().toEpochDay() + 1 else Long.MAX_VALUE
    )
    when (spaceId) {
        1 -> NotesScreen(
            navController,
            scoped.labelState.allLabels.filter { it.workspaceId == workspace.workspaceId },
            states.settings,
            workspace,
            onShowSpaceBottomSheet,
            onSpaceChange,
            onAddCover,
            onRemoveCover,
            onDeleteWorkspace,
            onToggleLock,
            viewModels.notesViewModel::onEvent,
            viewModels.settingsViewModel::onEvent,
            viewModels.notesViewModel
        )

        2 -> TodoScreen(
            navController,
            scoped.todoState,
            states.settings,
            workspace,
            onShowSpaceBottomSheet,
            onSpaceChange,
            onAddCover,
            onRemoveCover,
            onDeleteWorkspace,
            onToggleLock,
            viewModels.todoViewModel::onEvent
        )

        3 -> EventScreen(
            navController,
            scoped.eventState,
            states.settings,
            workspace,
            onShowSpaceBottomSheet,
            onSpaceChange,
            onAddCover,
            onRemoveCover,
            onDeleteWorkspace,
            onToggleLock,
            viewModels.settingsViewModel::onEvent,
            viewModels.eventViewModel::onEvent
        )

        4 -> JournalScreen(
            navController,
            scoped.journalState,
            states.settings,
            workspace,
            scoped.labelState.allLabels.filter { it.workspaceId == workspace.workspaceId },
            onShowSpaceBottomSheet,
            onSpaceChange,
            onAddCover,
            onRemoveCover,
            onDeleteWorkspace,
            onToggleLock,
            viewModels.journalViewModel::onEvent
        )

        5 -> HabitScreen(
            navController,
            scoped.habitState,
            states.settings,
            workspace,
            onShowSpaceBottomSheet,
            onSpaceChange,
            onAddCover,
            onRemoveCover,
            onDeleteWorkspace,
            onToggleLock,
            viewModels.habitViewModel::onEvent
        )

        6 -> AnalyticScreen(
            navController,
            states,
            workspace,
            workspace.selectedSpaces,
            viewModels,
            onShowSpaceBottomSheet,
            onSpaceChange,
            onAddCover,
            onRemoveCover,
            onDeleteWorkspace,
            onToggleLock
        )

        7 -> ProgressTrackerScreen(
            navController,
            scoped.progressBoardState,
            states.settings,
            workspace,
            onShowSpaceBottomSheet,
            onSpaceChange,
            onAddCover,
            onRemoveCover,
            onDeleteWorkspace,
            onToggleLock
        )

        else -> EmptyWorkspace(
            navController,
            workspace,
            onShowSpaceBottomSheet,
            onAddCover,
            onRemoveCover,
            onDeleteWorkspace,
            onToggleLock
        )
    }
}
