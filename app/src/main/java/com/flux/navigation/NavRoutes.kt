package com.flux.navigation

import com.flux.ui.state.collectScopedStates
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.navigation.NavController
import com.flux.data.model.HabitModel
import com.flux.data.model.JournalModel
import com.flux.data.model.NotesModel
import com.flux.data.model.ProgressBoardModel
import com.flux.data.model.TodoModel
import com.flux.data.model.WorkspaceModel
import com.flux.ui.screens.auth.AuthScreen
import com.flux.ui.screens.events.EventDetails
import com.flux.ui.screens.events.NewEvent
import com.flux.ui.screens.habits.HabitDetails
import com.flux.ui.screens.habits.NewHabit
import com.flux.ui.screens.journal.EditJournal
import com.flux.ui.screens.labels.EditLabels
import com.flux.ui.screens.notes.NoteDetails
import com.flux.ui.screens.progressBoard.NewProgressItem
import com.flux.ui.screens.search.SearchScreen
import com.flux.ui.screens.settings.About
import com.flux.ui.screens.settings.Changelog
import com.flux.ui.screens.settings.Contact
import com.flux.ui.screens.settings.Customize
import com.flux.ui.screens.settings.Data
import com.flux.ui.screens.settings.DefaultWorkspace
import com.flux.ui.screens.settings.Editor
import com.flux.ui.screens.settings.Languages
import com.flux.ui.screens.settings.Mode
import com.flux.ui.screens.settings.NotesPreviewSetting
import com.flux.ui.screens.settings.Privacy
import com.flux.ui.screens.settings.Settings
import com.flux.ui.screens.settings.StorageSelectionScreen
import com.flux.ui.screens.settings.Themes
import com.flux.ui.screens.todo.NewTodoList
import com.flux.ui.screens.todo.TodoDetail
import com.flux.ui.screens.workspaces.NewWorkspaceScreen
import com.flux.ui.screens.workspaces.WorkspaceDetails
import com.flux.ui.screens.workspaces.WorkspaceHomeScreen
import com.flux.ui.state.States
import com.flux.ui.viewModel.ViewModels

sealed class NavRoutes(val route: String) {
    data object AuthScreen : NavRoutes("biometric") // auth screen
    data object StorageSelection : NavRoutes("storageSelection") // Storage Selection
    data object Workspace : NavRoutes("workspace") // workspaces
    data object NewWorkspace: NavRoutes("workspace/edit") // edit workspace
    data object WorkspaceHome : NavRoutes("workspace/details")
    data object EditLabels : NavRoutes("workspace/labels/edit") //Labels
    data object NoteDetails : NavRoutes("workspace/note/details") // Notes
    data object HabitDetails : NavRoutes("workspace/habit/details") // Habit detail
    data object NewHabit : NavRoutes("workspace/habit/new") // new habit
    data object EventDetails : NavRoutes("workspace/event/details") //  event detail
    data object TodoDetail : NavRoutes("workspace/todo/details") // TodoList
    data object NewTodoList : NavRoutes("workspace/todo/newTodo") // TodoList
    data object EditJournal : NavRoutes("workspace/journal/edit") // Journal
    data object NewEvent : NavRoutes("workspace/event/edit") // new event
    data object Analytics : NavRoutes("Analytics")
    data object Search : NavRoutes("workspace/search")
    data object Calendar : NavRoutes("calendar")
    data object NewProgressItem : NavRoutes("workspace/progress/new") // new habit

    // Settings
    data object Settings : NavRoutes("settings")
    data object Privacy : NavRoutes("settings/privacy")
    data object Customize : NavRoutes("settings/customize")
    data object Theme : NavRoutes("settings/customize/theme")
    data object Languages : NavRoutes("settings/language")
    data object About : NavRoutes("settings/about")
    data object Changelog : NavRoutes("settings/about/changelog")
    data object Contact : NavRoutes("settings/contact")
    data object Backup : NavRoutes("setting/backup")
    data object Editor : NavRoutes("setting/editor")
    data object Mode : NavRoutes("setting/mode")
    data object DefaultWorkspace : NavRoutes("setting/defaultWorkspace")
    data object NotesPreview : NavRoutes("setting/editor/notesPreview")

    fun withArgs(vararg args: Any): String {
        return buildString {
            append(route)
            args.forEach { arg ->
                append("/${arg}")
            }
        }
    }
}

val AuthScreen =
    mapOf<String, @Composable (navController: NavController, states: States) -> Unit>(
        NavRoutes.AuthScreen.route to { navController, states ->
            AuthScreen(navController, states.settings.data, states.settings.data.isBiometricEnabled)
        }
    )

val StorageSelectionScreen = mapOf<String, @Composable (navController: NavController, states: States, viewModels: ViewModels) -> Unit>(
    NavRoutes.StorageSelection.route to { navController, states, viewModels ->
        StorageSelectionScreen(navController, states.settings.data, viewModels.settingsViewModel, states.settings.data.storageRootUri!=null)
    }
)

val SearchScreens = mapOf<String, @Composable (navController: NavController, states: States, viewModels: ViewModels) -> Unit>(
    NavRoutes.Search.route to { navController, states, viewModels ->
        SearchScreen(navController, states, viewModels)
    }
)

val NotesScreens =
    mapOf<String, @Composable (navController: NavController, notesId: String, workspaceId: String, states: States, viewModels: ViewModels) -> Unit>(
        NavRoutes.NoteDetails.route + "/{workspaceId}" + "/{notesId}" to screen@{ navController, notesId, workspaceId, states, viewModel ->
            val scoped = states.collectScopedStates(viewModel, listOf(workspaceId), setOf(1), notesId, loadLabels = true)
            if (scoped.notesState.isLoading || scoped.labelState.isLoading) {
                Loader()
            } else {
                NoteDetails(
                    navController,
                    states.workspaceState.allWorkspaces,
                    scoped.notesState.outline,
                    scoped.notesState.textState,
                    workspaceId,
                    states.settings.data.fontNumber,
                    states.settings.data.isDarkMode,
                    states.settings.data.isLintValid,
                    states.settings.data.isLineNumbersVisible,
                    states.settings.data.startWithReadView,
                    scoped.notesState.allNotes.find { it.notesId == notesId } ?: NotesModel(workspaceId = workspaceId, notesId = notesId, folderId = navController.previousBackStackEntry?.savedStateHandle?.get<String>("newNoteFolder:$notesId")),
                    states.settings.data.storageRootUri,
                    scoped.labelState.allLabels.filter { it.workspaceId==workspaceId },
                    viewModel.settingsViewModel,
                    viewModel.notesViewModel,
                    viewModel.notesViewModel::onEvent,
                    viewModel.journalViewModel::onEvent,
                    viewModel.todoViewModel::onEvent,
                    viewModel.workspaceViewModel::onEvent
                )
            }
        }
    )

val HabitScreens =
    mapOf<String, @Composable (navController: NavController, habitId: String, workspaceId: String, states: States, viewModels: ViewModels) -> Unit>(
        NavRoutes.HabitDetails.route + "/{workspaceId}" + "/{habitId}" to screen@{ navController, habitId, workspaceId, states, viewModel ->
            val scoped = states.collectScopedStates(viewModel, listOf(workspaceId), setOf(5), habitId)
            if (scoped.habitState.isLoading) {
                Loader()
            } else {
                HabitDetails(
                    navController,
                    states.settings.data.cornerRadius,
                    workspaceId,
                    scoped.habitState.allHabits.singleOrNull() ?: return@screen,
                    states.workspaceState.allWorkspaces,
                    scoped.habitState.allInstances.filter { it.habitId == habitId },
                    viewModel.habitViewModel::onEvent,
                    viewModel.workspaceViewModel::onEvent,
                    viewModel.habitViewModel
                )
            }
        },
        NavRoutes.NewHabit.route + "/{workspaceId}" + "/{habitId}" to screen@{ navController, habitId, workspaceId, states, viewModel ->
            val scoped = states.collectScopedStates(viewModel, listOf(workspaceId), setOf(5), habitId)
            if (scoped.habitState.isLoading) {
                Loader()
            } else {
                NewHabit(
                    navController,
                    scoped.habitState.allHabits.find { it.id == habitId } ?: HabitModel(workspaceId=workspaceId, id = habitId),
                    states.settings,
                    viewModel.habitViewModel::onEvent
                )
            }
        }
    )

val TodoScreens =
    mapOf<String, @Composable (navController: NavController, listId: String, workspaceId: String, states: States, viewModels: ViewModels) -> Unit>(
        NavRoutes.TodoDetail.route + "/{workspaceId}" + "/{listId}" to screen@{ navController, listId, workspaceId, states, viewModel ->
            val scoped = states.collectScopedStates(viewModel, listOf(workspaceId), setOf(2), listId, loadTodoInstances = true)
            if (scoped.todoState.isLoading) {
                Loader()
            } else {
                TodoDetail(
                    navController,
                    states.settings.data.cornerRadius,
                    scoped.todoState.allLists.singleOrNull() ?: return@screen,
                    states.workspaceState.allWorkspaces,
                    scoped.todoState.allInstances.filter { it.workspaceId==workspaceId && it.todoId==listId },
                    workspaceId,
                    viewModel.todoViewModel::onEvent,
                    viewModel.notesViewModel::onEvent,
                    viewModel.journalViewModel::onEvent,
                    viewModel.workspaceViewModel::onEvent
                )
            }
        },
        NavRoutes.NewTodoList.route + "/{workspaceId}" + "/{listId}" to screen@{ navController, listId, workspaceId, states, viewModel ->
            val scoped = states.collectScopedStates(viewModel, listOf(workspaceId), setOf(2), listId)
            if (scoped.todoState.isLoading) {
                Loader()
            } else {
                NewTodoList(
                    navController,
                    states.settings.data.is24HourFormat,
                    scoped.todoState.allLists.find { it.id == listId } ?: TodoModel(workspaceId = workspaceId, id = listId),
                    workspaceId,
                    viewModel.todoViewModel::onEvent
                )
            }
        }
    )

val ProgressBoardScreens =
    mapOf<String, @Composable (navController: NavController, itemId: String, workspaceId: String, states: States, viewModels: ViewModels) -> Unit>(
        NavRoutes.NewProgressItem.route + "/{workspaceId}" + "/{itemId}" to screen@{ navController, itemId, workspaceId, states, viewModel ->
            val scoped = states.collectScopedStates(viewModel, listOf(workspaceId), setOf(7), itemId)
            if (scoped.progressBoardState.isLoading) {
                Loader()
            } else {
                NewProgressItem(
                    navController,
                    scoped.progressBoardState.allItems.find { it.itemId == itemId } ?: ProgressBoardModel(workspaceId = workspaceId, itemId = itemId),
                    viewModel.progressBoardViewModel::onEvent
                )
            }
        }
    )

val JournalScreens =
    mapOf<String, @Composable (navController: NavController, journalId: String, journalDateTime: Long, workspaceId: String, states: States, viewModels: ViewModels) -> Unit>(
        NavRoutes.EditJournal.route + "/{workspaceId}" + "/{journalId}" + "/{journalDateTime}" to screen@{ navController, journalId, journalDateTime, workspaceId, states, viewModel ->
            val scoped = states.collectScopedStates(viewModel, listOf(workspaceId), setOf(4), journalId, loadLabels = true)
            if (scoped.journalState.isLoading || scoped.labelState.isLoading) {
                Loader()
            } else {
                EditJournal(
                    navController,
                    states.workspaceState.allWorkspaces,
                    workspaceId,
                    scoped.journalState.data.find { it.journalId == journalId } ?: JournalModel(journalId = journalId, workspaceId = workspaceId, dateTime = journalDateTime),
                    scoped.journalState.outline,
                    scoped.journalState.textState,
                    states.settings.data.fontNumber,
                    states.settings.data.isDarkMode,
                    states.settings.data.isLintValid,
                    states.settings.data.isLineNumbersVisible,
                    states.settings.data.startWithReadView,
                    states.settings.data.storageRootUri,
                    scoped.labelState.allLabels.filter { it.workspaceId==workspaceId },
                    viewModel.journalViewModel,
                    viewModel.settingsViewModel,
                    viewModel.journalViewModel::onEvent,
                    viewModel.notesViewModel::onEvent,
                    viewModel.todoViewModel::onEvent,
                    viewModel.workspaceViewModel::onEvent
                )
            }
        }
    )

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
val SettingsScreens =
    mapOf<String, @Composable (navController: NavController, snackbarHostState: SnackbarHostState, states: States, viewModels: ViewModels) -> Unit>(
        NavRoutes.Settings.route to { navController, _, states, _ ->
            Settings(navController, states.settings)
        },
        NavRoutes.Privacy.route to { navController, _, states, viewModels ->
            Privacy(navController, states.settings, viewModels.settingsViewModel::onEvent)
        },
        NavRoutes.About.route to { navController, _, states, _ ->
            About(navController, states.settings.data.cornerRadius)
        },
        NavRoutes.Languages.route to { navController, _, states, _ ->
            Languages(navController, states.settings)
        },
        NavRoutes.Customize.route to { navController, _, states, viewModels ->
            Customize(navController, states.settings, viewModels.settingsViewModel::onEvent)
        },
        NavRoutes.Contact.route to { navController, _, states, _ ->
            Contact(navController, states.settings.data.cornerRadius)
        },
        NavRoutes.Backup.route to { navController, snackbarHostState, states, viewModels ->
            Data(navController, states.settings.data.cornerRadius, states.settings, states.rootChangeState, snackbarHostState, viewModels.backupViewModel, viewModels.backupSettingsViewModel, viewModels.settingsViewModel::onEvent)
        },
        NavRoutes.Editor.route to { navController, _, states, viewModels ->
            Editor(navController, states.settings, viewModels.settingsViewModel::onEvent)
        },
        NavRoutes.Theme.route to { navController, _, states, viewModels ->
            Themes(navController, states.settings, viewModels.settingsViewModel::onEvent)
        },
        NavRoutes.Mode.route to { navController, _, states, viewModels ->
            Mode(navController, states.settings, viewModels.settingsViewModel::onEvent)
        },
        NavRoutes.NotesPreview.route to { navController, _, states, viewModels ->
            NotesPreviewSetting(navController, states.settings, viewModels.settingsViewModel::onEvent)
        },
        NavRoutes.Changelog.route to { navController, _, _, _ ->
            Changelog(navController)
        },
        NavRoutes.DefaultWorkspace.route to { navController, _, states, viewModels ->
            DefaultWorkspace(navController, states.settings, states.workspaceState.allWorkspaces, viewModels.settingsViewModel::onEvent)
        }
    )

val EventScreens =
    mapOf<String, @Composable (navController: NavController, states: States, viewModels: ViewModels, eventId: String, workspaceId: String, instanceDate: Long, eventDate: Long, occurrenceKey: String?) -> Unit>(
        NavRoutes.EventDetails.route + "/{workspaceId}" + "/{eventId}" + "/{instanceDate}?occurrenceKey={occurrenceKey}" to screen@{ navController, states, viewModels, eventId, workspaceId, instanceDate, _, occurrenceKey ->
            val scoped = states.collectScopedStates(viewModels, listOf(workspaceId), setOf(3), eventId)
            if (scoped.eventState.isAllEventsLoading) {
                Loader()
            } else {
                val series = scoped.eventState.calendarSeries.firstOrNull { it.event.id == eventId && it.event.workspaceId == workspaceId }
                if (series != null) EventDetails(
                    navController,
                    states.workspaceState.allWorkspaces,
                    workspaceId,
                    series,
                    instanceDate,
                    states.settings,
                    viewModels.eventViewModel::onEvent,
                    viewModels.workspaceViewModel::onEvent,
                    occurrenceKey = occurrenceKey,
                    completions = scoped.eventState.calendarCompletions
                )
            }
        },
        NavRoutes.NewEvent.route + "/{workspaceId}" + "/{eventId}" + "/{eventDate}?occurrenceKey={occurrenceKey}" to screen@{ navController, states, viewModels, eventId, workspaceId, _, eventDate, occurrenceKey ->
            val scoped = states.collectScopedStates(viewModels, listOf(workspaceId), setOf(3), eventId)
            if (scoped.eventState.isAllEventsLoading) {
                Loader()
            } else {
                val series = scoped.eventState.calendarSeries.firstOrNull { it.event.id == eventId && it.event.workspaceId == workspaceId }
                if (eventId == "new" || series != null) NewEvent(
                    navController,
                    workspaceId,
                    eventDate,
                    states.settings,
                    viewModels.eventViewModel::onEvent,
                    series = series,
                    occurrenceKey = occurrenceKey,
                    occurrenceDateMillis = eventDate
                )
            }
        }
    )

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
val WorkspaceScreens =
    mapOf<String, @Composable (navController: NavController, snackbarHostState: SnackbarHostState, states: States, viewModels: ViewModels, workspaceId: String, spaceId: Int) -> Unit>(
        NavRoutes.Workspace.route to { navController, snackbarHostState, states, viewModels, _, _ ->
            WorkspaceHomeScreen(snackbarHostState, navController, states, viewModels)
        },

        NavRoutes.NewWorkspace.route + "/{workspaceId}" to { navController, _, states, viewModels, workspaceId, _ ->
            NewWorkspaceScreen(
                navController,
                states.workspaceState.allWorkspaces.find { it.workspaceId == workspaceId } ?: WorkspaceModel(),
                viewModels,
                viewModels.workspaceViewModel::onEvent
            )
        },

        NavRoutes.WorkspaceHome.route + "/{workspaceId}?spaceId={spaceId}" to { navController, _, states, viewModels, workspaceId, spaceId ->
            WorkspaceDetails(
                navController,
                states,
                states.workspaceState.allWorkspaces.find { it.workspaceId == workspaceId } ?: WorkspaceModel(workspaceId = workspaceId),
                viewModels,
                spaceId
            )
        }
    )

val LabelScreens =
    mapOf<String, @Composable (navController: NavController, states: States, viewModels: ViewModels, workspaceId: String) -> Unit>(
        NavRoutes.EditLabels.route + "/{workspaceId}" to { navController, states, viewModels, workspaceId ->
            val labelState = states.collectScopedStates(viewModels, listOf(workspaceId), emptySet(), loadLabels = true).labelState
            EditLabels(
                navController,
                labelState.isLoading,
                workspaceId,
                labelState.allLabels.filter { it.workspaceId==workspaceId },
                viewModels.labelViewModel::onEvent
            )
        }
    )
