package com.flux.ui.screens.notes

import com.flux.ui.common.readableWidth
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.webkit.WebView
import android.widget.Toast
import com.flux.navigation.NavigationExitHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LabelImportant
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastJoinToString
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.flux.navigation.FluxNavigator
import com.flux.R
import com.flux.data.model.JournalModel
import com.flux.data.model.LabelModel
import com.flux.data.model.NotesModel
import com.flux.data.model.SocialModel
import com.flux.data.model.TodoItem
import com.flux.data.model.TodoModel
import com.flux.data.model.WorkspaceModel
import com.flux.data.model.getSocialCategory
import androidx.compose.ui.window.Dialog
import com.flux.navigation.Loader
import com.flux.navigation.NavRoutes
import com.flux.other.shared.Constants
import com.flux.other.shared.HeaderNode
import com.flux.other.documents.UnsupportedDocument
import com.flux.other.shared.ensureStorageRoot
import com.flux.other.shared.printPdf
import com.flux.other.shared.shareNote
import com.flux.ui.common.DeleteAlert
import com.flux.ui.common.NoteDetailsTopBar
import com.flux.ui.common.convertMillisToDate
import com.flux.ui.events.NotesEvents
import com.flux.ui.state.TextState
import com.flux.ui.viewModel.NotesViewModel
import com.flux.ui.viewModel.SettingsViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import com.flux.other.media.AudioRecorder
import com.flux.other.shared.ConvertType
import com.flux.other.shared.DataCopyType
import com.flux.ui.common.DataCopyDialog
import com.flux.ui.common.SocialCategoryCard
import com.flux.ui.common.SocialDialog
import com.flux.ui.common.convertMillisToTime
import com.flux.ui.events.JournalEvents
import com.flux.ui.events.TodoEvents
import com.flux.ui.events.WorkspaceEvents
import kotlinx.coroutines.channels.Channel

data class PendingSocialDelete(
    val index: Int,
    val item: SocialModel
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun NoteDetails(
    navController: FluxNavigator,
    workspaces: List<WorkspaceModel>,
    outline: HeaderNode,
    aboutNotes: TextState,
    workspaceId: String,
    fontNumber: Int,
    isDarkMode: Boolean,
    isLintValid: Boolean,
    isLineNumbersVisible: Boolean,
    startWithReadView: Boolean,
    note: NotesModel,
    rootUri: String?,
    allLabels: List<LabelModel>,
    settingsViewModel: SettingsViewModel,
    notesViewModel: NotesViewModel,
    onNotesEvents: (NotesEvents) -> Unit,
    onJournalEvents: (JournalEvents) -> Unit,
    onTodoEvents: (TodoEvents) -> Unit,
    onWorkspaceEvents: (WorkspaceEvents) -> Unit
) {
    val textFieldStateSaver = Saver<TextFieldState, String>(
        save = { it.text.toString() },
        restore = { TextFieldState(it) }
    )
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)
    val hasContent = remember(note.notesId) { note.title.isNotBlank() || note.description.isNotBlank() }
    val recorder = AudioRecorder(context)
    val pagerState = rememberPagerState(
        initialPage = if (startWithReadView && hasContent) 1 else 0,
        pageCount = { 2 }
    )
    val titleState = rememberSaveable(saver = textFieldStateSaver) { TextFieldState(note.title) }
    val contentState = rememberSaveable(saver = textFieldStateSaver) { TextFieldState(note.description) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showShareNotesDialog by remember { mutableStateOf(false) }
    var showSaveNotesDialog by remember { mutableStateOf(false) }
    var showOutlineSheet by remember { mutableStateOf(false) }
    var selectedHeader by remember { mutableStateOf<IntRange?>(null) }
    var searchState by remember { mutableStateOf(FindAndReplaceState()) }
    var isSearching by remember { mutableStateOf(false) }
    var showAboutNotes by rememberSaveable { mutableStateOf(false) }
    var showLinkDialog by rememberSaveable { mutableStateOf(false) }
    var showSocialDialog by rememberSaveable { mutableStateOf(false) }
    var showTaskDialog by rememberSaveable { mutableStateOf(false) }
    var showTableDialog by rememberSaveable { mutableStateOf(false) }
    var showListDialog by rememberSaveable { mutableStateOf(false) }
    var showAudioRecorder by rememberSaveable { mutableStateOf(false) }
    var showSelectLabels by rememberSaveable { mutableStateOf(false) }
    var showDataCopyDialog by remember { mutableStateOf(false) }
    var showConvertDialog by remember { mutableStateOf(false) }
    var isPinned by rememberSaveable(note.notesId) { mutableStateOf(note.isPinned) }
    val noteLabelIds = rememberSaveable {
        mutableStateListOf<String>().apply {
            addAll(note.labels)
        }
    }
    val folderList by remember(workspaceId) { notesViewModel.observeFolders(workspaceId) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    var selectedFolderId by rememberSaveable(note.notesId) { mutableStateOf(note.folderId) }
    var showFolderPicker by remember { mutableStateOf(false) }
    val currentWorkspace = workspaces.find { it.workspaceId == workspaceId }
    val isReadView by remember { derivedStateOf { pagerState.currentPage == 1 } }
    var readWebView by remember { mutableStateOf<WebView?>(null) }
    val cloneString = stringResource(R.string.clone_created_successfully)
    val contentCopiedString = stringResource(R.string.content_copied)
    val contentMovedString = stringResource(R.string.content_moved)
    val successString = stringResource(R.string.success)
    val socialCategoryList = getSocialCategory()
    val socialLinksSaver = Saver<SnapshotStateList<SocialModel>, String>(
        save = { Json.encodeToString(it.toList()) },
        restore = { encoded ->
            mutableStateListOf<SocialModel>().apply {
                addAll(Json.decodeFromString<List<SocialModel>>(encoded))
            }
        }
    )

    val socialLinks = rememberSaveable(saver = socialLinksSaver) {
        mutableStateListOf<SocialModel>().apply { addAll(note.socialLinks) }
    }
    var selectedSocialModel by remember { mutableStateOf<SocialModel?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val deleteChannel = remember { Channel<PendingSocialDelete>(Channel.UNLIMITED) }
    val undoLabel = stringResource(R.string.undo)
    val socialRemovedLabel = stringResource(R.string.social_link_removed)

    LaunchedEffect(Unit) {
        for ((index, item) in deleteChannel) {
            val result = snackbarHostState.showSnackbar(
                message = socialRemovedLabel,
                actionLabel = undoLabel,
                withDismissAction = true,
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                socialLinks.add(index.coerceAtMost(socialLinks.size), item)
            }
        }
    }

    LaunchedEffect(searchState.searchWord, contentState.text) {
        withContext(Dispatchers.Default) {
            searchState = searchState.copy(
                matchCount = if (searchState.searchWord.isNotBlank())
                    Regex.escape(searchState.searchWord).toRegex()
                        .findAll(contentState.text)
                        .count()
                else 0
            )
        }
    }

    val rootPicker =
        rememberLauncherForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->
            val uri = result.data?.data ?: return@rememberLauncherForActivityResult
            settingsViewModel.saveRootUri(uri)
        }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris -> if (uris.isNotEmpty()) { onNotesEvents(NotesEvents.ImportImages(context, uris, contentState)) } }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) { onNotesEvents(NotesEvents.ImportVideo(context, uri, contentState)) } }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            onNotesEvents(NotesEvents.ImportAudio(context, uri, contentState))
        }
    }

    val readerSource = contentState.text.toString()
    val readerMarkdown = remember(readerSource) {
        notesViewModel.renderReaderMarkdown(readerSource)
    }

    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    LaunchedEffect(isReadView) {
        if (!isReadView) showOutlineSheet = false
        keyboardController?.hide()
        focusManager.clearFocus()
        isSearching = false
    }

    val currentNote by rememberUpdatedState(note)
    var lastQueuedNote by remember(note.notesId) { mutableStateOf<NotesModel?>(null) }

    fun onSaveNote() {
        val newTitle = titleState.text.toString()
        val newDescription = contentState.text.toString()

        val previous = lastQueuedNote ?: currentNote
        val updated = currentNote.copy(
            folderId = selectedFolderId,
            title = newTitle,
            description = newDescription,
            isPinned = isPinned,
            lastEdited = previous.lastEdited,
            labels = noteLabelIds.toList(),
            socialLinks = socialLinks.toList()
        )
        if (updated == previous) return

        val queued = updated.copy(lastEdited = System.currentTimeMillis())
        lastQueuedNote = queued
        onNotesEvents(NotesEvents.UpsertNote(queued))
    }

    var pendingDocument by rememberSaveable { mutableStateOf<Uri?>(null) }
    var importingDocument by remember { mutableStateOf(false) }

    fun attachDocument(source: Uri, selectedRoot: Uri? = null) {
        importingDocument = true
        scope.launch {
            try {
                val link = notesViewModel.attachDocument(context, source, selectedRoot)
                contentState.edit { addInNewLine("\n$link\n\n") }
                onSaveNote()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val message = if (error is UnsupportedDocument) R.string.note_document_unsupported
                    else R.string.note_document_import_failed
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            } finally {
                importingDocument = false
            }
        }
    }

    val documentRootPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { root ->
        val source = pendingDocument
        pendingDocument = null
        if (root != null && source != null) attachDocument(source, root)
    }
    val documentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { source ->
        if (source != null) scope.launch {
            if (settingsViewModel.isStorageReady()) {
                attachDocument(source)
            } else {
                pendingDocument = source
                documentRootPicker.launch(null)
            }
        }
    }
    if (importingDocument) {
        Dialog(onDismissRequest = {}) { Loader() }
    }

    NavigationExitHandler { onSaveNote(); navController.popBackStack() }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                onSaveNote()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val wideEditor = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = Modifier.imePadding(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        topBar = {
            NoteDetailsTopBar(
                isPinned = isPinned,
                isReadView = isReadView,
                isSearching= isSearching,
                onBackPressed = { onSaveNote(); navController.popBackStack() },
                onOutlineClicked = {
                    onNotesEvents(NotesEvents.CalculateOutline(contentState.text.toString()))
                    showOutlineSheet=true },
                onFolderClicked = { showFolderPicker = true },
                onReadClick = { scope.launch { pagerState.animateScrollToPage(1) } },
                onEditClick = { scope.launch { pagerState.animateScrollToPage(0) } },
                onSearchClick = { isSearching= !isSearching },
                onTogglePinned = { isPinned = !isPinned },
                onDelete = { showDeleteDialog=true },
                onAddLabel = { showSelectLabels = true },
                onAboutClicked = {
                    onNotesEvents(NotesEvents.CalculateTextState(contentState.text.toString()))
                    showAboutNotes=true },
                onShareNote = { showShareNotesDialog=true },
                onSaveNote = {
                    ensureStorageRoot(
                        scope = scope,
                        settingsViewModel = settingsViewModel,
                        rootPicker = rootPicker
                    ) { showSaveNotesDialog = true } },
                onPrintNote = { printPdf(context as Activity, readWebView, titleState.text.toString()) },
                onCloneNote = {
                    onNotesEvents(NotesEvents.UpsertNote(NotesModel(title = "Clone ${titleState.text}", description = contentState.text.toString(), workspaceId = workspaceId, labels = noteLabelIds, socialLinks = socialLinks)))
                    Toast.makeText(context, cloneString, Toast.LENGTH_SHORT).show()
                },
                onConvertNote = { showConvertDialog = true },
                onCopyNote = { showDataCopyDialog = true }
            )
        },
        bottomBar = {
            AnimatedVisibility(
                visible = !isReadView,
                enter = slideInVertically { fullHeight -> fullHeight },
                exit = slideOutVertically { fullHeight -> fullHeight }) {
                Box(if (wideEditor) Modifier.noteEditorWidth() else Modifier) {
                    MarkdownEditorRow(
                        canRedo = contentState.undoState.canRedo,
                        canUndo = contentState.undoState.canUndo,
                        onEdit = { onMarkdownKeyPressed(it, contentState, null) },
                        onTableButtonClick = { showTableDialog = true },
                        onListButtonClick = { showListDialog = true },
                        onTaskButtonClick = { showTaskDialog = true },
                        onLinkButtonClick = { showLinkDialog = true },
                        onSocialButtonClick = { showSocialDialog = true },
                        onRecordAudioClick = {
                            ensureStorageRoot(
                                scope = scope,
                                settingsViewModel = settingsViewModel,
                                rootPicker = rootPicker
                            ) {
                                showAudioRecorder=true
                            }
                        },
                        // Providers often label scripts and source files as generic binary streams.
                        onDocumentClick = { documentPicker.launch(arrayOf("*/*")) },
                        onImageButtonClick = {
                            ensureStorageRoot(
                                scope = scope,
                                settingsViewModel = settingsViewModel,
                                rootPicker = rootPicker
                            ) { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                        },
                        onAudioButtonClick = {
                            ensureStorageRoot(
                                scope = scope,
                                settingsViewModel = settingsViewModel,
                                rootPicker = rootPicker
                            ) { audioPickerLauncher.launch("audio/*") }
                        },
                        onVideoButtonClick = {
                            ensureStorageRoot(
                                scope = scope,
                                settingsViewModel = settingsViewModel,
                                rootPicker = rootPicker
                            ) { videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
                        }
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding).then(if (wideEditor) Modifier else Modifier.readableWidth(maxWidth = 820.dp))) {
            AnimatedContent(
                modifier = Modifier.then(if (wideEditor) Modifier.noteEditorWidth() else Modifier)
                    .fillMaxWidth().padding(bottom = 4.dp),
                targetState = isSearching,
                contentAlignment = Alignment.TopCenter
            ) {
                Column {
                    if (it) FindAndReplaceField(
                        state = searchState,
                        onStateUpdate = { state -> searchState = state })
                    else BasicTextField(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        state = titleState,
                        readOnly = isReadView,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        textStyle = MaterialTheme.typography.headlineSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                        decorator = { innerTextField ->
                            TextFieldDefaults.DecorationBox(
                                value = titleState.text.toString(),
                                innerTextField = innerTextField,
                                enabled = true,
                                singleLine = true,
                                visualTransformation = VisualTransformation.None,
                                interactionSource = remember { MutableInteractionSource() },
                                placeholder = {
                                    Text(
                                        modifier = Modifier.fillMaxWidth(),
                                        text = stringResource(R.string.Title),
                                        style = MaterialTheme.typography.headlineSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
                                    )
                                },
                                contentPadding = PaddingValues(0.dp),
                                container = {}
                            )
                        }
                    )

                    if (noteLabelIds.isNotEmpty() || socialLinks.isNotEmpty()) {
                        LazyRow(modifier = Modifier.padding(start = 12.dp, top = 2.dp, bottom = 2.dp, end = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            items(allLabels.filter { l-> noteLabelIds.contains(l.labelId) }) { label ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(MaterialTheme.colorScheme.primaryContainer)
                                        .clickable { showSelectLabels=true }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Default.LabelImportant,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        Text(
                                            label.value,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    }
                                }
                            }
                            items(socialLinks) { item ->
                                val category = socialCategoryList[item.category]

                                SocialCategoryCard(
                                    title = item.title,
                                    cardContainerColor = category.containerColor,
                                    cardContentColor = category.contentColor,
                                    icon = category.icon,
                                    onClick = {
                                        if(isReadView){
                                            val intent = Intent(
                                                Intent.ACTION_VIEW,
                                                item.link.toUri()
                                            )
                                            context.startActivity(intent)
                                        }
                                        else{
                                            val index = socialLinks.indexOf(item)
                                            if (index != -1) {
                                                socialLinks.removeAt(index)
                                                deleteChannel.trySend(PendingSocialDelete(index, item))
                                            }
                                        }
                                    },
                                    onLongPress = {
                                        selectedSocialModel=item
                                        showSocialDialog=true
                                    }
                                )
                            }
                        }
                    }
                }
            }

            /*-------------------------------------------------*/
            val scrollState = rememberScrollState()
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                userScrollEnabled = false
            ) { currentPage: Int ->
                when (currentPage) {
                    0 -> {
                        StandardTextField(
                            modifier = Modifier.fillMaxSize(),
                            state = contentState,
                            readMode = isReadView,
                            showLineNumbers = isLineNumbersVisible,
                            wideEditor = wideEditor,
                            scrollState = scrollState,
                            isLintActive = isLintValid,
                            headerRange = selectedHeader,
                            findAndReplaceState = searchState,
                            onFindAndReplaceUpdate = { searchState = it }
                        )
                    }

                    1 -> {
                        ReadView(
                            modifier = Modifier.fillMaxSize().then(if (wideEditor) Modifier.noteEditorWidth() else Modifier),
                            html = readerMarkdown.html,
                            documents = readerMarkdown.documents,
                            documentToken = readerMarkdown.token.takeIf { isReadView },
                            onTaskToggle = { token, offset, checked ->
                                if (isReadView && token == readerMarkdown.token &&
                                    offset in readerMarkdown.taskOffsets &&
                                    contentState.text.toString() == readerSource
                                ) {
                                    contentState.edit { replace(offset, offset + 1, if (checked) "x" else " ") }
                                    onSaveNote()
                                }
                            },
                            scrollState = scrollState,
                            rootUri = rootUri,
                            isAppInDarkMode = isDarkMode,
                            fontNumber = fontNumber,
                            onWebViewReady = { readWebView = it }
                        )
                    }
                }
            }
        }
    }

    if (showFolderPicker) {
        NotesFolderPicker(folderList, onDismiss = { showFolderPicker = false }) { destination ->
            selectedFolderId = destination
            showFolderPicker = false
        }
    }

    OutlineBottomSheet(showOutlineSheet, outline, sheetState, onHeaderClick = { selectedHeader = it } ) { showOutlineSheet=false }

    if (showLinkDialog) {
        LinkDialog(onDismissRequest = { showLinkDialog = false }) { linkName, linkUri ->
            val insertText = "[${linkName}](${linkUri})"
            onMarkdownKeyPressed(Constants.Editor.TEXT, contentState, insertText)
        }
    }

    if (showTableDialog) {
        TableDialog(onDismissRequest = { showTableDialog = false }) { row, column ->
            onMarkdownKeyPressed(Constants.Editor.TABLE, contentState, "$row,$column")
        }
    }

    if (showListDialog) {
        ListDialog(onDismissRequest = { showListDialog = false }) {
            onMarkdownKeyPressed(Constants.Editor.LIST, contentState, it.fastJoinToString(separator = "\n"))
        }
    }

    if(showSocialDialog){
        SocialDialog(
            socialModel = selectedSocialModel,
            onConfirm = { social ->
                val updated = social.copy(
                    notesId = note.notesId,
                    workspaceId = note.workspaceId
                )

                val index = socialLinks.indexOfFirst { it.socialId == updated.socialId }

                if (index == -1) { socialLinks.add(updated) }
                else { socialLinks[index] = updated }
            },
            onDismiss = {
                showSocialDialog = false
                selectedSocialModel = null
            }
        )
    }

    if (showTaskDialog) {
        TaskDialog(onDismissRequest = { showTaskDialog = false }) {
            onMarkdownKeyPressed(Constants.Editor.TASK, contentState, Json.encodeToString<List<TaskItem>>(it))
        }
    }

    if(showDeleteDialog){
        DeleteAlert(onConfirmation = {
            onNotesEvents(NotesEvents.DeleteNote(note))
            navController.popBackStack()
            showDeleteDialog=false
        }, onDismissRequest = { showDeleteDialog=false })
    }

    if (showSelectLabels) {
        SelectLabelDialog(noteLabelIds, allLabels,
            onConfirmation = {
                noteLabelIds.clear()
                noteLabelIds.addAll(it)
            },
            onDismissRequest = { showSelectLabels = false },
            onAddLabel = { navController.navigate(NavRoutes.EditLabels.withArgs(workspaceId)) }
        )
    }

    if(showShareNotesDialog){
        ShareDialog( true, {
            shareNote(
                context = context,
                exportType = it,
                noteTitle = titleState.text.toString(),
                noteDescription = contentState.text.toString(),
                notesViewModel = notesViewModel,
                readWebView = readWebView
            )
            showShareNotesDialog = false
        }){ showShareNotesDialog = false }
    }

    if(showSaveNotesDialog){
        ShareDialog( false, {
            onNotesEvents(NotesEvents.ExportNote(context, it, titleState.text.toString(), contentState.text.toString(), readWebView))
            showSaveNotesDialog = false
        }){
            showSaveNotesDialog = false
        }
    }

    if(showDataCopyDialog){
        DataCopyDialog(
            workspaces.filterNot { it.workspaceId == workspaceId },
            { dataCopyType, selectedWorkspaces ->
                if(selectedWorkspaces.isEmpty()) return@DataCopyDialog
                when(dataCopyType){
                    DataCopyType.COPY -> {
                        selectedWorkspaces.forEach { workspace ->
                            if(!workspace.selectedSpaces.contains(1)){
                                onWorkspaceEvents(WorkspaceEvents.UpsertSpace(workspace.copy(selectedSpaces = workspace.selectedSpaces + 1)))
                            }
                            onNotesEvents(NotesEvents.UpsertNote(NotesModel(title = titleState.text.toString(), description = contentState.text.toString(), workspaceId = workspace.workspaceId)))
                        }

                        Toast.makeText(context, contentCopiedString, Toast.LENGTH_SHORT).show()
                    }
                    DataCopyType.MOVE -> {
                        selectedWorkspaces.forEach { workspace ->
                            if(!workspace.selectedSpaces.contains(1)){
                                onWorkspaceEvents(WorkspaceEvents.UpsertSpace(workspace.copy(selectedSpaces = workspace.selectedSpaces + 1)))
                            }
                            onNotesEvents(NotesEvents.UpsertNote(NotesModel(title = titleState.text.toString(), description = contentState.text.toString(), workspaceId = workspace.workspaceId)))
                        }

                        navController.popBackStack()
                        Toast.makeText(context, contentMovedString, Toast.LENGTH_SHORT).show()
                        onNotesEvents(NotesEvents.DeleteNote(note))
                    }
                }
            }
        ) { showDataCopyDialog = false }
    }

    if(showAudioRecorder){
        RecordAudioDialog(context, recorder, {onNotesEvents(NotesEvents.ImportAudio(context, it!!, contentState))}) {
            showAudioRecorder=false
        }
    }

    if(showConvertDialog){
        ConvertNotesDialog ({ type ->
            when(type){
                ConvertType.TODO -> {
                    val todo = TodoModel(
                        workspaceId = note.workspaceId,
                        title = titleState.text.toString(),
                        items = contentState.text.toString()
                            .lineSequence()
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .map { line ->
                                TodoItem(
                                    value = line
                                )
                            }
                            .toList()
                    )
                    if(!currentWorkspace!!.selectedSpaces.contains(2)){
                        onWorkspaceEvents(WorkspaceEvents.UpsertSpace(currentWorkspace.copy(selectedSpaces = currentWorkspace.selectedSpaces + 2)))
                    }
                    onTodoEvents(TodoEvents.UpsertList(context, false, todo))

                    navController.popBackStack()
                    onNotesEvents(NotesEvents.DeleteNote(note))
                }
                ConvertType.JOURNAL -> {
                    if(!currentWorkspace!!.selectedSpaces.contains(4)){
                        onWorkspaceEvents(WorkspaceEvents.UpsertSpace(currentWorkspace.copy(selectedSpaces = currentWorkspace.selectedSpaces + 4)))
                    }
                    onJournalEvents(JournalEvents.UpsertEntry(JournalModel(text = contentState.text.toString(), workspaceId = workspaceId, labels = noteLabelIds)))

                    navController.popBackStack()
                    onNotesEvents(NotesEvents.DeleteNote(note))
                }
                else -> {}
            }

            Toast.makeText(context, successString, Toast.LENGTH_SHORT).show()
            showConvertDialog=false
        }) {
            showConvertDialog=false
        }
    }

    NotesInfoBottomSheet(
        isVisible = showAboutNotes,
        words = aboutNotes.wordCountWithPunctuation,
        characters = aboutNotes.charCount,
        lastEdited = "${convertMillisToDate(note.lastEdited)}, ${convertMillisToTime(note.lastEdited)}",
        sheetState = sheetState,
        paragraph = aboutNotes.paragraphCount,
        wordsWithoutPunctuations = aboutNotes.wordCountWithoutPunctuation,
        lines = aboutNotes.lineCount
        ) { showAboutNotes=false }

}

@OptIn(ExperimentalFoundationApi::class)
fun onMarkdownKeyPressed(key: String, contentState: TextFieldState, value: String?) {
    return when (key) {
        Constants.Editor.UNDO -> contentState.undoState.undo()
        Constants.Editor.REDO -> contentState.undoState.redo()
        Constants.Editor.H1 -> contentState.edit { addHeader(1) }
        Constants.Editor.H2 -> contentState.edit { addHeader(2) }
        Constants.Editor.H3 -> contentState.edit { addHeader(3) }
        Constants.Editor.H4 -> contentState.edit { addHeader(4) }
        Constants.Editor.H5 -> contentState.edit { addHeader(5) }
        Constants.Editor.H6 -> contentState.edit { addHeader(6) }
        Constants.Editor.BOLD -> contentState.edit { bold() }
        Constants.Editor.ITALIC -> contentState.edit { italic() }
        Constants.Editor.UNDERLINE -> contentState.edit { underline() }
        Constants.Editor.STRIKETHROUGH -> contentState.edit { strikeThrough() }
        Constants.Editor.MARK -> contentState.edit { highlight() }
        Constants.Editor.INLINE_CODE -> contentState.edit { inlineCode() }
        Constants.Editor.INLINE_BRACKETS -> contentState.edit { inlineBrackets() }
        Constants.Editor.INLINE_BRACES -> contentState.edit { inlineBraces() }
        Constants.Editor.INLINE_MATH -> contentState.edit { inlineMath() }
        Constants.Editor.QUOTE -> contentState.edit { quote() }
        Constants.Editor.NOTE -> contentState.edit { alert(key.uppercase()) }
        Constants.Editor.TIP -> contentState.edit { alert(key.uppercase()) }
        Constants.Editor.IMPORTANT -> contentState.edit { alert(key.uppercase()) }
        Constants.Editor.WARNING -> contentState.edit { alert(key.uppercase()) }
        Constants.Editor.CAUTION -> contentState.edit { alert(key.uppercase()) }
        Constants.Editor.TAB -> contentState.edit { tab() }
        Constants.Editor.UN_TAB -> contentState.edit { unTab() }
        Constants.Editor.RULE -> contentState.edit { addRule() }
        Constants.Editor.DIAGRAM -> contentState.edit { addMermaid() }
        Constants.Editor.TEXT -> contentState.edit { add(value!!) }
        Constants.Editor.TABLE -> contentState.edit { addTable(value!!.substringBefore(",", "1").toInt(), value.substringAfter(",", "1").toInt()) }
        Constants.Editor.TASK -> {
            val taskList = Json.decodeFromString<List<TaskItem>>(value!!)
            taskList.forEach { contentState.edit { addTask(it.task, it.checked) } }
        }
        Constants.Editor.LIST -> contentState.edit { addInNewLine(value!!) }
        else -> {}
    }
}