package com.flux.data.dao

import com.flux.data.model.CalendarEventEntity
import com.flux.data.model.CalendarEventOverrideEntity
import com.flux.data.model.EventCompletionEntity
import com.flux.data.model.LegacyEventCompletionEntity

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

data class CalendarSeriesRow(
    @Embedded val event: CalendarEventEntity,
    @Relation(parentColumn = "id", entityColumn = "eventId")
    val overrides: List<CalendarEventOverrideEntity>,
)

@Dao
interface CalendarEventDao {
    @Query("SELECT * FROM CalendarEventEntity WHERE workspaceId = :workspaceId")
    fun observeWorkspace(workspaceId: String): Flow<List<CalendarEventEntity>>

    @Query("SELECT * FROM CalendarEventEntity")
    suspend fun all(): List<CalendarEventEntity>

    @Query("SELECT * FROM CalendarEventOverrideEntity")
    suspend fun allOverrides(): List<CalendarEventOverrideEntity>

    @Query("SELECT * FROM EventCompletionEntity")
    suspend fun allCompletions(): List<EventCompletionEntity>

    @Query("SELECT * FROM LegacyEventCompletionEntity")
    suspend fun archivedCompletions(): List<LegacyEventCompletionEntity>

    @Query("SELECT * FROM CalendarEventEntity WHERE id = :id")
    suspend fun find(id: String): CalendarEventEntity?

    @Query("SELECT * FROM CalendarEventEntity WHERE workspaceId = :workspaceId AND uid = :uid")
    suspend fun findByUid(workspaceId: String, uid: String): CalendarEventEntity?

    @Query("SELECT * FROM CalendarEventOverrideEntity WHERE eventId = :eventId")
    suspend fun overrides(eventId: String): List<CalendarEventOverrideEntity>

    @Query("SELECT * FROM EventCompletionEntity WHERE eventId = :eventId")
    suspend fun completions(eventId: String): List<EventCompletionEntity>

    @Upsert
    suspend fun upsert(event: CalendarEventEntity)

    @Upsert
    suspend fun upsertOverrides(overrides: List<CalendarEventOverrideEntity>)

    @Upsert
    suspend fun complete(completion: EventCompletionEntity)

    @Query("DELETE FROM EventCompletionEntity WHERE eventId = :eventId AND occurrenceKey = :key")
    suspend fun undoCompletion(eventId: String, key: String)

    @Upsert
    suspend fun archive(completion: LegacyEventCompletionEntity)

    @Query("DELETE FROM LegacyEventCompletionEntity WHERE eventId = :eventId AND instanceDate = :date")
    suspend fun deleteArchivedCompletion(eventId: String, date: Long)

    @Query("DELETE FROM CalendarEventOverrideEntity WHERE eventId = :eventId")
    suspend fun deleteOverrides(eventId: String)

    @Query("DELETE FROM CalendarEventEntity WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM CalendarEventEntity WHERE workspaceId = :workspaceId")
    suspend fun deleteWorkspace(workspaceId: String)

    @Query("DELETE FROM LegacyEventCompletionEntity WHERE eventId = :eventId")
    suspend fun deleteEventArchive(eventId: String)

    @Query("DELETE FROM LegacyEventCompletionEntity WHERE workspaceId = :workspaceId")
    suspend fun deleteWorkspaceArchive(workspaceId: String)

    @Transaction
    @Query("SELECT * FROM CalendarEventEntity WHERE workspaceId IN (:workspaceIds) AND (:itemId IS NULL OR id = :itemId)")
    fun observeScoped(workspaceIds: List<String>, itemId: String?): Flow<List<CalendarSeriesRow>>

    @Query("SELECT completion.* FROM EventCompletionEntity completion JOIN CalendarEventEntity event ON event.id = completion.eventId WHERE event.workspaceId IN (:workspaceIds) AND (:itemId IS NULL OR event.id = :itemId)")
    fun observeScopedCompletions(workspaceIds: List<String>, itemId: String?): Flow<List<EventCompletionEntity>>

    @Query("SELECT * FROM LegacyEventCompletionEntity WHERE eventId = :eventId")
    suspend fun archivedCompletionsForEvent(eventId: String): List<LegacyEventCompletionEntity>
}
