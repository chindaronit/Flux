package com.flux.data.repository

import androidx.room.withTransaction
import com.flux.data.database.FluxDatabase
import com.flux.data.dao.LabelDao
import com.flux.data.dao.NotesDao
import com.flux.data.model.NotesModel
import com.flux.data.model.NoteFolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import javax.inject.Inject

class NoteRepositoryImpl @Inject constructor(
    private val notesDao: NotesDao,
    private val labelDao: LabelDao,
    private val db: FluxDatabase,
) : NoteRepository {
    override suspend fun updateOrder(notesIds: List<String>) {
        return db.withTransaction {
            notesIds.forEachIndexed { index, id ->
                notesDao.updateOrder(id = id, order = index)
            }
        }
    }

    override suspend fun upsertNote(note: NotesModel) {
        return db.withTransaction {
            val safeNote = if ((note.folderId != null) &&
                (notesDao.findFolder(note.folderId)?.workspaceId != note.workspaceId)
            ) note.copy(folderId = null) else note
            val existing = notesDao.getNotesById(safeNote.notesId)
            val noteToSave = if (existing == null || existing.folderId != safeNote.folderId ||
                existing.workspaceId != safeNote.workspaceId
            ) {
                val nextOrder = notesDao.getMaxOrder(safeNote.workspaceId, safeNote.folderId) + 1
                safeNote.copy(order = nextOrder)
            } else {
                safeNote
            }

            notesDao.upsertNote(noteToSave)
        }
    }

    override suspend fun upsertNotes(notes: List<NotesModel>) {
        return withContext(Dispatchers.IO) { notesDao.upsertNotes(notes) }
    }

    override suspend fun deleteNote(note: NotesModel) {
        return withContext(Dispatchers.IO) { notesDao.deleteNote(note) }
    }

    override suspend fun deleteNotes(notes: List<String>) {
        return withContext(Dispatchers.IO) { notesDao.deleteNotes(notes) }
    }

    override suspend fun deleteAllWorkspaceNotes(workspaceId: String) {
        return (db.withTransaction {
            labelDao.deleteAllWorkspaceLabels(workspaceId)
            notesDao.deleteAllWorkspaceNotes(workspaceId)
            notesDao.deleteWorkspaceFolders(workspaceId)
        })
    }

    override fun observeScoped(workspaceIds: List<String>, itemId: String?): Flow<List<NotesModel>> =
        notesDao.observeScoped(workspaceIds, itemId)

    override suspend fun exists(noteId: String): Boolean = notesDao.exists(noteId)

    override fun observeCount(workspaceId: String) = notesDao.observeCount(workspaceId)

    override fun observeFolders(workspaceId: String) = notesDao.observeFolders(workspaceId)

    override fun observeFolderNoteCounts(workspaceId: String) = notesDao.observeFolderNoteCounts(workspaceId)

    override fun observeFoldersForWorkspaces(workspaceIds: List<String>) = notesDao.observeFoldersForWorkspaces(workspaceIds)

    override fun observeFolderNotes(workspaceId: String, folderId: String?) =
        notesDao.observeFolderNotes(workspaceId, folderId)

    override suspend fun saveFolder(folder: NoteFolder) = db.withTransaction {
        require(folder.name.isNotBlank())
        val existing = notesDao.findFolder(folder.id)
        require(existing == null || existing.workspaceId == folder.workspaceId)
        val folders = notesDao.workspaceFolders(folder.workspaceId).associateBy(NoteFolder::id)
        var parent = folder.parentId
        val visited = mutableSetOf(folder.id)
        while (parent != null) {
            require(visited.add(parent))
            parent = requireNotNull(folders[parent]).parentId
        }
        val order = if (existing == null || existing.parentId != folder.parentId)
            notesDao.maxFolderOrder(folder.workspaceId, folder.parentId) + 1 else folder.order
        notesDao.upsertFolder(folder.copy(name = folder.name.trim(), order = order))
    }

    override suspend fun moveNotes(workspaceId: String, noteIds: List<String>, folderId: String?) = db.withTransaction {
        require(folderId == null || notesDao.findFolder(folderId)?.workspaceId == workspaceId)
        var order = notesDao.getMaxOrder(workspaceId, folderId) + 1
        noteIds.distinct().forEach { id ->
            val note = notesDao.getNotesById(id)
            if (note != null && note.workspaceId == workspaceId && note.folderId != folderId) {
                notesDao.upsertNote(note.copy(folderId = folderId, order = order++))
            }
        }
    }

    override suspend fun deleteFolder(workspaceId: String, folderId: String, deleteContents: Boolean) = db.withTransaction {
        val root = notesDao.findFolder(folderId) ?: return@withTransaction
        require(root.workspaceId == workspaceId)
        if (!deleteContents) {
            val noteOffset = notesDao.getMaxOrder(workspaceId, root.parentId) + 1
            val folderOffset = notesDao.maxFolderOrder(workspaceId, root.parentId) + 1
            notesDao.moveFolderNotes(workspaceId, folderId, root.parentId, noteOffset)
            notesDao.moveChildFolders(workspaceId, folderId, root.parentId, folderOffset)
            notesDao.deleteFolders(workspaceId, listOf(folderId))
        } else {
            val folders = notesDao.workspaceFolders(workspaceId)
            val descendants = mutableSetOf(folderId)
            var previous: Int
            do {
                previous = descendants.size
                folders.filter { it.parentId in descendants }.forEach { descendants.add(it.id) }
            } while (descendants.size != previous)
            val ids = descendants.toList()
            ids.chunked(500).forEach { notesDao.deleteNotesInFolders(workspaceId, it) }
            ids.chunked(500).forEach { notesDao.deleteFolders(workspaceId, it) }
        }
    }
}
