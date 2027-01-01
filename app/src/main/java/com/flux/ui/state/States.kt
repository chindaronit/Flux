package com.flux.ui.state

import com.flux.ui.viewModel.ViewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.Composable
data class States(
    val notesState: NotesState,
    val eventState: EventState,
    val habitState: HabitState,
    val todoState: TodoState,
    val workspaceState: WorkspaceState,
    val journalState: JournalState,
    val progressBoardState: ProgressBoardState,
    val labelState: LabelState,
    val settings: Settings,
    val rootChangeState: RootChangeState,
)
/** Collect only the feature data needed by this destination. Scope changes reset the loading value. */
@Composable
internal fun States.collectScopedStates(
    viewModels: ViewModels,
    workspaceIds: List<String>,
    spaces: Set<Int>,
    itemId: String? = null,
    loadLabels: Boolean = false,
    loadTodoInstances: Boolean = false,
    instanceFrom: Long = Long.MIN_VALUE,
    instanceUntil: Long = Long.MAX_VALUE,
    journalFrom: Long = Long.MIN_VALUE,
    journalUntil: Long = Long.MAX_VALUE,
    legacyWeekStart: Long? = null
): States = key(workspaceIds, spaces, itemId, loadLabels, loadTodoInstances, instanceFrom, instanceUntil, journalFrom, journalUntil, legacyWeekStart) {
    copy(
        notesState = if (1 in spaces) {
            remember(viewModels.notesViewModel) { viewModels.notesViewModel.observeScoped(workspaceIds, itemId) }
                .collectAsStateWithLifecycle(notesState).value
        } else notesState,
        todoState = if (2 in spaces) {
            remember(viewModels.todoViewModel) { viewModels.todoViewModel.observeScoped(workspaceIds, itemId, instanceFrom, instanceUntil, loadTodoInstances) }
                .collectAsStateWithLifecycle(todoState).value
        } else todoState,
        eventState = if (3 in spaces) {
            remember(viewModels.eventViewModel) { viewModels.eventViewModel.observeScoped(workspaceIds, itemId, legacyWeekStart) }
                .collectAsStateWithLifecycle(eventState).value
        } else eventState,
        journalState = if (4 in spaces) {
            remember(viewModels.journalViewModel) { viewModels.journalViewModel.observeScoped(workspaceIds, itemId, journalFrom, journalUntil) }
                .collectAsStateWithLifecycle(journalState).value
        } else journalState,
        habitState = if (5 in spaces) {
            remember(viewModels.habitViewModel) { viewModels.habitViewModel.observeScoped(workspaceIds, itemId, instanceFrom, instanceUntil) }
                .collectAsStateWithLifecycle(habitState).value
        } else habitState,
        progressBoardState = if (7 in spaces) {
            remember(viewModels.progressBoardViewModel) { viewModels.progressBoardViewModel.observeScoped(workspaceIds, itemId) }
                .collectAsStateWithLifecycle(progressBoardState).value
        } else progressBoardState,
        labelState = if (loadLabels) {
            remember(viewModels.labelViewModel) { viewModels.labelViewModel.observeScoped(workspaceIds, null) }
                .collectAsStateWithLifecycle(labelState).value
        } else labelState
    )
}
