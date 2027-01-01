package com.flux.ui.screens.notes

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.ArrowRight
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Topic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.flux.ui.screens.settings.shapeManager
import com.flux.R
import com.flux.data.model.NoteFolder

internal fun folderPath(folders: List<NoteFolder>, id: String?): List<NoteFolder> {
    val byId = folders.associateBy { it.id }
    val path = mutableListOf<NoteFolder>()
    val visited = mutableSetOf<String>()
    var next = id
    while (next != null && visited.add(next)) {
        val folder = byId[next] ?: break
        path.add(folder)
        next = folder.parentId
    }
    return path.asReversed()
}

@Composable
internal fun NotesFolderBreadcrumbs(folders: List<NoteFolder>, current: String?, onOpen: (String?) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(
                    if (current == null) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    RoundedCornerShape(50)
                )
                .clickable { onOpen(null) },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.Home,
                contentDescription = stringResource(R.string.notes_root),
                modifier = Modifier.size(21.dp),
                tint = MaterialTheme.colorScheme.primary
            )
        }
        val path = folderPath(folders, current)
        path.forEachIndexed { index, folder ->
            Icon(Icons.AutoMirrored.Filled.ArrowRight, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.outline)
            val selected = index == path.lastIndex
            Text(
                text = folder.name,
                modifier = Modifier
                    .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent, RoundedCornerShape(50))
                    .clickable { onOpen(folder.id) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.primary,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            )
        }
    }
}

@Composable
internal fun NotesFolderCard(
    folder: NoteFolder,
    noteCount: Int?,
    radius: Int,
    isGrid: Boolean,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    compactWide: Boolean = false
) {
    var menu by remember { mutableStateOf(false) }
    Card(
        onClick = onOpen,
        modifier = when {
            compactWide -> Modifier.widthIn(max = 220.dp).fillMaxWidth()
            isGrid -> Modifier.widthIn(max = 144.dp).fillMaxWidth().aspectRatio(1f)
            else -> Modifier.fillMaxWidth()
        },
        shape = shapeManager(isBoth = true, radius = radius / 2),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Box(if (compactWide) Modifier.fillMaxWidth() else Modifier.fillMaxSize()) {
            if (isGrid) {
                val decorationColor = MaterialTheme.colorScheme.primary
                Canvas(Modifier.align(Alignment.BottomEnd).size(width = 78.dp, height = 44.dp)) {
                    val width = size.width
                    val height = size.height
                    val backLayer = Path().apply {
                        moveTo(width * 0.35f, height)
                        cubicTo(width * 0.5f, height * 0.16f, width * 0.78f, 0f, width, height * 0.05f)
                        lineTo(width, height)
                        close()
                    }
                    val frontLayer = Path().apply {
                        moveTo(0f, height)
                        cubicTo(width * 0.19f, height * 0.5f, width * 0.35f, height * 0.57f, width * 0.48f, height * 0.65f)
                        cubicTo(width * 0.64f, height * 0.2f, width * 0.83f, height * 0.12f, width, height * 0.11f)
                        lineTo(width, height)
                        close()
                    }
                    drawPath(backLayer, decorationColor.copy(alpha = 0.12f))
                    drawPath(frontLayer, decorationColor.copy(alpha = 0.18f))
                }
                Column(Modifier.fillMaxSize().padding(start = 10.dp, top = 4.dp, end = 4.dp, bottom = 8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Topic, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
                        NotesFolderActions(menu, { menu = it }, onRename, onMove, onDelete)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        folder.name,
                        modifier = Modifier.padding(end = 10.dp),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        color = MaterialTheme.colorScheme.primary,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (noteCount != null) {
                        Text(
                            text = pluralStringResource(R.plurals.notes_folder_count, noteCount, noteCount),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = if (compactWide) 2.dp else 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.FolderOpen, null, Modifier.size(26.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            folder.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (noteCount != null) {
                            Text(
                                text = pluralStringResource(R.plurals.notes_folder_count, noteCount, noteCount),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    NotesFolderActions(menu, { menu = it }, onRename, onMove, onDelete)
                }
            }
        }
    }
}

@Composable
private fun NotesFolderActions(
    menuExpanded: Boolean,
    onMenuExpandedChange: (Boolean) -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit
) {
    Box {
        IconButton(onClick = { onMenuExpandedChange(true) }, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Default.MoreVert, null)
        }
        DropdownMenu(expanded = menuExpanded, onDismissRequest = { onMenuExpandedChange(false) }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.notes_rename_folder), style = MaterialTheme.typography.bodyMedium) },
                leadingIcon = { Icon(Icons.Default.Edit, null, Modifier.size(18.dp)) },
                contentPadding = PaddingValues(horizontal = 12.dp),
                onClick = { onMenuExpandedChange(false); onRename() }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.notes_move_folder), style = MaterialTheme.typography.bodyMedium) },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.DriveFileMove, null, Modifier.size(18.dp)) },
                contentPadding = PaddingValues(horizontal = 12.dp),
                onClick = { onMenuExpandedChange(false); onMove() }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.notes_delete_folder), style = MaterialTheme.typography.bodyMedium) },
                leadingIcon = { Icon(Icons.Default.DeleteOutline, null, Modifier.size(18.dp)) },
                contentPadding = PaddingValues(horizontal = 12.dp),
                colors = MenuDefaults.itemColors(
                    textColor = MaterialTheme.colorScheme.error,
                    leadingIconColor = MaterialTheme.colorScheme.error
                ),
                onClick = { onMenuExpandedChange(false); onDelete() }
            )
        }
    }
}

@Composable
internal fun NotesFolderNameDialog(initialName: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(if (initialName.isEmpty()) Icons.Default.CreateNewFolder else Icons.Default.Edit, null) },
        title = { Text(stringResource(if (initialName.isEmpty()) R.string.notes_new_folder else R.string.notes_rename_folder)) },
        text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text(stringResource(R.string.notes_folder_name)) }) },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onConfirm(name.trim()) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.Cancel)) } }
    )
}

@Composable
internal fun NotesFolderPicker(folders: List<NoteFolder>, excludedFolderId: String? = null, onDismiss: () -> Unit, onSelect: (String?) -> Unit) {
    val valid = folders.filter { folder -> folderPath(folders, folder.id).none { it.id == excludedFolderId } }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.AutoMirrored.Filled.DriveFileMove, null) },
        title = { Text(stringResource(R.string.notes_choose_folder)) },
        text = {
            androidx.compose.foundation.lazy.LazyColumn {
                item {
                    Row(Modifier.fillMaxWidth().clickable { onSelect(null) }.padding(vertical = 12.dp, horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.FolderOpen, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.notes_root), style = MaterialTheme.typography.bodyLarge)
                    }
                }
                items(valid.size) { index ->
                    val folder = valid[index]
                    val path = folderPath(folders, folder.id).joinToString(" / ") { it.name }
                    Row(Modifier.fillMaxWidth().clickable { onSelect(folder.id) }.padding(vertical = 12.dp, horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Folder, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Text(path, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.Cancel)) } }
    )
}

@Composable
internal fun NotesDeleteFolderDialog(name: String, onDismiss: () -> Unit, onConfirm: (Boolean) -> Unit) {
    var confirmDelete by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(stringResource(R.string.notes_delete_folder)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.notes_delete_folder_description, name))
                if (confirmDelete) Text(stringResource(R.string.notes_delete_folder_warning))
                else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onConfirm(false) }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.AutoMirrored.Filled.DriveFileMove, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.notes_move_contents_up), style = MaterialTheme.typography.bodyMedium)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { confirmDelete = true }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.DeleteOutline, null, tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.notes_delete_contents), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            if (confirmDelete) TextButton(colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error), onClick = { onConfirm(true) }) { Text(stringResource(R.string.delete)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.Cancel)) } }
    )
}
