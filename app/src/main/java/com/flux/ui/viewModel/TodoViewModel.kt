package com.flux.ui.viewModel

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.Flow
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.flux.data.model.RecurrenceRule
import com.flux.data.model.TodoInstance
import com.flux.data.model.TodoModel
import com.flux.data.model.toScheduleRequest
import com.flux.data.repository.TodoRepository
import com.flux.other.cancelReminder
import com.flux.other.scheduleNextReminder
import com.flux.ui.events.TodoEvents
import com.flux.ui.state.TodoState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TodoViewModel @Inject constructor(
    private val repository: TodoRepository
) : ViewModel() {
    private val _state: MutableStateFlow<TodoState> = MutableStateFlow(TodoState())
    val state: StateFlow<TodoState> = _state.asStateFlow()

    fun observeScoped(workspaceIds: List<String>, itemId: String? = null, from: Long = Long.MIN_VALUE, until: Long = Long.MAX_VALUE, loadInstances: Boolean = false): Flow<TodoState> {
        val instanceFlow = if (loadInstances) repository.observeScopedInstances(workspaceIds, itemId, from, until)
            else flowOf(emptyList())
        return combine(state, repository.observeScoped(workspaceIds, itemId), instanceFlow) { current, rows, instances ->
            current.copy(isLoading = false, allLists = rows, allInstances = instances)
        }
    }

    fun onEvent(event: TodoEvents) {
        viewModelScope.launch { reduce(event = event) }
    }

    private fun updateState(reducer: (TodoState) -> TodoState) {
        _state.value = reducer(_state.value)
    }

    private fun reduce(event: TodoEvents) {
        when (event) {
            is TodoEvents.DeleteList -> { deleteList(event.context, event.data) }
            is TodoEvents.UpsertList -> { upsertList(event.context, event.isRemovingReminder, event.data) }
            is TodoEvents.DeleteAllWorkspaceLists -> deleteWorkspaceLists(event.context, event.workspaceId)
            is TodoEvents.CreateInstance -> createInstance(event.listId, event.workspaceId)
            is TodoEvents.UpsertInstance -> upsertInstance(event.instance)
            is TodoEvents.UpdateTodoOrder -> updateTodoOrder(event.todoIds)
        }
    }

    private fun updateTodoOrder(todoIds: List<String>){
        viewModelScope.launch(Dispatchers.IO) { repository.updateTodoOrder(todoIds) }
    }

    private fun createInstance(listId: String, workspaceId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val today = LocalDate.now().toEpochDay()
            val list = repository.observeScoped(listOf(workspaceId), listId).first().singleOrNull()
                ?: return@launch
            if (!repository.existInstance(listId, today)) {
                repository.upsertInstance(TodoInstance(
                    todoId = listId,
                    workspaceId = workspaceId,
                    instanceDate = today,
                    items = list.items.map { it.copy(isChecked = false) }
                ))
            }
        }
    }

    private fun upsertInstance(instance: TodoInstance) {
        viewModelScope.launch(Dispatchers.IO) { repository.upsertInstance(instance) }
    }

    private fun deleteWorkspaceLists(context: Context, workspaceId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.observeScoped(listOf(workspaceId), null).first().forEach { list ->
                if (list.recurrence is RecurrenceRule.Weekly) cancelReminder(context, list.toScheduleRequest())
            }
            repository.deleteAllWorkspaceLists(workspaceId)
        }
    }

    private fun deleteList(context: Context, data: TodoModel) {
        viewModelScope.launch(Dispatchers.IO) {
            if(data.recurrence is RecurrenceRule.Weekly) cancelReminder(context,data.toScheduleRequest())
            repository.deleteList(data)
        }
    }

    private fun upsertList(context: Context, isRemovingRecurrence: Boolean, data: TodoModel) {
        viewModelScope.launch(Dispatchers.IO) {
            if(data.recurrence is RecurrenceRule.Weekly){
                cancelReminder(context,data.toScheduleRequest())
                scheduleNextReminder(context, data.toScheduleRequest())
            }
            if(isRemovingRecurrence){
                cancelReminder(context,data.toScheduleRequest())
            }

            repository.upsertList(data)
        }
    }
}
