package com.flux.data.repository

import androidx.room.withTransaction
import com.flux.data.database.FluxDatabase
import com.flux.data.dao.LabelDao
import com.flux.data.dao.NotesDao
import com.flux.data.model.NotesModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import javax.inject.Inject

class NoteRepositoryImpl @Inject constructor(
    private val notesDao: NotesDao,
    private val labelDao: LabelDao,
    private val db: FluxDatabase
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
            val existing = notesDao.getNotesById(note.notesId)
            val noteToSave = if (existing == null) {
                val nextOrder = notesDao.getMaxOrder(note.workspaceId) + 1
                note.copy(order = nextOrder)
            } else {
                note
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
        })
    }

    override fun observeScoped(workspaceIds: List<String>, itemId: String?): Flow<List<NotesModel>> =
        notesDao.observeScoped(workspaceIds, itemId)

    override suspend fun exists(noteId: String): Boolean = notesDao.exists(noteId)

    override fun observeCount(workspaceId: String) = notesDao.observeCount(workspaceId)
}
