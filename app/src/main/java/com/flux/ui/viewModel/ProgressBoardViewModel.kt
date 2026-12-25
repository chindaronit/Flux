package com.flux.ui.viewModel

import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.Flow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.flux.data.model.ProgressBoardModel
import com.flux.data.repository.ProgressBoardRepository
import com.flux.ui.events.ProgressBoardEvents
import com.flux.ui.state.ProgressBoardState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ProgressBoardViewModel @Inject constructor(
    val repository: ProgressBoardRepository
) : ViewModel() {
    private val _state: MutableStateFlow<ProgressBoardState> = MutableStateFlow(ProgressBoardState())
    val state: StateFlow<ProgressBoardState> = _state.asStateFlow()

    fun observeScoped(workspaceIds: List<String>, itemId: String? = null): Flow<ProgressBoardState> =
        combine(state, repository.observeScoped(workspaceIds, itemId)) { current, rows ->
            current.copy(isLoading = false, allItems = rows)
        }

    fun onEvent(event: ProgressBoardEvents) {
        viewModelScope.launch { reduce(event = event) }
    }

    private fun updateState(reducer: (ProgressBoardState) -> ProgressBoardState) {
        _state.value = reducer(_state.value)
    }

    private fun reduce(event: ProgressBoardEvents) {
        when (event) {
            is ProgressBoardEvents.DeleteBoardItemsByWorkspace -> deleteBoardItemsByWorkspace(event.workspaceId)
            is ProgressBoardEvents.DeleteProgressItem -> deleteProgressItem(event.data)
            is ProgressBoardEvents.UpsertProgressItem -> upsertProgressItem(event.data)
        }
    }

    private fun deleteBoardItemsByWorkspace(workspaceId: String){
        viewModelScope.launch(Dispatchers.IO) { repository.deleteBoardItemsByWorkspace(workspaceId) }
    }

    private fun deleteProgressItem(data: ProgressBoardModel){
        viewModelScope.launch(Dispatchers.IO) { repository.deleteBoardItem(data) }
    }

    private fun upsertProgressItem(data: ProgressBoardModel){
        viewModelScope.launch(Dispatchers.IO) { repository.upsertBoardItem(data) }
    }
}
