package com.flux.ui.viewModel

import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.Flow
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.WebView
import android.widget.Toast
import androidx.compose.ui.util.fastJoinToString
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.flux.data.model.NotesModel
import com.flux.data.model.NoteFolder
import com.flux.data.repository.NoteRepository
import com.flux.data.repository.SettingsRepository
import com.flux.other.shared.Constants
import com.flux.other.shared.ExportType
import com.flux.other.shared.HeaderNode
import com.flux.other.documents.NoteDocuments
import com.flux.other.shared.PARSER
import com.flux.other.shared.convertHtmlToBitmap
import com.flux.other.shared.getFileExtension
import com.flux.other.shared.getFileName
import com.flux.other.shared.getOrCreateDirectory
import com.flux.other.shared.hasFileWithName
import com.flux.ui.events.NotesEvents
import com.flux.ui.screens.notes.add
import com.flux.ui.state.NotesState
import com.flux.ui.state.TextState
import com.flux.other.highlight.HighlightExtension
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.commonmark.Extension
import org.commonmark.ext.autolink.AutolinkExtension
import org.commonmark.ext.footnotes.FootnotesExtension
import org.commonmark.ext.front.matter.YamlFrontMatterExtension
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.ext.heading.anchor.HeadingAnchorExtension
import org.commonmark.ext.image.attributes.ImageAttributesExtension
import org.commonmark.ext.ins.InsExtension
import org.commonmark.ext.task.list.items.TaskListItemMarker
import org.commonmark.ext.task.list.items.TaskListItemsExtension
import org.commonmark.node.AbstractVisitor
import org.commonmark.node.Heading
import org.commonmark.node.Link
import org.commonmark.node.ListItem
import org.commonmark.node.Paragraph
import org.commonmark.node.Text
import org.commonmark.parser.IncludeSourceSpans
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.AttributeProvider
import org.commonmark.renderer.html.HtmlRenderer
import java.io.OutputStreamWriter
import java.util.UUID
import javax.inject.Inject
import kotlin.collections.forEachIndexed

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class NotesViewModel @Inject constructor(
    val repository: NoteRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val mutex = Mutex()
    private val noteSaveMutex = Mutex()
    private val _state: MutableStateFlow<NotesState> = MutableStateFlow(NotesState())
    val state: StateFlow<NotesState> = _state.asStateFlow()

    // Markdown
    private var extensions: List<Extension> = listOf(
        TablesExtension.create(),
        AutolinkExtension.create(),
        FootnotesExtension.create(),
        HighlightExtension.create(),
        HeadingAnchorExtension.create(),
        InsExtension.create(),
        ImageAttributesExtension.create(),
        StrikethroughExtension.create(),
        TaskListItemsExtension.create(),
        YamlFrontMatterExtension.create()
    )

    private var parser: Parser = Parser.builder().extensions(extensions).build()
    private var renderer: HtmlRenderer = HtmlRenderer.builder().extensions(extensions).softbreak("<br>\n").build()
    private val readerParser = Parser.builder().extensions(extensions)
        .includeSourceSpans(IncludeSourceSpans.BLOCKS_AND_INLINES).build()
    private var lastOutlineContentHash: Int? = null

    suspend fun attachDocument(context: Context, source: Uri, selectedRoot: Uri?): String =
        withContext(Dispatchers.IO) {
            if (selectedRoot != null) settingsRepository.saveStorageRoot(selectedRoot)
            NoteDocuments.attach(context, settingsRepository.getStorageRoot(), source)
        }

    data class ReaderMarkdown(
        val html: String,
        val token: String,
        val taskOffsets: Set<Int>,
        val documents: Map<String, String>
    )

    fun renderReaderMarkdown(markdown: String): ReaderMarkdown {
        val token = UUID.randomUUID().toString()
        val taskOffsets = mutableSetOf<Int>()
        val documents = mutableMapOf<String, String>()
        val document = readerParser.parse(markdown)
        document.accept(object : AbstractVisitor() {
            override fun visit(listItem: ListItem) {
                // CommonMark's task extension requires text after the marker.
                val paragraph = listItem.firstChild as? Paragraph
                val label = paragraph?.firstChild as? Text
                val marker = label?.literal
                if (label != null && label.next == null && marker in setOf("[ ]", "[x]", "[X]")) {
                    val start = label.sourceSpans.firstOrNull()?.inputIndex
                    if (start != null && markdown.startsWith(marker.orEmpty(), start)) {
                        listItem.prependChild(TaskListItemMarker(marker != "[ ]"))
                        label.literal = ""
                    }
                }
                visitChildren(listItem)
            }
        })
        val readerRenderer = HtmlRenderer.builder()
            .extensions(extensions)
            .softbreak("<br>\n")
            .attributeProviderFactory {
                AttributeProvider { node, tagName, attributes ->
                    if (tagName == "a" && node is Link) {
                        NoteDocuments.fileName(node.destination)?.let { file ->
                            documents[file] = (node.firstChild as? Text)?.literal ?: file
                            attributes["data-flux-document"] = "$token/$file"
                        }
                    }
                    if (tagName == "input" && node is TaskListItemMarker) {
                        val item = node.parent as? ListItem
                        val start = item?.firstChild?.next?.firstChild
                            ?.sourceSpans?.firstOrNull()?.inputIndex
                        if (start != null && start + 2 < markdown.length &&
                            markdown[start] == '[' && markdown[start + 1] in " xX" &&
                            markdown[start + 2] == ']' &&
                            markdown.getOrNull(start + 3)?.isWhitespace() != false
                        ) {
                            val offset = start + 1
                            taskOffsets.add(offset)
                            attributes["data-flux-task"] = "$token/$offset"
                        }
                    }
                }
            }
            .build()
        return ReaderMarkdown(readerRenderer.render(document), token, taskOffsets, documents)
    }

    fun renderMarkdown(markdown: String): String {
        return renderer.render(parser.parse(markdown))
    }

    fun observeScoped(workspaceIds: List<String>, itemId: String? = null): Flow<NotesState> =
        combine(state, repository.observeScoped(workspaceIds, itemId)) { current, rows ->
            current.copy(isLoading = false, allNotes = rows)
        }

    fun observeFolders(workspaceId: String) = repository.observeFolders(workspaceId)

    fun observeFolderNoteCounts(workspaceId: String) = repository.observeFolderNoteCounts(workspaceId)

    fun observeFoldersForWorkspaces(workspaceIds: List<String>) = repository.observeFoldersForWorkspaces(workspaceIds)

    fun observeFolderNotes(workspaceId: String, folderId: String?) =
        repository.observeFolderNotes(workspaceId, folderId)

    fun saveFolder(folder: NoteFolder) {
        viewModelScope.launch(Dispatchers.IO) { repository.saveFolder(folder) }
    }

    fun moveNotes(workspaceId: String, ids: List<String>, folderId: String?) {
        viewModelScope.launch(Dispatchers.IO) { repository.moveNotes(workspaceId, ids, folderId) }
    }

    fun deleteFolder(workspaceId: String, folderId: String, deleteContents: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { repository.deleteFolder(workspaceId, folderId, deleteContents) }
    }

    fun onEvent(event: NotesEvents) {
        viewModelScope.launch { reduce(event = event) }
    }

    private suspend fun updateState(reducer: (NotesState) -> NotesState) {
        mutex.withLock { _state.value = reducer(_state.value) }
    }

    private suspend fun reduce(event: NotesEvents) {
        when (event) {
            is NotesEvents.UpsertNote -> updateNotes(event.data)
            is NotesEvents.DeleteNotes -> deleteNotes(event.data)
            is NotesEvents.TogglePinMultiple -> togglePinMultiple(event.data)
            is NotesEvents.DeleteNote -> deleteNote(event.data)
            is NotesEvents.DeleteAllWorkspaceNotes -> deleteWorkspaceNotes(event.workspaceId)
            is NotesEvents.ClearSelection -> { updateState { it.copy(selectedNotes = emptyList()) } }
            is NotesEvents.SelectNotes -> { updateState { it.copy(selectedNotes = it.selectedNotes.plus(event.noteId)) } }
            is NotesEvents.UnSelectNotes -> { updateState { it.copy(selectedNotes = it.selectedNotes.minus(event.noteId)) } }
            is NotesEvents.SelectAllNotes -> { updateState { it.copy(selectedNotes = event.noteIds) } }

            is NotesEvents.ImportImages -> {
                val context = event.context
                val contentResolver = context.contentResolver
                val uriList = event.uriList
                val contentState = event.contentState

                viewModelScope.launch(Dispatchers.IO) {
                    val rootUri = settingsRepository.getStorageRoot()
                    val baseDir = getOrCreateDirectory(context, rootUri, Constants.File.FLUX)
                    val imagesDir = baseDir?.let { dir -> getOrCreateDirectory(context, dir.uri, Constants.File.FLUX_IMAGES) }
                    val savedUriList = mutableListOf<String>()
                    imagesDir?.let { dir ->
                        uriList.forEachIndexed { _, uri ->

                            val timestamp = System.currentTimeMillis()
                            val name = getFileName(context, uri)
                            val fileName = "${name?.substringBeforeLast(".")}_${timestamp}.${name?.substringAfterLast(".")}"

                            try {
                                contentResolver.openInputStream(uri)?.use { input ->
                                    val mimeType = contentResolver.getType(uri) ?: "image/*"
                                    val newFile = dir.createFile(mimeType, fileName)

                                    newFile?.let { file ->
                                        contentResolver.openOutputStream(file.uri)?.use { output -> input.copyTo(output) }
                                        savedUriList.add("![](${fileName})")
                                    }
                                }
                            } catch (e: Exception) {
                                e.printStackTrace()
                            }
                        }
                    }

                    withContext(Dispatchers.Main) {
                        contentState.edit { add(savedUriList.fastJoinToString(separator = "\n")) }
                    }
                }
            }

            is NotesEvents.ImportVideo -> {
                val context = event.context
                val uri = event.uri
                val contentState = event.contentState

                viewModelScope.launch(Dispatchers.IO) {
                    val rootUri = settingsRepository.getStorageRoot()
                    val baseDir = getOrCreateDirectory(context, rootUri, Constants.File.FLUX)
                    val videosDir = baseDir?.let { dir -> getOrCreateDirectory(context, dir.uri, Constants.File.FLUX_VIDEOS) }

                    videosDir?.let { dir ->
                        val name = getFileName(context, uri)
                        val fileName =
                            "${name?.substringBeforeLast(".")}_${System.currentTimeMillis()}.${
                                name?.substringAfterLast(".")
                            }"
                        val newFile = dir.createFile("video/*", fileName)
                        newFile?.let { file ->
                            context.contentResolver.openInputStream(uri)?.use { input ->
                                context.contentResolver.openOutputStream(file.uri)?.use { output ->
                                    input.copyTo(output)
                                    withContext(Dispatchers.Main) {
                                        contentState.edit { add("<video src=\"$fileName\" controls></video>") }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            is NotesEvents.ImportAudio -> {
                val context = event.context
                val sourceUri = event.sourceUri
                val contentState = event.contentState

                viewModelScope.launch(Dispatchers.IO) {
                    val rootUri = settingsRepository.getStorageRoot()
                    val baseDir =
                        getOrCreateDirectory(context, rootUri, Constants.File.FLUX)
                    val audioDir = baseDir?.let { dir ->
                        getOrCreateDirectory(context, dir.uri, Constants.File.FLUX_AUDIO)
                    }

                    audioDir?.let { dir ->
                        val sourceFile = DocumentFile.fromSingleUri(context, sourceUri)
                        val sourceFileName = sourceFile?.name

                        if (sourceFileName != null && hasFileWithName(dir, sourceFileName)) {
                            contentState.edit { add("<audio src=\"$sourceFileName\" controls></audio>") }
                            return@launch
                        }

                        val extension = getFileExtension(context, sourceUri)
                        val fileName = "audio_${System.currentTimeMillis()}.$extension"
                        val mimeType = sourceFile?.type ?: "audio/*"

                        dir.createFile(mimeType, fileName)?.let { newFile ->
                            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                                context.contentResolver.openOutputStream(newFile.uri)
                                    ?.use { output ->
                                        input.copyTo(output)
                                    }
                            }
                            contentState.edit { add("<audio src=\"$fileName\" controls></audio>") }
                        }
                    }
                }
            }

            is NotesEvents.ExportNote -> {
                viewModelScope.launch(Dispatchers.IO) {
                    val success = exportNoteToStorage(
                        context = event.context,
                        noteTitle = event.noteTitle,
                        noteDescription = event.noteDescription,
                        type = event.type,
                        webView = event.webView
                    )

                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            event.context,
                            if (success) {
                                "Note exported successfully"
                            } else {
                                "Failed to export note"
                            },
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }

            is NotesEvents.CalculateOutline -> {
                val hash = event.content.hashCode()
                if (hash == lastOutlineContentHash) return

                viewModelScope.launch(Dispatchers.IO) {
                    val outline = buildOutline(event.content)
                    lastOutlineContentHash = hash
                    updateState { it.copy(outline = outline) }
                }
            }

            is NotesEvents.CalculateTextState -> {
                viewModelScope.launch(Dispatchers.IO) {
                    updateState { it.copy(textState = TextState.fromText(event.content)) }
                }
            }

            is NotesEvents.UpdateOrder -> updateNotesOrder(event.notesIds)
        }
    }

    fun buildOutline(markdown: CharSequence): HeaderNode {
        val document = PARSER.parse(markdown.toString())
        val root = HeaderNode("", 0, IntRange.EMPTY)
        val headerStack = mutableListOf(root)

        document.accept(object : AbstractVisitor() {
            override fun visit(heading: Heading) {
                val span = heading.sourceSpans.firstOrNull() ?: return
                val range = span.inputIndex until (span.inputIndex + span.length)

                val title = markdown
                    .substring(range)
                    .trimStart('#')
                    .trim()

                val node = HeaderNode(title, heading.level, range)

                while (headerStack.last().level >= heading.level) {
                    headerStack.removeAt(headerStack.lastIndex)
                }

                headerStack.last().children.add(node)
                headerStack.add(node)
            }
        })

        return root
    }

    private suspend fun exportNoteToStorage(
        context: Context,
        noteTitle: String,
        noteDescription: String,
        type: ExportType,
        webView: WebView?
    ): Boolean {
        val rootUri = settingsRepository.getStorageRoot()

        val dir = getOrCreateDirectory(
            context,
            rootUri,
            Constants.File.FLUX
        ) ?: return false

        return when (type) {
            ExportType.TXT,
            ExportType.MARKDOWN,
            ExportType.HTML -> {
                exportAsText(
                    dir = dir,
                    context = context,
                    noteTitle = noteTitle,
                    noteDescription = noteDescription,
                    type = type
                )
            }

            ExportType.IMAGE -> {
                val view = webView ?: return false

                exportAsImage(
                    dir = dir,
                    context = context,
                    webView = view,
                    noteTitle = noteTitle
                )
            }

            ExportType.PDF -> {
                false
            }
        }
    }

    private fun exportAsText(
        dir: DocumentFile,
        context: Context,
        noteTitle: String,
        noteDescription: String,
        type: ExportType
    ): Boolean {
        val (mime, extension, content) = when (type) {
            ExportType.TXT ->
                Triple("text/plain", ".txt", noteDescription)

            ExportType.MARKDOWN ->
                Triple("text/markdown", ".md", noteDescription)

            ExportType.HTML ->
                Triple("text/html", ".html", renderMarkdown(noteDescription))

            else -> return false
        }

        val file = dir.createFile(
            mime,
            noteTitle.trim() + extension
        ) ?: return false

        return try {
            context.contentResolver
                .openOutputStream(file.uri)
                ?.use { stream ->
                    OutputStreamWriter(stream).use {
                        it.write(content)
                    }
                } ?: return false

            true
        } catch (_: Exception) {
            false
        }
    }

    private fun exportAsImage(
        dir: DocumentFile,
        context: Context,
        webView: WebView,
        noteTitle: String
    ): Boolean {
        val bitmap = convertHtmlToBitmap(webView) ?: return false

        return try {
            val file = dir.createFile(
                "image/jpeg",
                "${noteTitle.trim()}.jpg"
            ) ?: return false

            context.contentResolver
                .openOutputStream(file.uri)
                ?.use { stream ->
                    bitmap.compress(
                        Bitmap.CompressFormat.JPEG,
                        85,
                        stream
                    )
                } ?: return false

            true
        } catch (_: Exception) {
            false
        } finally {
            bitmap.recycle()
        }
    }

    private fun deleteNotes(data: List<NotesModel>) {
        viewModelScope.launch(Dispatchers.IO) { repository.deleteNotes(data.map { it.notesId }) }
    }

    private fun deleteNote(data: NotesModel) {
        viewModelScope.launch(Dispatchers.IO) { repository.deleteNote(data) }
    }

    private fun deleteWorkspaceNotes(workspaceId: String) {
        viewModelScope.launch(Dispatchers.IO) { repository.deleteAllWorkspaceNotes(workspaceId) }
    }

    private fun togglePinMultiple(data: List<NotesModel>) {
        viewModelScope.launch(Dispatchers.IO) {
            val isAllPinned = data.all { it.isPinned }
            if (isAllPinned) {
                val updatedNotes = data.map { it.copy(isPinned = false) }
                repository.upsertNotes(updatedNotes)
            } else {
                val updatedNotes = data.map { it.copy(isPinned = true) }
                repository.upsertNotes(updatedNotes)
            }
        }
    }

    private suspend fun updateNotes(data: NotesModel) {
        val isBlankNote = data.title.trim().isBlank() && data.labels.isEmpty() && data.description.trim().isBlank()
        noteSaveMutex.withLock {
            withContext(Dispatchers.IO) {
                if (!isBlankNote || repository.exists(data.notesId)) repository.upsertNote(data)
            }
        }
    }

    private fun updateNotesOrder(notesIds: List<String>){
        viewModelScope.launch(Dispatchers.IO) { repository.updateOrder(notesIds) }
    }

    fun observeCount(workspaceId: String) = repository.observeCount(workspaceId)
}
