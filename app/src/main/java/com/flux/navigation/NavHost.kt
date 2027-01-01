package com.flux.navigation

import com.flux.ui.screens.events.CombinedCalendarScreen
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import android.os.Build
import android.os.Bundle
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.flux.ui.common.WorkspaceNavigationFrame
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.flux.R
import com.flux.data.model.verifyPasskey
import com.flux.ui.screens.workspaces.SetPasskeyDialog
import androidx.annotation.RequiresApi
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import com.flux.ui.state.States
import com.flux.ui.viewModel.ViewModels

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
fun AppNavHost(
    snackbarHostState: SnackbarHostState,
    viewModels: ViewModels,
    states: States,
    reminderLink: Uri? = null,
    onReminderConsumed: () -> Unit = {},
) {
    val stack = rememberNavBackStack(FluxRoute(NavRoutes.AuthScreen.route))
    val results = rememberSaveable { Bundle() }
    val navController = remember(stack, results) { FluxNavigator(stack, results) }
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
    val ready = (navController.currentRoute != NavRoutes.AuthScreen.route) &&
        (navController.currentRoute != NavRoutes.StorageSelection.route) &&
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
        if ((reminderLink != null) && ready) {
            if ((space == null) || (workspace == null) || (parts.size != 3)) onReminderConsumed()
            else if (!workspace.isLocked) openReminder()
        }
    }
    if (reminderLink != null && ready && space != null && workspace?.isLocked == true && parts.size == 3) {
        SetPasskeyDialog(
            onConfirmRequest = { passkey ->
                if (workspace.verifyPasskey(passkey)) openReminder()
                else Toast.makeText(context, wrongPasskey, Toast.LENGTH_SHORT).show()
            },
            onDismissRequest = onReminderConsumed,
        )
    }
    val destinations = buildMap<String, @Composable (RouteArguments) -> Unit> {
        NotesScreens.forEach { [route, screen] ->
            put(route) { args ->
                val notesId = args.optional("notesId") ?: ""
                val workspaceId = args.optional("workspaceId") ?: ""

                screen(
                    navController,
                    notesId,
                    workspaceId,
                    states,
                    viewModels,
                )
            }
        }

        AuthScreen.forEach { [route, screen] ->
            put(route) {
                screen(
                    navController,
                    states
                )
            }
        }

        ProgressBoardScreens.forEach { [route, screen] ->
            put(route) { args ->
                val itemId = args.optional("itemId") ?: ""
                val workspaceId = args.optional("workspaceId") ?: ""

                screen(
                    navController,
                    itemId,
                    workspaceId,
                    states,
                    viewModels,
                )
            }
        }

        StorageSelectionScreen.forEach { [route, screen] ->
            put(route) {
                screen(
                    navController,
                    states,
                    viewModels,
                )
            }
        }

        JournalScreens.forEach { [route, screen] ->
            put(route) { args ->
                val journalId = args.optional("journalId") ?: ""
                val workspaceId = args.optional("workspaceId") ?: ""
                val journalDateTime = args.long("journalDateTime")

                screen(
                    navController,
                    journalId,
                    journalDateTime,
                    workspaceId,
                    states,
                    viewModels,
                )
            }
        }

        TodoScreens.forEach { [route, screen] ->
            put(route) { args ->
                val listId = args.optional("listId") ?: ""
                val workspaceId = args.optional("workspaceId") ?: ""

                screen(
                    navController,
                    listId,
                    workspaceId,
                    states,
                    viewModels,
                )
            }
        }

        HabitScreens.forEach { [route, screen] ->
            put(route) { args ->
                val habitId = args.optional("habitId") ?: ""
                val workspaceId = args.optional("workspaceId") ?: ""

                screen(
                    navController,
                    habitId,
                    workspaceId,
                    states,
                    viewModels,
                )
            }
        }

        SettingsScreens.forEach { [route, screen] ->
            put(route) {
                screen(
                    navController,
                    snackbarHostState,
                    states,
                    viewModels,
                )
            }
        }

        put(NavRoutes.Calendar.route) {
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

        EventScreens.forEach { [route, screen] ->
            put(route) { args ->
                val workspaceId = args.optional("workspaceId") ?: ""
                val eventId = args.optional("eventId") ?: ""
                val instanceDate = args.long("instanceDate")
                val eventDate = args.long("eventDate")

                screen(
                    navController,
                    states,
                    viewModels,
                    eventId,
                    workspaceId,
                    instanceDate,
                    eventDate,
                    args.optional("occurrenceKey"),
                )
            }
        }

        LabelScreens.forEach { [route, screen] ->
            put(route) { args ->
                val workspaceId = args.optional("workspaceId") ?: ""

                screen(
                    navController,
                    states,
                    viewModels,
                    workspaceId
                )
            }
        }

        WorkspaceScreens.forEach { [route, screen] ->
            put(route) { args ->
                val id = args.optional("workspaceId") ?: ""
                val spaceId = args.optional("spaceId")?.toIntOrNull() ?: -1
                screen(navController, snackbarHostState, states, viewModels, id, spaceId)
            }
        }

        SearchScreens.forEach { [route, screen] ->
            put(route) {
                screen(
                    navController,
                    states,
                    viewModels,
                )
            }
        }
    }
    val topLevelRoutes = setOf(
        NavRoutes.Workspace.route, NavRoutes.Search.route,
        NavRoutes.Calendar.route, NavRoutes.Settings.route
    )
    val listDetail = rememberListDetailSceneStrategy<NavKey>()
    val currentRoute = navController.currentRoute
    val settingsDetail = currentRoute != NavRoutes.Settings.route && currentRoute in SettingsScreens
    val selectedRoute = if (settingsDetail) NavRoutes.Settings.route else currentRoute
    WorkspaceNavigationFrame(
        navController = navController,
        selectedRoute = selectedRoute,
        showNavigation = selectedRoute in topLevelRoutes,
        showCreateAction = currentRoute == NavRoutes.Workspace.route
    ) {
        NavDisplay(
            backStack = stack,
            onBack = { navController.handleBack() },
            predictivePopTransitionSpec = {
                EnterTransition.None togetherWith slideOutHorizontally(
                    targetOffsetX = { it },
                    animationSpec = tween(220)
                )
            },
            sceneStrategies = if (settingsDetail) listOf(listDetail) else emptyList(),
        ) { key ->
                val route = (key as FluxRoute).path
                val [pattern, screen, args] = destinations.entries.firstNotNullOfOrNull { [pattern, screen] ->
                    RouteArguments.match(pattern, route)?.let { Triple(pattern, screen, it) }
                } ?: error("Unknown Flux destination: $route")
                val metadata = when (pattern) {
                    NavRoutes.Settings.route -> ListDetailSceneStrategy.listPane() +
                        ListDetailSceneStrategy.preferredPaneSize(width = 0.5f)
                    in SettingsScreens -> ListDetailSceneStrategy.detailPane() +
                        ListDetailSceneStrategy.preferredPaneSize(width = 0.5f)
                    else -> emptyMap()
                }
                NavEntry(key, metadata = metadata) {
                    ProvideBackActionOwner(navController, key) { screen(args) }
                }
        }
    }
}
