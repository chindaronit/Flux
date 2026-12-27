package com.flux.navigation

import com.flux.ui.screens.events.CombinedCalendarScreen
import android.os.Build
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.flux.R
import com.flux.data.model.verifyPasskey
import com.flux.ui.screens.workspaces.SetPasskeyDialog
import androidx.annotation.RequiresApi
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.navArgument
import com.flux.ui.state.States
import com.flux.ui.viewModel.ViewModels

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
fun AppNavHost(
    navController: NavHostController,
    snackbarHostState: SnackbarHostState,
    viewModels: ViewModels,
    states: States,
    reminderLink: Uri? = null,
    onReminderConsumed: () -> Unit = {}
) {
    val entry by navController.currentBackStackEntryAsState()
    val context = LocalContext.current
    val wrongPasskey = stringResource(R.string.Wrong_Passkey)
    val parts = reminderLink?.pathSegments.orEmpty()
    val space = when (parts.getOrNull(0)) {
        "HABIT", "HABIT_TIMER" -> 5
        "TODO" -> 2
        "EVENT" -> 3
        else -> null
    }
    val workspace = states.workspaceState.allWorkspaces.find { it.workspaceId == parts.getOrNull(1) }
    val ready = entry?.destination?.route != null &&
        entry?.destination?.route != NavRoutes.AuthScreen.route &&
        entry?.destination?.route != NavRoutes.StorageSelection.route &&
        !states.workspaceState.isLoading
    fun openReminder() {
        val id = workspace?.workspaceId ?: return
        navController.navigate(NavRoutes.WorkspaceHome.withArgs(Uri.encode(id)) + "?spaceId=$space") {
            launchSingleTop = true
        }
        if (parts.firstOrNull() == "HABIT_TIMER") {
            navController.navigate(NavRoutes.HabitDetails.withArgs(Uri.encode(id), Uri.encode(parts[2]))) {
                launchSingleTop = true
            }
        }
        onReminderConsumed()
    }
    LaunchedEffect(reminderLink, ready, workspace, space) {
        if (reminderLink != null && ready) {
            if (space == null || workspace == null || parts.size != 3) onReminderConsumed()
            else if (!workspace.isLocked) openReminder()
        }
    }
    if (reminderLink != null && ready && space != null && workspace?.isLocked == true && parts.size == 3) {
        SetPasskeyDialog(onConfirmRequest = { passkey ->
            if (workspace.verifyPasskey(passkey)) openReminder()
            else Toast.makeText(context, wrongPasskey, Toast.LENGTH_SHORT).show()
        }, onDismissRequest = onReminderConsumed)
    }
    NavHost(
        navController = navController,
        startDestination = NavRoutes.AuthScreen.route,
        predictivePopEnterTransition = { _ -> androidx.compose.animation.EnterTransition.None },
        predictivePopExitTransition = { _ -> androidx.compose.animation.ExitTransition.None }
    ) {
        NotesScreens.forEach { (route, screen) ->
            val arguments = mutableListOf<NamedNavArgument>()

            if (route.contains("{notesId}")) {
                arguments.add(navArgument("notesId") {
                    type = NavType.StringType
                    nullable = false
                })
            }

            if (route.contains("{workspaceId}")) {
                arguments.add(navArgument("workspaceId") {
                    type = NavType.StringType
                    nullable = false
                })
            }

            bottomSlideComposable(route, arguments) { entry ->
                val notesId = entry.arguments?.getString("notesId") ?: ""
                val workspaceId = entry.arguments?.getString("workspaceId") ?: ""

                screen(
                    navController,
                    notesId,
                    workspaceId,
                    states,
                    viewModels
                )
            }
        }

        AuthScreen.forEach { (route, screen) ->
            animatedComposable(route) {
                screen(
                    navController,
                    states
                )
            }
        }

        ProgressBoardScreens.forEach { (route, screen) ->
            val arguments = mutableListOf<NamedNavArgument>()

            if (route.contains("{itemId}")) {
                arguments.add(navArgument("itemId") {
                    type = NavType.StringType
                    nullable = false
                })
            }

            if (route.contains("{workspaceId}")) {
                arguments.add(navArgument("workspaceId") {
                    type = NavType.StringType
                    nullable = false
                })
            }

            bottomSlideComposable(route, arguments) { entry ->
                val itemId = entry.arguments?.getString("itemId") ?: ""
                val workspaceId = entry.arguments?.getString("workspaceId") ?: ""

                screen(
                    navController,
                    itemId,
                    workspaceId,
                    states,
                    viewModels
                )
            }
        }

        StorageSelectionScreen.forEach { (route, screen) ->
            animatedComposable(route) {
                screen(
                    navController,
                    states,
                    viewModels
                )
            }
        }

        JournalScreens.forEach { (route, screen) ->
            val arguments = mutableListOf<NamedNavArgument>()

            if (route.contains("{workspaceId}")) {
                arguments.add(navArgument("workspaceId") {
                    type = NavType.StringType
                    nullable = false
                })
            }

            if (route.contains("{journalId}")) {
                arguments.add(navArgument("journalId") {
                    type = NavType.StringType
                    nullable = false
                })
            }

            if (route.contains("{journalDateTime}")) {
                arguments.add(navArgument("journalDateTime") {
                    type = NavType.LongType
                    nullable = false
                })
            }

            bottomSlideComposable(route, arguments) { entry ->
                val journalId = entry.arguments?.getString("journalId") ?: ""
                val workspaceId = entry.arguments?.getString("workspaceId") ?: ""
                val journalDateTime = entry.arguments?.getLong("journalDateTime") ?: 0L

                screen(
                    navController,
                    journalId,
                    journalDateTime,
                    workspaceId,
                    states,
                    viewModels
                )
            }
        }

        TodoScreens.forEach { (route, screen) ->
            val arguments = mutableListOf<NamedNavArgument>()

            if (route.contains("{listId}")) {
                arguments.add(navArgument("listId") {
                    type = NavType.StringType
                    nullable = false
                })
            }

            if (route.contains("{workspaceId}")) {
                arguments.add(navArgument("workspaceId") {
                    type = NavType.StringType
                    nullable = false
                })
            }

            bottomSlideComposable(route, arguments) { entry ->
                val listId = entry.arguments?.getString("listId") ?: ""
                val workspaceId = entry.arguments?.getString("workspaceId") ?: ""

                screen(
                    navController,
                    listId,
                    workspaceId,
                    states,
                    viewModels
                )
            }
        }

        HabitScreens.forEach { (route, screen) ->
            val arguments = mutableListOf<NamedNavArgument>()

            if (route.contains("{habitId}")) {
                arguments.add(navArgument("habitId") {
                    type = NavType.StringType
                    nullable = false
                })
            }

            if (route.contains("{workspaceId}")) {
                arguments.add(navArgument("workspaceId") {
                    type = NavType.StringType
                    nullable = false
                })
            }

            bottomSlideComposable(route, arguments) { entry ->
                val habitId = entry.arguments?.getString("habitId") ?: ""
                val workspaceId = entry.arguments?.getString("workspaceId") ?: ""

                screen(
                    navController,
                    habitId,
                    workspaceId,
                    states,
                    viewModels
                )
            }
        }

        SettingsScreens.forEach { (route, screen) ->
            animatedComposable(route) {
                screen(
                    navController,
                    snackbarHostState,
                    states,
                    viewModels
                )
            }
        }

        animatedComposable(NavRoutes.Calendar.route) {
            CombinedCalendarScreen(
                navController = navController,
                states = states,
                viewModels = viewModels,
                settings = states.settings,
                workspaces = states.workspaceState.allWorkspaces,
                workspaceLoading = states.workspaceState.isLoading,
                onEvent = viewModels.eventViewModel::onEvent
            )
        }

        EventScreens.forEach { (route, screen) ->
            val arguments = mutableListOf<NamedNavArgument>()

            if (route.contains("{workspaceId}")) {
                arguments.add(navArgument("workspaceId") {
                    type = NavType.StringType
                    nullable = false
                })
            }

            if (route.contains("{eventId}")) {
                arguments.add(navArgument("eventId") {
                    type = NavType.StringType
                    nullable = false
                })
            }

            if (route.contains("{instanceDate}")) {
                arguments.add(navArgument("instanceDate") {
                    type = NavType.LongType
                    nullable = false
                })
            }

            if (route.contains("{eventDate}")) {
                arguments.add(navArgument("eventDate") {
                    type = NavType.LongType
                    nullable = false
                })
            }

            if (route.contains("{occurrenceKey}")) {
                arguments.add(navArgument("occurrenceKey") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                })
            }
            bottomSlideComposable(route, arguments) { entry ->
                val workspaceId = entry.arguments?.getString("workspaceId") ?: ""
                val eventId = entry.arguments?.getString("eventId") ?: ""
                val instanceDate = entry.arguments?.getLong("instanceDate") ?: 0L
                val eventDate = entry.arguments?.getLong("eventDate") ?: 0L

                screen(navController,
                    states,
                    viewModels,
                    eventId,
                    workspaceId,
                    instanceDate,
                    eventDate,
                    entry.arguments?.getString("occurrenceKey"))
            }
        }

        LabelScreens.forEach { (route, screen) ->
            val arguments = mutableListOf<NamedNavArgument>()

            if (route.contains("{workspaceId}")) {
                arguments.add(navArgument("workspaceId") {
                    type = NavType.StringType
                    nullable = false
                })
            }

            bottomSlideComposable(route, arguments) { entry ->
                val workspaceId = entry.arguments?.getString("workspaceId") ?: ""

                screen(
                    navController,
                    states,
                    viewModels,
                    workspaceId
                )
            }
        }

        WorkspaceScreens.forEach { (route, screen) ->
            val arguments = mutableListOf<NamedNavArgument>()

            if (route.contains("{workspaceId}")) {
                arguments.add(navArgument("workspaceId") {
                    type = NavType.StringType
                    nullable = false
                })
            }

            if (route.contains("{spaceId}")) {
                arguments.add(navArgument("spaceId") {
                    type = NavType.IntType
                    defaultValue = -1
                })
            }

            animatedComposable(route, arguments) { entry ->
                val id = entry.arguments?.getString("workspaceId") ?: ""
                val spaceId = entry.arguments?.getInt("spaceId") ?: -1
                screen(navController, snackbarHostState, states, viewModels, id, spaceId)
            }
        }

        SearchScreens.forEach { (route, screen) ->
            animatedComposable(route) {
                screen(
                    navController,
                    states,
                    viewModels
                )
            }
        }
    }
}
