package com.flux.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.flux.data.model.NotesModel
import com.flux.data.model.NoteFolder
import com.flux.data.model.FolderNoteCount
import kotlinx.coroutines.flow.Flow

@Dao
interface NotesDao {
    @Query("SELECT EXISTS(SELECT 1 FROM NotesModel WHERE notesId = :notesId)")
    suspend fun exists(notesId: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNote(notes: NotesModel)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNotes(notes: List<NotesModel>)

    @Query("SELECT * FROM NotesModel WHERE notesId = :notesId")
    suspend fun getNotesById(notesId: String): NotesModel?

    @Query("UPDATE NotesModel SET `order` = :order WHERE notesId = :id")
    suspend fun updateOrder(id: String, order: Int)

    @Query("SELECT COALESCE(MAX(`order`), -1) FROM NotesModel WHERE workspaceId = :workspaceId AND folderId IS :folderId")
    suspend fun getMaxOrder(workspaceId: String, folderId: String?): Int

    @Delete
    suspend fun deleteNote(note: NotesModel)

    @Query("DELETE FROM NotesModel WHERE notesId IN (:ids)")
    suspend fun deleteNotes(ids: List<String>)

    @Query("DELETE FROM NotesModel WHERE workspaceId = :workspaceId")
    suspend fun deleteAllWorkspaceNotes(workspaceId: String)

    @Query("SELECT * FROM NotesModel ORDER BY `order` ASC")
    fun loadAllNotes(): List<NotesModel>

    @Query("SELECT * FROM NotesModel WHERE workspaceId IN (:workspaceIds) AND (:itemId IS NULL OR notesId = :itemId) ORDER BY `order` ASC")
    fun observeScoped(workspaceIds: List<String>, itemId: String?): Flow<List<NotesModel>>
    @Query("SELECT COUNT(*) FROM NotesModel WHERE workspaceId = :workspaceId")
    fun observeCount(workspaceId: String): Flow<Int>

    @Query(
        """
            WITH RECURSIVE folderTree(rootId, folderId) AS (
                SELECT id, id FROM NoteFolder WHERE workspaceId = :workspaceId
                UNION
                SELECT folderTree.rootId, child.id
                FROM folderTree JOIN NoteFolder child ON child.parentId = folderTree.folderId
                WHERE child.workspaceId = :workspaceId
            )
            SELECT folderTree.rootId AS folderId, COUNT(note.notesId) AS noteCount
            FROM folderTree
            LEFT JOIN NotesModel note ON note.folderId = folderTree.folderId AND note.workspaceId = :workspaceId
            GROUP BY folderTree.rootId
        """,
    )
    fun observeFolderNoteCounts(workspaceId: String): Flow<List<FolderNoteCount>>

    @Query("SELECT * FROM NoteFolder WHERE workspaceId = :workspaceId ORDER BY `order`, name")
    fun observeFolders(workspaceId: String): Flow<List<NoteFolder>>

    @Query("SELECT * FROM NoteFolder WHERE workspaceId IN (:workspaceIds) ORDER BY `order`, name")
    fun observeFoldersForWorkspaces(workspaceIds: List<String>): Flow<List<NoteFolder>>

    @Query("SELECT * FROM NoteFolder")
    suspend fun loadAllFolders(): List<NoteFolder>

    @Query("SELECT * FROM NoteFolder WHERE id = :id")
    suspend fun findFolder(id: String): NoteFolder?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFolder(folder: NoteFolder)

    @Query("DELETE FROM NoteFolder WHERE workspaceId = :workspaceId")
    suspend fun deleteWorkspaceFolders(workspaceId: String)

    @Query("SELECT * FROM NotesModel WHERE workspaceId = :workspaceId AND folderId IS :folderId ORDER BY `order` ASC")
    fun observeFolderNotes(workspaceId: String, folderId: String?): Flow<List<NotesModel>>

    @Query("SELECT * FROM NoteFolder WHERE workspaceId = :workspaceId")
    suspend fun workspaceFolders(workspaceId: String): List<NoteFolder>

    @Query("SELECT COALESCE(MAX(`order`), -1) FROM NoteFolder WHERE workspaceId = :workspaceId AND parentId IS :parentId")
    suspend fun maxFolderOrder(workspaceId: String, parentId: String?): Int

    @Query("UPDATE NotesModel SET folderId = :destination, `order` = `order` + :offset WHERE workspaceId = :workspaceId AND folderId IS :source")
    suspend fun moveFolderNotes(workspaceId: String, source: String, destination: String?, offset: Int)

    @Query("UPDATE NoteFolder SET parentId = :destination, `order` = `order` + :offset WHERE workspaceId = :workspaceId AND parentId = :source")
    suspend fun moveChildFolders(workspaceId: String, source: String, destination: String?, offset: Int)

    @Query("DELETE FROM NotesModel WHERE workspaceId = :workspaceId AND folderId IN (:folderIds)")
    suspend fun deleteNotesInFolders(workspaceId: String, folderIds: List<String>)

    @Query("DELETE FROM NoteFolder WHERE workspaceId = :workspaceId AND id IN (:folderIds)")
    suspend fun deleteFolders(workspaceId: String, folderIds: List<String>)
}
