package com.flux.ui.screens.workspaces

import com.flux.ui.common.readableWidth
import com.flux.navigation.Loader
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Workspaces
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.flux.navigation.FluxNavigator
import com.flux.data.model.WorkspaceModel
import com.flux.navigation.NavRoutes
import com.flux.ui.events.WorkspaceEvents
import com.flux.R
import com.flux.data.model.verifyPasskey
import com.flux.ui.common.AutoBackupNeedsPasswordInfoDialog
import com.flux.ui.common.WorkspaceFloatingToolbar
import com.flux.ui.common.SelectedToolBarRow
import com.flux.ui.state.States
import com.flux.ui.viewModel.ViewModels

@Composable
fun WorkspaceHomeScreen(
    snackbarHostState: SnackbarHostState,
    navController: FluxNavigator,
    states: States,
    viewModels: ViewModels,
) {
    val context = LocalContext.current
    val radius = states.settings.data.cornerRadius
    val density = LocalDensity.current
    val windowWidthDp = with(density) { LocalWindowInfo.current.containerSize.width.toDp() }
    val wide = windowWidthDp >= 600.dp
    val gridColumns = states.settings.data.workspaceGridColumns
    val wideCardMinWidth = if (gridColumns == 1) 350.dp else 260.dp
    val allSpaces = states.workspaceState.allWorkspaces
    val wrongPassKeyLabel = stringResource(R.string.Wrong_Passkey)
    val selectedWorkspace = remember { mutableStateListOf<WorkspaceModel>() }
    var lockedWorkspace by remember { mutableStateOf<WorkspaceModel?>(null) }
    var showAutoBackupNeedsPasswordDialog by remember { mutableStateOf(false) }
    val backupSettingsViewModel = viewModels.backupSettingsViewModel
    val settings = states.settings.data

    lockedWorkspace?.let {
        SetPasskeyDialog(onConfirmRequest = { passkey ->
            if (it.verifyPasskey(passkey)) {
                navController.navigate(NavRoutes.WorkspaceHome.withArgs(it.workspaceId))
            } else {
                Toast.makeText(context, wrongPassKeyLabel, Toast.LENGTH_SHORT).show()
            }
        }) { lockedWorkspace = null }
    }

    fun handleWorkspaceClick(space: WorkspaceModel) {
        if (space.isLocked) {
            lockedWorkspace = space
        } else {
            navController.navigate(NavRoutes.WorkspaceHome.withArgs(space.workspaceId))
        }
    }

    // --- Migration / startup check: existing users with auto-backup already on, no password yet ---
    LaunchedEffect(Unit) {
        if (backupSettingsViewModel.isAutoBackupUnsafe(settings.backupFrequency)) {
            showAutoBackupNeedsPasswordDialog = true
        }
    }

    // --- Mandatory: auto-backup on, no password (migration / post-import / live toggle) ---
    if (showAutoBackupNeedsPasswordDialog) {
        AutoBackupNeedsPasswordInfoDialog(
            onNavigate = {
                showAutoBackupNeedsPasswordDialog = false
                navController.navigate(NavRoutes.Backup.route)
            }
        )
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        topBar = {
            if (selectedWorkspace.isNotEmpty()) {
                Box(Modifier.padding(top = 42.dp)) {
                    SelectedToolBarRow(
                        false,
                        selectedWorkspace.size,
                        selectedWorkspace.containsAll(allSpaces),
                        selectedWorkspace.all { it.isPinned },
                        onTogglePin = {
                            viewModels.workspaceViewModel.onEvent(
                                WorkspaceEvents.UpsertSpaces(
                                    selectedWorkspace.toList()
                                )
                            )
                            selectedWorkspace.clear()
                        },
                        onToggleSelection = {
                            if (selectedWorkspace.containsAll(allSpaces)) {
                                selectedWorkspace.clear()
                            } else {
                                selectedWorkspace.clear()
                                selectedWorkspace.addAll(allSpaces)
                            }
                        },
                        onClear = { selectedWorkspace.clear() }
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {

            if (states.workspaceState.isLoading) {
                Loader()
            } else if (allSpaces.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.Workspaces,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(stringResource(R.string.Empty_Workspace))
                }
            }

            val vSpacing = when (gridColumns) {
                1 -> 12.dp
                2 -> 16.dp
                else -> 10.dp
            }
            LazyVerticalStaggeredGrid(
                columns = if (wide) StaggeredGridCells.Adaptive(wideCardMinWidth) else StaggeredGridCells.Fixed(gridColumns),
                modifier = Modifier
                    .fillMaxSize()
                    .readableWidth(maxWidth = 1160.dp, compactGutter = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(if (wide) 14.dp else 1.dp),
                verticalItemSpacing = if (wide) 16.dp else vSpacing,
                contentPadding = PaddingValues(
                    top = 16.dp,
                    bottom = 112.dp
                )
            ) {

                if (allSpaces.any { it.isPinned }) {
                    item(span = StaggeredGridItemSpan.FullLine) {
                        Text(
                            stringResource(R.string.Pinned),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                }

                items(allSpaces.filter { it.isPinned }, key = { it.workspaceId }) { space ->
                    WorkspaceCard(
                        gridColumns = gridColumns,
                        wide = wide,
                        iconIndex = space.icon,
                        radius = radius,
                        isLocked = space.isLocked,
                        cover = space.cover,
                        title = space.title,
                        description = space.description,
                        isSelected = selectedWorkspace.contains(space),
                        onClick = { handleWorkspaceClick(space) },
                        onLongPressed = {
                            if (selectedWorkspace.contains(space)) selectedWorkspace.remove(space)
                            else selectedWorkspace.add(space)
                        }
                    )
                }

                if (allSpaces.any { it.isPinned }) {
                    item(span = StaggeredGridItemSpan.FullLine) {
                        Text(
                            stringResource(R.string.Others),
                            modifier = Modifier.padding(vertical = 8.dp),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                }

                items(allSpaces.filter { !it.isPinned }, key = { it.workspaceId }) { space ->
                    WorkspaceCard(
                        gridColumns = gridColumns,
                        wide = wide,
                        iconIndex = space.icon,
                        radius = radius,
                        isLocked = space.isLocked,
                        cover = space.cover,
                        title = space.title,
                        description = space.description,
                        isSelected = selectedWorkspace.contains(space),
                        onClick = { handleWorkspaceClick(space) },
                        onLongPressed = {
                            if (selectedWorkspace.contains(space)) selectedWorkspace.remove(space)
                            else selectedWorkspace.add(space)
                        }
                    )
                }
            }
            WorkspaceFloatingToolbar(
                navController = navController,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}