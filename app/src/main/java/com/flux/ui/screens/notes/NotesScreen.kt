package com.flux.ui.screens.notes

import androidx.compose.foundation.layout.FlowRow
import com.flux.ui.common.workspaceContentWidth
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.flux.ui.viewModel.NotesViewModel
import com.flux.data.model.NoteFolder
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.flux.ui.common.SpaceFabMenu
import com.flux.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Create
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FilterList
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.flux.navigation.FluxNavigator
import com.flux.data.model.LabelModel
import com.flux.data.model.NotesModel
import com.flux.data.model.WorkspaceModel
import com.flux.navigation.Loader
import com.flux.navigation.NavRoutes
import com.flux.ui.common.DeleteAlert
import com.flux.ui.common.EmptyData
import com.flux.ui.common.SelectedToolBarRow
import com.flux.ui.common.SpaceSearchBar
import com.flux.ui.common.SpaceTopBar
import com.flux.ui.common.SpacesMenu
import com.flux.ui.events.NotesEvents
import com.flux.ui.events.SettingEvents
import com.flux.ui.screens.todo.move
import com.flux.ui.screens.workspaces.SpacesToolBar
import com.flux.ui.state.Settings
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyStaggeredGridState
import java.util.UUID

data class FilterState(
    val sort: String? = null,
    val view: String? = null,
    val pinned: String? = null,
    val selectedLabelIds: Set<String> = emptySet()
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesScreen(
    navController: FluxNavigator,
    allLabels: List<LabelModel>,
    settings: Settings,
    workspace: WorkspaceModel,
    onShowSpaceBottomSheet: () -> Unit,
    onSpaceChange: (Int) -> Unit,
    onAddCover: () -> Unit,
    onRemoveCover: () -> Unit,
    onDeleteWorkspace: () -> Unit,
    onToggleLock: () -> Unit,
    onEvent: (NotesEvents) -> Unit,
    onSettingChange: (SettingEvents) -> Unit,
    notesViewModel: NotesViewModel
){
    var query by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    val workspaceId = workspace.workspaceId
    val isGridView = settings.data.isGridView
    val radius = settings.data.cornerRadius
    var currentFolderId by rememberSaveable(workspaceId) {
        mutableStateOf(navController.result("openNoteFolder:$workspaceId"))
    }
    val folders by remember(workspaceId) { notesViewModel.observeFolders(workspaceId) }
        .collectAsStateWithLifecycle(initialValue = null)
    val folderCounts by remember(workspaceId) { notesViewModel.observeFolderNoteCounts(workspaceId) }
        .collectAsStateWithLifecycle(initialValue = null)
    val countsByFolder = remember(folderCounts) { folderCounts?.associate { it.folderId to it.noteCount } }
    val folderNotes = key(workspaceId, currentFolderId) {
        remember(workspaceId, currentFolderId) {
            notesViewModel.observeFolderNotes(workspaceId, currentFolderId)
        }.collectAsStateWithLifecycle(initialValue = null).value
    }
    val isLoading = folders == null || folderNotes == null
    var createFolder by rememberSaveable { mutableStateOf(false) }
    var editingFolder by remember { mutableStateOf<NoteFolder?>(null) }
    var movingFolder by remember { mutableStateOf<NoteFolder?>(null) }
    var deletingFolder by remember { mutableStateOf<NoteFolder?>(null) }
    var movingNotes by rememberSaveable { mutableStateOf(false) }
    val folderList = folders.orEmpty()
    val currentFolder = folderList.find { it.id == currentFolderId }
    LaunchedEffect(folders, currentFolderId) {
        if (folders != null && currentFolderId != null && currentFolder == null) currentFolderId = null
    }
    BackHandler(enabled = currentFolderId != null) {
        currentFolderId = currentFolder?.parentId
    }
    val notesPreviewMode = settings.data.notesPreviewMode
    val columns = if(isGridView) 2 else 1
    val selectedNotes = remember { mutableStateListOf<NotesModel>() }
    LaunchedEffect(currentFolderId) { selectedNotes.clear() }
    val importSuccess = stringResource(R.string.import_success)
    val importFailed = stringResource(R.string.import_failed)
    var isToolsSheetVisible by rememberSaveable { mutableStateOf(false) }
    var showSearchBar by rememberSaveable { mutableStateOf(false) }
    var isDialogVisible by rememberSaveable { mutableStateOf(false) }
    var showSpacesMenu by rememberSaveable { mutableStateOf(false) }
    var isActionButtonExpanded by rememberSaveable { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var filterState by remember { mutableStateOf(FilterState()) }
    val labelMap = remember(allLabels) { allLabels.associateBy { it.labelId } }
    val sortByLabel = stringResource(R.string.sort_by)
    val labelName = stringResource(R.string.labels)
    val viewLabel = stringResource(R.string.view)
    val pinnedLabel = stringResource(R.string.pinned)

    val allNotes = folderNotes.orEmpty()
        .filter { note->
            note.workspaceId==workspaceId
        }

        // 🔍 Search
        .filter { note ->
            val matchesText =
                note.title.contains(query, true) ||
                        note.description.contains(query, true)

            val matchesLabel =
                note.labels.any { labelId ->
                    labelMap[labelId]?.value
                        ?.contains(query, true) == true
                }

            matchesText || matchesLabel
        }

        // 📌 Pinned filter
        .let { notes ->
            when (filterState.pinned) {
                "pinned" -> notes.filter { it.isPinned }
                "unpinned" -> notes.filter { !it.isPinned }
                else -> notes
            }
        }

        // 🏷 Label filter
        .let { notes ->
            if (filterState.selectedLabelIds.isEmpty()) notes
            else notes.filter { note ->
                note.labels.any { it in filterState.selectedLabelIds }
            }
        }

        // 🔄 Sorting
        .let { notes ->
            when (filterState.sort) {
                "latest" -> notes.sortedByDescending { it.lastEdited }
                "oldest" -> notes.sortedBy { it.lastEdited }
                else -> notes
            }
        }

    val pinnedNotes = allNotes.filter { it.isPinned }
    val unPinnedNotes = allNotes.filter { !it.isPinned }
    val showLabels = pinnedNotes.isNotEmpty()

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            try {
                val contentResolver = context.contentResolver
                val inputStream = contentResolver.openInputStream(uri)
                val content = inputStream?.bufferedReader()?.use { it.readText() } ?: ""

                // Get filename (remove extension)
                val fileName = uri.lastPathSegment
                    ?.substringAfterLast("/")
                    ?.substringBeforeLast(".")
                    ?: "Imported Note"

                // Create a new note
                val newNote = NotesModel(
                    title = fileName,
                    description = content,
                    workspaceId = workspaceId,
                    folderId = currentFolderId,
                    lastEdited = System.currentTimeMillis()
                )

                onEvent(NotesEvents.UpsertNote(newNote))
                Toast.makeText(context, importSuccess, Toast.LENGTH_SHORT).show()

            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(context, importFailed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    var reorderEnabled by rememberSaveable { mutableStateOf(false) }
    val notesList = remember(allNotes) { allNotes.toMutableStateList() }
    val lazyStaggeredGridState = rememberLazyStaggeredGridState()

    val foldersToShow = remember(folderList, currentFolderId, query) {
        folderList.filter { it.parentId == currentFolderId && it.name.contains(query, true) }
    }
    val wideFolders = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
    val headerOffset = 1 + if (wideFolders && foldersToShow.isNotEmpty()) 1 else foldersToShow.size
    val reorderState = rememberReorderableLazyStaggeredGridState(lazyStaggeredGridState) { from, to ->
        if (!reorderEnabled) return@rememberReorderableLazyStaggeredGridState

        val fromIndex = from.index - headerOffset
        val toIndex = to.index - headerOffset

        if (fromIndex in notesList.indices && toIndex in notesList.indices) {
            notesList.move(fromIndex, toIndex)
            onEvent(NotesEvents.UpdateOrder(notesList.map { it.notesId }))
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
                isLocked = workspace.isLocked,
                onBackPressed = {
                    if (currentFolderId != null) currentFolderId = currentFolder?.parentId
                    else navController.popBackStack()
                },
                onAddCover = onAddCover,
                onRemoveCover = onRemoveCover,
                onToggleLock = onToggleLock,
                onDeleteWorkspace = onDeleteWorkspace,
                onEditWorkspace = { navController.navigate(NavRoutes.NewWorkspace.withArgs(workspaceId)) }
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
                        createFolder = true
                    },
                    icon = { Icon(Icons.Default.CreateNewFolder, contentDescription = null) },
                    text = { Text(stringResource(R.string.notes_new_folder)) }
                )
                FloatingActionButtonMenuItem(
                    onClick = {
                        isActionButtonExpanded = false
                        importLauncher.launch(arrayOf("text/markdown", "text/plain"))
                    },
                    icon = { Icon(Icons.Outlined.Download, contentDescription = null) },
                    text = { Text(stringResource(R.string.notes_import_note)) }
                )
                FloatingActionButtonMenuItem(
                    onClick = {
                        isActionButtonExpanded = false
                        val newId = UUID.randomUUID().toString()
                        navController.setResult("newNoteFolder:$newId", currentFolderId)
                        navController.navigate(NavRoutes.NoteDetails.withArgs(workspaceId, newId))
                    },
                    icon = { Icon(Icons.Outlined.Create, contentDescription = null) },
                    text = { Text(stringResource(R.string.notes_create_note)) }
                )
            }
        }
    ) { innerPadding ->
        when {
            isLoading -> Loader()
            else -> {
                LazyVerticalStaggeredGrid(
                    state = lazyStaggeredGridState,
                    columns = StaggeredGridCells.Fixed(columns),
                    verticalItemSpacing = 8.dp,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(
                        top = 12.dp,
                        bottom = 80.dp
                    ),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding).workspaceContentWidth()
                        .nestedScroll(scrollBehavior.nestedScrollConnection)
                ) {
                    item(span = StaggeredGridItemSpan.FullLine) {
                        Column {
                        if (selectedNotes.isEmpty()){
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                if(showSearchBar){ SpaceSearchBar(query, { query=it }, { showSearchBar=false }) }
                                else {
                                    SpacesToolBar(
                                        stringResource(R.string.Notes),
                                        Icons.AutoMirrored.Filled.Notes,
                                        false,
                                        onMainClick = { showSpacesMenu = true },
                                        onEditClick = onShowSpaceBottomSheet
                                    )
                                    SpacesMenu(
                                        showSpacesMenu,
                                        workspace,
                                        onSpaceChange
                                    ) { showSpacesMenu = false }

                                    Row{
                                        IconButton({ showSearchBar = true }) {
                                            Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.primary)
                                        }
                                        IconButton({ isToolsSheetVisible = true }) {
                                            Icon(Icons.Outlined.FilterList, null, tint = MaterialTheme.colorScheme.primary)
                                        }
                                        IconButton(onClick = { reorderEnabled = !reorderEnabled }) {
                                            Icon(
                                                imageVector =
                                                    if (reorderEnabled) Icons.Default.LockOpen
                                                    else Icons.Default.Lock,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        else{
                            Column {
                            SelectedToolBarRow(
                                true,
                                selectedNotes.size,
                                selectedNotes.size == allNotes.size,
                                pinnedNotes.size == allNotes.size,
                                { selectedNotes.clear() },
                                { isDialogVisible = true },
                                {
                                    onEvent(NotesEvents.TogglePinMultiple(selectedNotes.toList()))
                                    selectedNotes.clear()
                                },
                                {
                                    if (allNotes.size == selectedNotes.size) {
                                        selectedNotes.clear()
                                    } else {
                                        selectedNotes.clear()
                                        selectedNotes.addAll(allNotes)
                                    }
                                }
                            )
                            androidx.compose.material3.TextButton(onClick = { movingNotes = true }) {
                                Icon(Icons.AutoMirrored.Filled.DriveFileMove, null)
                                Text(stringResource(R.string.notes_move_selected))
                            }
                            }
                        }
                        NotesFolderBreadcrumbs(folderList, currentFolderId) {
                            currentFolderId = it
                            selectedNotes.clear()
                        }
                        }
                    }
                    if (wideFolders && foldersToShow.isNotEmpty()) {
                        item(key = "workspace-folders", span = StaggeredGridItemSpan.FullLine) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                foldersToShow.forEach { folder ->
                                    androidx.compose.runtime.key(folder.id) {
                                        NotesFolderCard(
                                            folder = folder,
                                            noteCount = countsByFolder?.get(folder.id),
                                            radius = radius,
                                            isGrid = false,
                                            compactWide = true,
                                            onOpen = { currentFolderId = folder.id; selectedNotes.clear() },
                                            onRename = { editingFolder = folder },
                                            onMove = { movingFolder = folder },
                                            onDelete = { deletingFolder = folder }
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        foldersToShow.forEach { folder ->
                            item(key = "folder:${folder.id}") {
                                NotesFolderCard(
                                    folder = folder,
                                    noteCount = countsByFolder?.get(folder.id),
                                    radius = radius,
                                    isGrid = isGridView,
                                    onOpen = { currentFolderId = folder.id; selectedNotes.clear() },
                                    onRename = { editingFolder = folder },
                                    onMove = { movingFolder = folder },
                                    onDelete = { deletingFolder = folder }
                                )
                            }
                        }
                    }
                    if (allNotes.isEmpty() && foldersToShow.isEmpty()) item(span = StaggeredGridItemSpan.FullLine) { EmptyData() }

                    if (reorderEnabled) {
                        // Flat, reorderable list — pin sections are suppressed while reordering
                        itemsIndexed(
                            notesList,
                            key = { _, item -> item.notesId }
                        ) { _, note ->
                            ReorderableItem(
                                state = reorderState,
                                key = note.notesId
                            ) {
                                NotesPreviewCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    dragHandleModifier = Modifier.draggableHandle(),
                                    isReordering = true,
                                    radius = radius,
                                    isSelected = selectedNotes.contains(note),
                                    note = note,
                                    notesPreviewMode = notesPreviewMode,
                                    labels = allLabels.filter { note.labels.contains(it.labelId) }.map { it.value },
                                    onClick = { navController.navigate(NavRoutes.NoteDetails.withArgs(workspaceId, note.notesId)) },
                                    onLongPressed = {
                                        if (selectedNotes.contains(note)) {
                                            selectedNotes.remove(note)
                                        } else {
                                            selectedNotes.add(note)
                                        }
                                    }
                                )
                            }
                        }
                    } else {
                        if (showLabels) {
                            item(span = StaggeredGridItemSpan.FullLine) {
                                Text(stringResource(R.string.Pinned))
                            }
                        }
                        itemsIndexed(pinnedNotes, key = { _, note -> note.notesId }) { _, note ->
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                NotesPreviewCard(
                                    radius = radius,
                                    isSelected = selectedNotes.contains(note),
                                    note = note,
                                    notesPreviewMode = notesPreviewMode,
                                    labels = allLabels.filter { note.labels.contains(it.labelId) }.map { it.value },
                                    onClick = { navController.navigate(NavRoutes.NoteDetails.withArgs(workspaceId, note.notesId)) },
                                    onLongPressed = {
                                        if (selectedNotes.contains(note)) selectedNotes.remove(note)
                                        else selectedNotes.add(note)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }

                        if (showLabels && unPinnedNotes.isNotEmpty()) {
                            item(span = StaggeredGridItemSpan.FullLine) {
                                Text(stringResource(R.string.Others))
                            }
                        }
                        itemsIndexed(unPinnedNotes, key = { _, note -> note.notesId }) { _, note ->
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                NotesPreviewCard(
                                    radius = radius,
                                    isSelected = selectedNotes.contains(note),
                                    note = note,
                                    notesPreviewMode = notesPreviewMode,
                                    labels = allLabels.filter { note.labels.contains(it.labelId) }.map { it.value },
                                    onClick = { navController.navigate(NavRoutes.NoteDetails.withArgs(workspaceId, note.notesId)) },
                                    onLongPressed = {
                                        if (selectedNotes.contains(note)) selectedNotes.remove(note)
                                        else selectedNotes.add(note)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (createFolder || editingFolder != null) {
        NotesFolderNameDialog(
            initialName = editingFolder?.name.orEmpty(),
            onDismiss = { createFolder = false; editingFolder = null },
            onConfirm = { name ->
                notesViewModel.saveFolder(editingFolder?.copy(name = name)
                    ?: NoteFolder(workspaceId = workspaceId, parentId = currentFolderId, name = name))
                createFolder = false
                editingFolder = null
            }
        )
    }
    movingFolder?.let { folder ->
        NotesFolderPicker(folderList, excludedFolderId = folder.id, onDismiss = { movingFolder = null }) { destination ->
            notesViewModel.saveFolder(folder.copy(parentId = destination))
            movingFolder = null
        }
    }
    if (movingNotes) {
        NotesFolderPicker(folderList, onDismiss = { movingNotes = false }) { destination ->
            notesViewModel.moveNotes(workspaceId, selectedNotes.map { it.notesId }, destination)
            selectedNotes.clear()
            movingNotes = false
        }
    }
    deletingFolder?.let { folder ->
        NotesDeleteFolderDialog(folder.name, onDismiss = { deletingFolder = null }) { deleteContents ->
            notesViewModel.deleteFolder(workspaceId, folder.id, deleteContents)
            deletingFolder = null
        }
    }
    if (isDialogVisible) {
        DeleteAlert(onConfirmation = {
            onEvent(NotesEvents.DeleteNotes(selectedNotes.toList()))
            selectedNotes.clear()
            isDialogVisible = false
        }, onDismissRequest = { isDialogVisible = false })
    }

    if(isToolsSheetVisible) {
        NotesFilterSheet(
            filterState.copy(view = if(isGridView) "grid" else "list"),
            allLabels,
            rememberBottomSheetState(initialValue = SheetValue.Hidden),
            onDismiss = { isToolsSheetVisible = false },
        ) { single, multi ->
            filterState = FilterState(
                sort = single[sortByLabel],
                view = single[viewLabel],
                pinned = single[pinnedLabel],
                selectedLabelIds = multi[labelName] ?: emptySet()
            )

            if(isGridView && single[viewLabel]=="list" || !isGridView && single[viewLabel]=="grid"){
                onSettingChange(SettingEvents.UpdateSettings(settings.data.copy(isGridView=(single[viewLabel]=="grid"))))
            }
        }
    }
}