package com.flux.ui.screens.notes

import android.content.Context
import android.net.Uri
import android.webkit.WebView
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import com.flux.R
import com.flux.navigation.Loader
import com.flux.other.documents.NoteDocuments
import com.flux.other.documents.OfficeDocuments
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.IOException

@Composable
internal fun DocumentReader(
    root: String,
    file: String,
    title: String,
    initialPage: Int,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val pages = remember(file, root) { mutableStateListOf<String>() }
    val listState = rememberLazyListState()
    var document by remember(file, root) { mutableStateOf<String?>(null) }
    var index by rememberSaveable(file) { mutableIntStateOf(initialPage) }
    var pdf by remember(file, root, index) { mutableStateOf<NoteDocuments.Page?>(null) }
    var failed by remember(file, root, index) { mutableStateOf(false) }

    LaunchedEffect(file, root, index) {
        try {
            withContext(Dispatchers.IO) {
                val uri = NoteDocuments.resolve(context, root.toUri(), file)
                if (OfficeDocuments.supports(file)) {
                    document = OfficeDocuments.render(context, uri, file, preview = false)
                } else if (file.endsWith(".pdf")) {
                    pdf = NoteDocuments.page(context, uri, index, maxSide = 2048)
                } else {
                    readText(context, uri) { block ->
                        withContext(Dispatchers.Main) {
                            // Read ahead only when the user approaches the last displayed block.
                            snapshotFlow {
                                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                                lastVisible >= pages.size - 2
                            }.first { it }
                            pages.add(block)
                        }
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        }
    }

    Dialog(
        onDismissRequest = onBack,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                TopAppBar(
                    title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.note_document_back))
                        }
                    }
                )
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                val page = pdf
                val formatted = document
                when {
                    failed -> Text(stringResource(R.string.note_document_unavailable))
                    formatted != null -> FormattedDocument(formatted)
                    page != null -> PdfPage(page, title, index) { index = it }
                    pages.isEmpty() -> Loader()
                    else -> SelectionContainer {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp)
                        ) {
                            items(pages) { block ->
                                Text(block, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FormattedDocument(html: String) {
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context ->
            WebView(context).apply {
                settings.apply {
                    allowFileAccess = false
                    allowContentAccess = false
                    blockNetworkLoads = true
                    javaScriptEnabled = false
                    builtInZoomControls = true
                    displayZoomControls = false
                }
                loadDataWithBaseURL("https://appassets.flux/", html, "text/html", "UTF-8", null)
            }
        },
        onRelease = { it.destroy() }
    )
}

private suspend fun readText(context: Context, uri: Uri, append: suspend (String) -> Unit) {
    val stream = context.contentResolver.openInputStream(uri) ?: throw IOException()
    stream.bufferedReader().use { reader ->
        val buffer = CharArray(8192)
        var empty = true
        while (true) {
            val count = reader.read(buffer)
            if (count < 0) break
            empty = false
            val block = StringBuilder().appendRange(buffer, 0, count)
            // Keep ordinary lines intact while bounding layout work for minified JSON.
            while (block.last() != '\n' && block.length < 16384) {
                val next = reader.read()
                if (next == -1) break
                block.append(next.toChar())
            }
            if (block.last().isHighSurrogate()) {
                val next = reader.read()
                if (next >= 0) block.append(next.toChar())
            }
            append(block.toString().removeSuffix("\n").removeSuffix("\r"))
        }
        if (empty) append("")
    }
}

@Composable
private fun PdfPage(page: NoteDocuments.Page, title: String, index: Int, onPage: (Int) -> Unit) {
    var scale by remember(page) { mutableStateOf(1f) }
    var offset by remember(page) { mutableStateOf(Offset.Zero) }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            Image(
                bitmap = page.bitmap.asImageBitmap(),
                contentDescription = title,
                modifier = Modifier.fillMaxSize()
                    .pointerInput(page) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, 5f)
                            val dx = size.width * (scale - 1) / 2
                            val dy = size.height * (scale - 1) / 2
                            offset = Offset(
                                (offset.x + pan.x).coerceIn(-dx, dx),
                                (offset.y + pan.y).coerceIn(-dy, dy)
                            )
                        }
                    }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { onPage(index - 1) }, enabled = index > 0) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.note_document_previous))
            }
            Text("${index + 1} / ${page.count}", Modifier.padding(horizontal = 12.dp))
            IconButton(onClick = { onPage(index + 1) }, enabled = index + 1 < page.count) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.note_document_next))
            }
        }
    }
}
