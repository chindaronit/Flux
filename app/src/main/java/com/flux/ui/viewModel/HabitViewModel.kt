package com.flux.ui.viewModel

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.Flow
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.flux.data.model.HabitConfig
import com.flux.data.model.HabitInstanceModel
import com.flux.data.model.HabitModel
import com.flux.data.model.toScheduleRequest
import com.flux.data.repository.HabitRepository
import com.flux.data.repository.HabitTimerRepository
import com.flux.data.model.HabitTimerSession
import com.flux.other.HabitTimerNotifications
import com.flux.other.habitDetailsIntent
import android.content.Intent
import dagger.hilt.android.qualifiers.ApplicationContext
import com.flux.other.cancelReminder
import com.flux.other.scheduleNextReminder
import com.flux.ui.events.HabitEvents
import com.flux.ui.state.HabitState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HabitViewModel @Inject constructor(
    private val repository: HabitRepository,
    private val timerRepository: HabitTimerRepository,
    private val timer: HabitTimerNotifications,
    @ApplicationContext private val context: Context
) : ViewModel() {
    val timerSession = timer.session

    fun startTimer(habitId: String) {
        viewModelScope.launch { timer.start(habitId) }
    }

    fun updateTimer(session: HabitTimerSession, action: HabitTimerRepository.Action) {
        viewModelScope.launch { timer.update(session.sessionId, session.revision, action) }
    }

    fun addTimerTime(habitId: String, date: Long, millis: Long) {
        viewModelScope.launch { timer.addTime(habitId, date, millis) }
    }

    fun logHabitTime(habitId: String, date: Long, millis: Long) {
        viewModelScope.launch { timerRepository.logManually(habitId, date, millis) }
    }

    fun openActiveTimer(session: HabitTimerSession) {
        viewModelScope.launch {
            val habit = timerRepository.observeHabit(session.habitId).first() ?: return@launch
            context.startActivity(habitDetailsIntent(context, habit.workspaceId, habit.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun timerNotificationsEnabled() = timer.notificationsEnabled()
    fun refreshTimerNotification() = timer.refresh()

    private val _state: MutableStateFlow<HabitState> = MutableStateFlow(HabitState())
    val state: StateFlow<HabitState> = _state.asStateFlow()
    private val mutex = Mutex()

    fun observeScoped(workspaceIds: List<String>, itemId: String? = null, from: Long = Long.MIN_VALUE, until: Long = Long.MAX_VALUE): Flow<HabitState> =
        combine(state, repository.observeScoped(workspaceIds, itemId), repository.observeScopedInstances(workspaceIds, itemId, from, until)) { current, rows, instances ->
            current.copy(isLoading = false, allHabits = rows, allInstances = instances)
        }

    fun onEvent(event: HabitEvents) {
        viewModelScope.launch { reduce(event = event) }
    }

    private suspend fun updateState(reducer: (HabitState) -> HabitState) {
        mutex.withLock { _state.value = reducer(_state.value) }
    }

    private fun reduce(event: HabitEvents) {
        when (event) {
            is HabitEvents.DeleteHabit -> deleteHabit(event.habit, event.context)
            is HabitEvents.UpsertHabit -> upsertHabit(event.context, event.habit)
            is HabitEvents.UpdateInstance -> updateInstance(event.habitInstance, event.config)
            is HabitEvents.ToggleTimedDate -> viewModelScope.launch(Dispatchers.IO) {
                timerRepository.toggleDate(event.habitId, event.date)
            }
            is HabitEvents.DeleteAllWorkspaceHabits -> deleteWorkspaceHabits(event.workspaceId, event.context)
            is HabitEvents.UpdateOrder -> updateOrder(event.habitIds)
        }
    }

    private fun updateOrder(habitIds: List<String>){
        viewModelScope.launch(Dispatchers.IO) { repository.updateOrder(habitIds) }
    }

    private fun deleteWorkspaceHabits(workspaceId: String, context: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.observeScoped(listOf(workspaceId), null).first().forEach { habit ->
                cancelReminder(context, habit.toScheduleRequest())
            }
            repository.deleteAllWorkspaceHabit(workspaceId)
        }
    }

    private fun updateInstance(instance: HabitInstanceModel, config: HabitConfig) {
        if (config is HabitConfig.Timed) return
        viewModelScope.launch(Dispatchers.IO) {
            if (config is HabitConfig.Simple && repository.getHabitInstance(instance.habitId, instance.instanceDate) != null) {
                repository.deleteInstance(instance)
            } else {
                repository.upsertHabitInstance(instance)
            }
        }
    }

    private fun deleteHabit(data: HabitModel, context: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            cancelReminder(context,data.toScheduleRequest())
            repository.deleteHabit(data)
        }
    }

    private fun upsertHabit(context: Context, data: HabitModel) {
        viewModelScope.launch(Dispatchers.IO) {
            cancelReminder(context,data.toScheduleRequest())
            repository.upsertHabit(data)
            scheduleNextReminder(context = context, data.toScheduleRequest())
        }
    }
}
