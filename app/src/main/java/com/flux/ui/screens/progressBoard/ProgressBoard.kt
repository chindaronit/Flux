package com.flux.ui.screens.progressBoard

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.BoxWithConstraints
import com.flux.ui.common.workspaceContentWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.flux.navigation.FluxNavigator
import com.flux.R
import com.flux.data.model.ProgressBoardModel
import com.flux.data.model.WorkspaceModel
import com.flux.navigation.Loader
import com.flux.navigation.NavRoutes
import com.flux.ui.common.EmptyData
import com.flux.ui.common.SpaceSearchBar
import com.flux.ui.common.SpaceTopBar
import com.flux.ui.common.SpacesMenu
import com.flux.ui.common.convertMillisToDate
import com.flux.ui.screens.workspaces.SpacesToolBar
import com.flux.ui.state.ProgressBoardState
import com.flux.ui.state.Settings
import com.flux.ui.theme.completed
import com.flux.ui.theme.failed
import com.flux.ui.theme.pending
import java.util.UUID

@Composable
fun ProgressTrackerScreen(
    navController: FluxNavigator,
    state: ProgressBoardState,
    settings: Settings,
    workspace: WorkspaceModel,
    onShowSpaceBottomSheet: () -> Unit,
    onSpaceChange: (Int) -> Unit,
    onAddCover: () -> Unit,
    onRemoveCover: () -> Unit,
    onDeleteWorkspace: () -> Unit,
    onToggleLock: () -> Unit,
){
    val workspaceId = workspace.workspaceId
    val isLoading = state.isLoading
    val radius = settings.data.cornerRadius
    val wideBoard = LocalConfiguration.current.screenWidthDp >= 600
    var query by rememberSaveable { mutableStateOf("") }
    val boardItems = state.allItems.filter {
        it.workspaceId == workspaceId && (
            it.title.contains(query, ignoreCase = true) ||
            convertMillisToDate(it.startDate).contains(query, ignoreCase = true) ||
            convertMillisToDate(it.endDate).contains(query, ignoreCase = true)
        )
    }
    val notStartedItems = boardItems.filter { it.status == 0 }
    val inProgressItems = boardItems.filter { it.status == 1 }
    val completedItems = boardItems.filter { it.status == 2 }
    var showSpacesMenu by rememberSaveable { mutableStateOf(false) }
    var showSearchBar by rememberSaveable { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        topBar = {
            SpaceTopBar(
                scrollBehavior = scrollBehavior,
                title            = workspace.title,
                description      = workspace.description,
                cover            = workspace.cover,
                icon             = workspace.icon,
                isLocked = workspace.isLocked,
                onBackPressed = { navController.popBackStack() },
                onAddCover = onAddCover,
                onRemoveCover = onRemoveCover,
                onToggleLock = onToggleLock,
                onDeleteWorkspace = onDeleteWorkspace,
                onEditWorkspace = { navController.navigate(NavRoutes.NewWorkspace.withArgs(workspaceId)) }
            )
        },
        floatingActionButton = {
            FloatingActionButton({
                val newId = UUID.randomUUID().toString()
                navController.navigate(NavRoutes.NewProgressItem.withArgs(workspaceId, newId))
            }) {
                Icon(Icons.Default.Add, null)
            }
        }
    ) { innerPadding ->
        when {
            isLoading -> Loader()
            else ->
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding).workspaceContentWidth()
                        .padding(vertical = 12.dp)
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = if (wideBoard) 88.dp else 0.dp),
                ) {
                    item {
                        if(showSearchBar){ SpaceSearchBar(query, { query = it }, { showSearchBar = false }) }
                        else {
                            Row(
                                Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                SpacesToolBar(
                                    stringResource(R.string.progress_tracker),
                                    Icons.Default.TrackChanges,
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
                                }
                            }
                        }
                    }
                    if (wideBoard) {
                        if (boardItems.isNotEmpty()) item(key = "progress-lanes") {
                            BoxWithConstraints(Modifier.fillMaxWidth()) {
                                val gap = 12.dp
                                val laneWidth = ((maxWidth - gap * 2) / 3).coerceAtLeast(220.dp)
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(gap),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    val openItem: (ProgressBoardModel) -> Unit = {
                                        navController.navigate(NavRoutes.NewProgressItem.withArgs(workspaceId, it.itemId))
                                    }
                                    if (notStartedItems.isNotEmpty()) {
                                        BoardContainer(
                                            failed, stringResource(R.string.not_started), radius, notStartedItems,
                                            onClick = openItem, modifier = Modifier.width(laneWidth)
                                        ) {}
                                    }
                                    if (inProgressItems.isNotEmpty()) {
                                        BoardContainer(
                                            pending, stringResource(R.string.in_progress), radius, inProgressItems,
                                            onClick = openItem, modifier = Modifier.width(laneWidth)
                                        ) {}
                                    }
                                    if (completedItems.isNotEmpty()) {
                                        BoardContainer(
                                            completed, stringResource(R.string.Completed), radius, completedItems,
                                            onClick = openItem, modifier = Modifier.width(laneWidth)
                                        ) {}
                                    }
                                }
                            }
                        }
                        if (boardItems.isEmpty()) item { EmptyData() }
                    } else {
                        if(boardItems.isEmpty()) item { EmptyData() }
                        if (notStartedItems.isNotEmpty()) {
                            item {
                                BoardContainer(
                                    failed,
                                    stringResource(R.string.not_started),
                                    radius,
                                    notStartedItems,
                                    { navController.navigate(NavRoutes.NewProgressItem.withArgs(workspaceId, it.itemId)) }
                                ) { }
                            }
                        }
                        if (inProgressItems.isNotEmpty()) {
                            item {
                                BoardContainer(
                                    pending,
                                    stringResource(R.string.in_progress),
                                    radius,
                                    inProgressItems,
                                    { navController.navigate(NavRoutes.NewProgressItem.withArgs(workspaceId, it.itemId)) }
                                ) {  }
                            }
                        }
                        if (completedItems.isNotEmpty()) {
                            item {
                                BoardContainer(
                                    completed,
                                    stringResource(R.string.Completed),
                                    radius,
                                    completedItems,
                                    { navController.navigate(NavRoutes.NewProgressItem.withArgs(workspaceId, it.itemId)) }
                                ) {  }
                            }
                        }
                    }
                }
        }
    }
}