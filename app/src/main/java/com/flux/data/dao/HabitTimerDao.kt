package com.flux.data.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.flux.data.model.HabitTimerSession
import kotlinx.coroutines.flow.Flow

@Dao
interface HabitTimerDao {
    @Query("SELECT * FROM HabitTimerSession WHERE slot = 0")
    fun observe(): Flow<HabitTimerSession?>

    @Query("SELECT * FROM HabitTimerSession WHERE slot = 0")
    suspend fun current(): HabitTimerSession?

    @Upsert
    suspend fun save(session: HabitTimerSession)

    @Query("DELETE FROM HabitTimerSession WHERE habitId = :habitId")
    suspend fun deleteForHabit(habitId: String)

    @Query("DELETE FROM HabitTimerSession WHERE habitId IN (SELECT id FROM HabitModel WHERE workspaceId = :workspaceId)")
    suspend fun deleteForWorkspace(workspaceId: String)
}
