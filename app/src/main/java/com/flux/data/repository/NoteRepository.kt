package com.flux.data.repository

import com.flux.data.model.NotesModel
import com.flux.data.model.FolderNoteCount
import com.flux.data.model.NoteFolder
import kotlinx.coroutines.flow.Flow

interface NoteRepository {
    suspend fun updateOrder(notesIds: List<String>)
    suspend fun upsertNote(note: NotesModel)
    suspend fun upsertNotes(notes: List<NotesModel>)
    suspend fun deleteNote(note: NotesModel)
    suspend fun deleteNotes(notes: List<String>)
    suspend fun deleteAllWorkspaceNotes(workspaceId: String)

    fun observeScoped(workspaceIds: List<String>, itemId: String?): Flow<List<NotesModel>>

    suspend fun exists(noteId: String): Boolean

    fun observeCount(workspaceId: String): Flow<Int>

    fun observeFolders(workspaceId: String): Flow<List<NoteFolder>>
    fun observeFolderNoteCounts(workspaceId: String): Flow<List<FolderNoteCount>>
    fun observeFoldersForWorkspaces(workspaceIds: List<String>): Flow<List<NoteFolder>>
    fun observeFolderNotes(workspaceId: String, folderId: String?): Flow<List<NotesModel>>
    suspend fun saveFolder(folder: NoteFolder)
    suspend fun moveNotes(workspaceId: String, noteIds: List<String>, folderId: String?)
    suspend fun deleteFolder(workspaceId: String, folderId: String, deleteContents: Boolean)
}
