package com.flux.data.repository

import androidx.room.withTransaction
import com.flux.data.database.FluxDatabase
import com.flux.data.model.HabitConfig
import com.flux.data.model.HabitInstanceModel
import com.flux.data.model.HabitTimerSession
import com.flux.data.model.isActiveOn
import com.flux.data.model.isCompleted
import com.flux.data.model.startDateAsLocalDate
import com.flux.widgets.habits.HabitWidgetUpdater
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject

class HabitTimerRepository @Inject constructor(
    private val db: FluxDatabase,
    private val widgets: HabitWidgetUpdater
) {
    private val timer get() = db.habitTimerDao

    fun observe() = timer.observe()
    fun observeHabit(id: String) = db.habitDao.observeHabitById(id)
    suspend fun restore(bootCount: Int) = db.withTransaction { restoreSession(bootCount) }

    private suspend fun restoreSession(bootCount: Int): HabitTimerSession? {
        val session = timer.current() ?: return null
        if (session.bootCount == bootCount) return session
        return session.copy(
            startedElapsedMillis = null,
            bootCount = bootCount,
            revision = session.revision + 1
        ).also { timer.save(it) }
    }

    suspend fun start(habitId: String, now: Long, bootCount: Int, scheduled: Boolean = false): Boolean = db.withTransaction {
        val habit = db.habitDao.getHabitById(habitId) ?: return@withTransaction false
        val config = habit.habitConfig as? HabitConfig.Timed ?: return@withTransaction false
        if (!db.workspaceDao.exists(habit.workspaceId)) return@withTransaction false
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val start = habit.startDateAsLocalDate(zone)
        if (today < start || !habit.recurrence.isActiveOn(today, start)) return@withTransaction false
        if (habit.endDateTime != -1L &&
            today > Instant.ofEpochMilli(habit.endDateTime).atZone(zone).toLocalDate()
        ) return@withTransaction false
        val date = today.toEpochDay()
        val instance = db.habitInstanceDao.getHabitInstance(habitId, date)
        if (scheduled && instance?.isCompleted(habit) == true) return@withTransaction false
        val existing = restoreSession(bootCount)
        if (existing != null) {
            if (existing.habitId != habitId || existing.instanceDate != date || !scheduled) return@withTransaction false
            if (existing.startedElapsedMillis == null) {
                timer.save(existing.copy(startedElapsedMillis = now, revision = existing.revision + 1))
            }
            return@withTransaction true
        }
        val logged = instance?.timeSpent?.coerceAtLeast(0L) ?: 0L
        val goal = config.durationMillis.coerceAtLeast(60_000L)
        val extra = instance?.extraTimerMillis?.coerceAtLeast(0L) ?: 0L
        val budget = (goal + extra.coerceAtMost(Long.MAX_VALUE - goal)).coerceAtMost(MAX_DAILY_TIME)
        val remaining = (budget - logged).coerceAtLeast(0L)
        if (remaining == 0L) return@withTransaction false
        timer.save(HabitTimerSession(
            sessionId = UUID.randomUUID().toString(),
            habitId = habitId,
            instanceDate = date,
            targetMillis = remaining,
            accumulatedMillis = 0L,
            startedElapsedMillis = now,
            bootCount = bootCount
        ))
        true
    }

    suspend fun update(id: String, revision: Long, action: Action, now: Long, bootCount: Int) {
        val logged = db.withTransaction {
            val session = restoreSession(bootCount) ?: return@withTransaction false
            if (session.sessionId != id || session.revision != revision) return@withTransaction false
            val habit = db.habitDao.getHabitById(session.habitId) ?: return@withTransaction false
            val elapsed = session.elapsedAt(now)
            if (session.startedElapsedMillis != null && elapsed >= session.targetMillis) {
                val completed = session.targetMillis.coerceAtLeast(0L)
                if (completed > 0L) addTime(habit.id, habit.workspaceId, session.instanceDate, completed)
                timer.deleteForHabit(habit.id)
                return@withTransaction completed > 0L
            }
            when (action) {
                Action.PAUSE -> if (session.startedElapsedMillis != null) {
                    timer.save(session.copy(
                        accumulatedMillis = elapsed,
                        startedElapsedMillis = null,
                        revision = session.revision + 1
                    ))
                }
                Action.RESUME -> if (session.startedElapsedMillis == null) {
                    timer.save(session.copy(startedElapsedMillis = now, revision = session.revision + 1))
                }
                Action.CHECKPOINT -> Unit
                Action.STOP -> {
                    val completed = elapsed.coerceAtMost(session.targetMillis).coerceAtLeast(0L)
                    if (completed > 0L) addTime(habit.id, habit.workspaceId, session.instanceDate, completed)
                    timer.deleteForHabit(habit.id)
                    return@withTransaction completed > 0L
                }
            }
            false
        }
        if (logged) widgets.refreshAll()
    }

    suspend fun addTimerTime(habitId: String, date: Long, millis: Long, now: Long, bootCount: Int) {
        if (millis <= 0L) return
        db.withTransaction {
            val habit = db.habitDao.getHabitById(habitId) ?: return@withTransaction
            val config = habit.habitConfig as? HabitConfig.Timed ?: return@withTransaction
            var current = restoreSession(bootCount)
            if (current != null && (current.habitId != habitId || current.instanceDate != date)) return@withTransaction
            if (current != null && current.startedElapsedMillis != null && current.elapsedAt(now) >= current.targetMillis) {
                addTime(habit.id, habit.workspaceId, date, current.targetMillis)
                timer.deleteForHabit(habitId)
                current = null
            }
            val previous = db.habitInstanceDao.getHabitInstance(habitId, date)
                ?: HabitInstanceModel(habitId = habitId, workspaceId = habit.workspaceId, instanceDate = date)
            val goal = config.durationMillis.coerceAtLeast(60_000L)
            val extra = previous.extraTimerMillis.coerceAtLeast(0L)
            val budget = goal + extra.coerceAtMost(Long.MAX_VALUE - goal)
            val baseline = maxOf(budget, previous.timeSpent.coerceAtLeast(0L))
            val available = (MAX_DAILY_TIME - baseline).coerceAtLeast(0L)
            val added = millis.coerceAtMost(available)
            if (added == 0L) return@withTransaction
            val total = baseline + added
            db.habitInstanceDao.upsertInstance(previous.copy(extraTimerMillis = total - goal))
            if (current != null) {
                val target = current.targetMillis + added.coerceAtMost(Long.MAX_VALUE - current.targetMillis)
                timer.save(current.copy(targetMillis = target, revision = current.revision + 1))
            }
        }
        widgets.refreshAll()
    }

    suspend fun toggleDate(habitId: String, date: Long) {
        val updated = db.withTransaction {
            val habit = db.habitDao.getHabitById(habitId) ?: return@withTransaction false
            val config = habit.habitConfig as? HabitConfig.Timed ?: return@withTransaction false
            val zone = ZoneId.systemDefault()
            val day = LocalDate.ofEpochDay(date)
            val start = habit.startDateAsLocalDate(zone)
            if (day > LocalDate.now(zone) || day < start || !habit.recurrence.isActiveOn(day, start)) return@withTransaction false
            if (habit.endDateTime != -1L &&
                day > Instant.ofEpochMilli(habit.endDateTime).atZone(zone).toLocalDate()
            ) return@withTransaction false
            val instance = db.habitInstanceDao.getHabitInstance(habitId, date)
                ?: HabitInstanceModel(habitId = habitId, workspaceId = habit.workspaceId, instanceDate = date)
            val goal = config.durationMillis.coerceIn(1L, MAX_DAILY_TIME)
            val time = if (instance.timeSpent >= goal) 0L else goal
            db.habitInstanceDao.upsertInstance(instance.copy(timeSpent = time))
            true
        }
        if (updated) widgets.refreshAll()
    }

    suspend fun logManually(habitId: String, date: Long, millis: Long) {
        if (millis <= 0L) return
        val logged = db.withTransaction {
            val habit = db.habitDao.getHabitById(habitId) ?: return@withTransaction false
            if (habit.habitConfig !is HabitConfig.Timed) return@withTransaction false
            addTime(habit.id, habit.workspaceId, date, millis)
            true
        }
        if (logged) widgets.refreshAll()
    }

    private suspend fun addTime(id: String, workspaceId: String, date: Long, millis: Long) {
        val dao = db.habitInstanceDao
        val previous = dao.getHabitInstance(id, date)
            ?: HabitInstanceModel(habitId = id, workspaceId = workspaceId, instanceDate = date)
        val total = previous.timeSpent.coerceAtLeast(0L)
        val available = (MAX_DAILY_TIME - total).coerceAtLeast(0L)
        dao.upsertInstance(previous.copy(
            timeSpent = total + millis.coerceAtMost(available),
            isRunning = false
        ))
    }

    enum class Action { PAUSE, RESUME, STOP, CHECKPOINT }

    companion object {
        const val MAX_DAILY_TIME = 24 * 60 * 60 * 1000L
    }
}
