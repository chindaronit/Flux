package com.flux.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.flux.data.model.EventModel
import kotlinx.coroutines.flow.Flow

@Dao
interface EventDao {
    @Query("SELECT * FROM EventModel WHERE id = :id")
    suspend fun findById(id: String): EventModel?

    @Query("SELECT EXISTS(SELECT 1 FROM EventModel WHERE id = :id)")
    suspend fun exists(id: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEvent(task: EventModel): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEvents(tasks: List<EventModel>)

    @Delete
    suspend fun deleteEvent(task: EventModel)

    @Query("Delete FROM EventModel where workspaceId = :workspaceId")
    suspend fun deleteAllWorkspaceEvents(workspaceId: String)

    @Query("SELECT * FROM EventModel")
    suspend fun loadAllEvents(): List<EventModel>

    @Query("SELECT legacy.* FROM EventModel legacy WHERE legacy.workspaceId IN (:workspaceIds) AND NOT EXISTS (SELECT 1 FROM CalendarEventEntity event WHERE event.id = legacy.id)")
    fun observeLegacyOnly(workspaceIds: List<String>): Flow<List<EventModel>>

    @Query("SELECT * FROM EventModel WHERE workspaceId = :workspaceId")
    suspend fun loadWorkspaceEvents(workspaceId: String): List<EventModel>
}
