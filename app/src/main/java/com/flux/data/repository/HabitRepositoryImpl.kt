package com.flux.data.repository

import androidx.room.withTransaction
import com.flux.data.database.FluxDatabase
import com.flux.data.dao.HabitInstanceDao
import com.flux.data.dao.HabitsDao
import com.flux.data.dao.WorkspaceDao
import com.flux.data.model.HabitConfig
import com.flux.data.model.HabitDataItem
import com.flux.data.model.HabitInstanceModel
import com.flux.data.model.HabitModel
import com.flux.data.model.HabitWithStatus
import com.flux.data.model.isActiveOn
import com.flux.data.model.isCompleted
import com.flux.data.model.isLive
import com.flux.data.model.startDateAsLocalDate
import com.flux.widgets.habits.HabitWidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlin.time.Duration.Companion.minutes

class HabitRepositoryImpl @Inject constructor(
    private val dao: HabitsDao,
    private val instanceDao: HabitInstanceDao,
    private val workspaceDao: WorkspaceDao,
    private val widgetUpdater: HabitWidgetUpdater,
    private val db: FluxDatabase,
) : HabitRepository {

    override suspend fun getHabitInstance(habitId: String, instanceDate: Long): HabitInstanceModel? {
        return withContext(Dispatchers.IO) { instanceDao.getHabitInstance(habitId, instanceDate) }
    }

    override suspend fun upsertHabit(habit: HabitModel) {
        db.withTransaction {
            val existing = dao.getHabitById(habit.id)
            val habitToSave = if (existing == null) {
                val nextOrder = dao.getMaxOrder(habit.workspaceId) + 1
                habit.copy(order = nextOrder)
            } else {
                habit
            }

            if (habitToSave.habitConfig !is HabitConfig.Timed) db.habitTimerDao.deleteForHabit(habit.id)
            dao.upsertHabit(habitToSave)
        }
        widgetUpdater.refreshAll()
    }

    override suspend fun deleteInstance(habitInstance: HabitInstanceModel) {
        withContext(Dispatchers.IO) { instanceDao.deleteInstance(habitInstance) }
        widgetUpdater.refreshAll()
    }

    override suspend fun upsertHabitInstance(habitInstance: HabitInstanceModel) {
        withContext(Dispatchers.IO) { instanceDao.upsertInstance(habitInstance) }
        widgetUpdater.refreshAll()
    }

    override suspend fun loadAllHabits(): List<HabitModel> {
        return withContext(Dispatchers.IO) { dao.loadAllHabits() }
    }

    override suspend fun loadAllHabitsInstances(): List<HabitInstanceModel> {
        return withContext(Dispatchers.IO) { instanceDao.loadAllInstances() }
    }

    override suspend fun updateOrder(habitIds: List<String>) {
        habitIds.forEachIndexed { index, id ->
            dao.updateOrder(id = id, order = index)
        }
        widgetUpdater.refreshAll()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observePublicHabits(): Flow<List<HabitModel>> {
        return workspaceDao.observePublicWorkspaceIds()
            .flatMapLatest { workspaceIds ->
                if (workspaceIds.isEmpty()) {
                    flowOf(emptyList())
                } else {
                    dao.observePublicHabits(workspaceIds)
                }
            }
    }

    override suspend fun toggleHabit(habit: HabitModel, currentlyCompleted: Boolean) {
        val today = LocalDate.now()
        val todayEpoch = today.toEpochDay()
        val zoneId = ZoneId.systemDefault()
        db.withTransaction {
            val currentHabit = dao.getHabitById(habit.id) ?: return@withTransaction
            val startDate = currentHabit.startDateAsLocalDate(zoneId)
            if (!currentHabit.isLive() || (startDate > today) ||
                !currentHabit.recurrence.isActiveOn(today, startDate)
            ) return@withTransaction

            val oldInstance = instanceDao.getHabitInstance(currentHabit.id, todayEpoch)
            when (currentHabit.habitConfig) {
                is HabitConfig.Simple -> toggleSimpleHabit(
                    currentHabit, todayEpoch, oldInstance != null, oldInstance,
                )
                is HabitConfig.Counted -> incrementCountedHabit(currentHabit, todayEpoch, oldInstance)
                is HabitConfig.Timed -> Unit
            }
        }
        widgetUpdater.refreshAll()
    }

    private suspend fun toggleSimpleHabit(
        habit: HabitModel,
        todayEpoch: Long,
        currentlyCompleted: Boolean,
        oldInstance: HabitInstanceModel?,
    ) {
        if (currentlyCompleted) {
            oldInstance?.let { instanceDao.deleteInstance(it) }
        } else if (oldInstance == null) {
            instanceDao.upsertInstance(
                HabitInstanceModel(
                    habitId = habit.id,
                    workspaceId = habit.workspaceId,
                    instanceDate = todayEpoch,
                )
            )
        }
    }

    private suspend fun incrementCountedHabit(
        habit: HabitModel,
        todayEpoch: Long,
        oldInstance: HabitInstanceModel?,
    ) {
        instanceDao.upsertInstance(
            HabitInstanceModel(
                habitId = habit.id,
                workspaceId = habit.workspaceId,
                instanceDate = todayEpoch,
                count = (oldInstance?.count ?: 0) + 1,
            )
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeTodayHabitStatuses(): Flow<List<HabitWithStatus>> {
        return flow {
            while (currentCoroutineContext().isActive) {
                emit(Unit)
                delay(1.minutes)
            }
        }.flatMapLatest {
            val today = LocalDate.now()
            val todayEpoch = today.toEpochDay()
            val zoneId = ZoneId.systemDefault()
            val todayEndMillis = today.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()

            workspaceDao.observePublicWorkspaceIds()
                .flatMapLatest { publicWorkspaceIds ->
                    if (publicWorkspaceIds.isEmpty()) {
                        flowOf(emptyList())
                    } else {
                        combine(
                            dao.loadCandidateHabits(publicWorkspaceIds, System.currentTimeMillis(), todayEndMillis),
                            instanceDao.loadInstancesForDate(todayEpoch),
                        ) { candidateHabits, instances ->
                            val instanceByHabitId = instances.associateBy(HabitInstanceModel::habitId)
                            candidateHabits.asSequence()
                                .filter { it.isLive() }
                                .filter { it.recurrence.isActiveOn(today, it.startDateAsLocalDate(zoneId)) }
                                .map { habit ->
                                    val instance = instanceByHabitId[habit.id]
                                    HabitWithStatus(habit, instance?.isCompleted(habit) ?: false)
                                }
                                .toList()
                        }
                    }
                }
        }.flowOn(Dispatchers.Default)
    }

    override fun observeHabitDataItem(habitId: String): Flow<HabitDataItem?> {
        return combine(
            dao.observeHabitById(habitId),
            instanceDao.observeHabitInstances(habitId, LocalDate.now().minusDays(29).toEpochDay())
        ) { habit, instances ->
            if (habit == null) return@combine null

            HabitDataItem(habit, instances)
        }.flowOn(Dispatchers.Default)
    }

    override suspend fun deleteHabit(habit: HabitModel) {
        db.withTransaction {
            instanceDao.deleteAllInstances(habit.id)
            dao.deleteHabit(habit)
        }
        widgetUpdater.refreshAll()
    }

    override suspend fun deleteAllWorkspaceHabit(workspaceId: String) {
        db.withTransaction {
            dao.deleteAllWorkspaceHabit(workspaceId)
            instanceDao.deleteAllWorkspaceInstance(workspaceId)
        }
        widgetUpdater.refreshAll()
    }

    override fun observeScoped(workspaceIds: List<String>, itemId: String?): Flow<List<HabitModel>> =
        dao.observeScoped(workspaceIds, itemId)

    override fun observeScopedInstances(workspaceIds: List<String>, itemId: String?, from: Long, until: Long): Flow<List<HabitInstanceModel>> =
        instanceDao.observeScoped(workspaceIds, itemId, from, until)
}
