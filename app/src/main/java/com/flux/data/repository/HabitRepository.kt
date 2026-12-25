package com.flux.data.repository

import com.flux.data.model.HabitDataItem
import com.flux.data.model.HabitInstanceModel
import com.flux.data.model.HabitModel
import com.flux.data.model.HabitWithStatus
import kotlinx.coroutines.flow.Flow

interface HabitRepository {
    suspend fun getHabitInstance(habitId: String, instanceDate: Long): HabitInstanceModel?
    suspend fun upsertHabit(habit: HabitModel)
    suspend fun deleteHabit(habit: HabitModel)
    suspend fun deleteAllWorkspaceHabit(workspaceId: String)
    suspend fun deleteInstance(habitInstance: HabitInstanceModel)
    suspend fun upsertHabitInstance(habitInstance: HabitInstanceModel)
    suspend fun loadAllHabits(): List<HabitModel>
    suspend fun loadAllHabitsInstances(): List<HabitInstanceModel>
    suspend fun toggleHabit(habit: HabitModel, currentlyCompleted: Boolean)
    suspend fun updateOrder(habitIds: List<String>)
    fun observePublicHabits(): Flow<List<HabitModel>>
    fun observeTodayHabitStatuses(): Flow<List<HabitWithStatus>>
    fun observeHabitDataItem(habitId: String): Flow<HabitDataItem?>

    fun observeScoped(workspaceIds: List<String>, itemId: String?): Flow<List<HabitModel>>
    fun observeScopedInstances(workspaceIds: List<String>, itemId: String?, from: Long, until: Long): Flow<List<HabitInstanceModel>>
}
