package com.flux.ui.viewModel

import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.Flow
import android.content.Context
import android.widget.Toast
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.flux.data.model.EventModel
import com.flux.data.model.toScheduleRequest
import com.flux.data.repository.EventRepository
import com.flux.data.repository.SettingsRepository
import com.flux.other.shared.Constants
import com.flux.other.calendar.ICalendarCodec
import com.flux.other.calendar.ImportedEventReminders
import com.flux.data.model.ImportedCalendarSeries
import com.flux.R
import com.flux.other.cancelReminder
import com.flux.other.shared.getOrCreateDirectory
import com.flux.ui.events.TaskEvents
import com.flux.ui.state.EventState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStreamWriter
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

// destructuring support
operator fun <A, B, C, D> Quadruple<A, B, C, D>.component1() = first
operator fun <A, B, C, D> Quadruple<A, B, C, D>.component2() = second
operator fun <A, B, C, D> Quadruple<A, B, C, D>.component3() = third
operator fun <A, B, C, D> Quadruple<A, B, C, D>.component4() = fourth

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class EventViewModel @Inject constructor(
    private val repository: EventRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _state = MutableStateFlow(EventState())
    val state: StateFlow<EventState> = _state.asStateFlow()

    fun onEvent(event: TaskEvents) {
        viewModelScope.launch { reduce(event) }
    }

    private fun updateState(reducer: (EventState) -> EventState) {
        _state.update(reducer)
    }

    fun observeScoped(
        workspaceIds: List<String>,
        itemId: String? = null,
        legacyWeekStart: Long? = null
    ): Flow<EventState> {
        val events = legacyWeekStart?.let { repository.observeLegacyEvents(workspaceIds) } ?: flowOf(emptyList())
        val instances = legacyWeekStart?.let { repository.observeLegacyInstances(workspaceIds, it, it + 7) }
            ?: flowOf(emptyList())
        return combine(
            state,
            repository.observeScopedSeries(workspaceIds, itemId),
            repository.observeScopedCompletions(workspaceIds, itemId),
            events,
            instances
        ) { current, series, completions, legacyEvents, legacyInstances ->
            current.copy(
                isAllEventsLoading = false,
                isDatedEventLoading = false,
                calendarSeries = series,
                calendarCompletions = completions.toSet(),
                allEvent = legacyEvents,
                allEventInstances = legacyInstances
            )
        }
    }

    private fun reduce(event: TaskEvents) {
        when (event) {
            is TaskEvents.ChangeMonth -> updateState { it.copy(selectedYearMonth = event.newYearMonth) }
            is TaskEvents.ChangeDate -> {
                val newDate = event.newLocalDate
                updateState {
                    it.copy(
                        selectedDate = newDate,
                        selectedYearMonth = YearMonth.from(
                            LocalDate.ofEpochDay(newDate)
                        )
                    )
                }
            }
            is TaskEvents.DeleteTask -> deleteEvent(event.eventId, event.context)
            is TaskEvents.DeleteAllWorkspaceEvents -> deleteWorkspaceEvents(event.workspaceId, event.context)
            is TaskEvents.ImportIcsEvents -> importIcsEvents(event.context, event.series, event.replaceExisting)
            is TaskEvents.ToggleCalendarCompletion -> viewModelScope.launch(Dispatchers.IO) {
                repository.setCalendarCompletion(event.eventId, event.key, event.day, event.done)
            }
            is TaskEvents.SaveCalendarDocument -> viewModelScope.launch {
                val result = withContext(Dispatchers.IO) {
                    try {
                        val id = repository.saveCalendarDocument(event.workspaceId, event.eventId, event.document)
                        repository.loadCalendarSeries(id)?.let {
                            ImportedEventReminders.schedule(event.context, it)
                        }
                        null
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        e.message ?: "Could not save calendar event"
                    }
                }
                event.onResult(result)
            }
            is TaskEvents.ExportWorkspaceCalendar -> viewModelScope.launch {
                val success = withContext(Dispatchers.IO) {
                    try {
                        val series = repository.loadCalendarSeriesForReminders().filter {
                            it.event.workspaceId == event.workspaceId
                        }
                        exportIcsToStorage(event.context, event.title, ICalendarCodec.writeWorkspace(series))
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        false
                    }
                }
                Toast.makeText(event.context, if (success) R.string.calendar_export_success else R.string.calendar_export_failure, Toast.LENGTH_SHORT).show()
            }
            is TaskEvents.TransferCalendarEvent -> viewModelScope.launch {
                val ids = withContext(Dispatchers.IO) {
                    try {
                        repository.transferCalendarEvent(event.eventId, event.destinationIds, event.move)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
                if (ids.isNotEmpty()) {
                    if (event.move) ImportedEventReminders.cancel(event.context, event.eventId)
                    event.onResult(true)
                    withContext(Dispatchers.IO) {
                        ids.forEach { id ->
                            repository.loadCalendarSeries(id)?.let { ImportedEventReminders.schedule(event.context, it) }
                        }
                    }
                } else event.onResult(false)
            }
            is TaskEvents.ExportIcsEvents -> exportICSEvents(event.context, event.eventId)
        }
    }

    private fun deleteEvent(eventId: String, context: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteEvent(eventId)
            ImportedEventReminders.cancel(context, eventId)
        }
    }

    private fun importIcsEvents(context: Context, series: List<ImportedCalendarSeries>, replaceExisting: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val count = try {
                repository.importCalendarSeries(series, replaceExisting).also {
                    ImportedEventReminders.reconcile(context)
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                null
            }
            withContext(Dispatchers.Main) {
                val message = if (count == null) context.getString(R.string.calendar_import_error)
                else context.getString(R.string.calendar_import_count, count, series.size - count)
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun deleteWorkspaceEvents(workspaceId: String, context: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.loadWorkspaceEvents(workspaceId)
                .forEach { event -> cancelReminder(context, event.toScheduleRequest()) }
            val series = repository.loadWorkspaceSeries(workspaceId)
            repository.deleteAllWorkspaceEvent(workspaceId)
            series.forEach { ImportedEventReminders.cancel(context, it.event.id) }
        }
    }

    private fun exportICSEvents(context: Context, eventId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val success = try {
                val series = repository.loadCalendarSeries(eventId)
                series != null && exportIcsToStorage(
                    context = context,
                    title = series.event.title,
                    content = ICalendarCodec.writeSeries(series)
                )
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                false
            }
            withContext(Dispatchers.Main) {
                Toast.makeText(
                    context,
                    if (success) R.string.event_export_success else R.string.event_export_failure,
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private suspend fun exportIcsToStorage(
        context: Context,
        title: String,
        content: String
    ): Boolean {
        val rootUri = settingsRepository.getStorageRoot()

        val dir = getOrCreateDirectory(
            context,
            rootUri,
            Constants.File.FLUX
        ) ?: return false

        return exportAsIcs(dir, context, title, content)
    }

    private fun exportAsIcs(
        dir: DocumentFile,
        context: Context,
        eventTitle: String,
        content: String
    ): Boolean {
        val safeName = eventTitle
            .trim()
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
            .ifBlank { "event" }

        val file = dir.createFile("text/calendar", "$safeName.ics") ?: return false

        return try {
            context.contentResolver
                .openOutputStream(file.uri)
                ?.use { stream ->
                    OutputStreamWriter(stream, Charsets.UTF_8).use { it.write(content) }
                } ?: return false

            true
        } catch (_: Exception) {
            false
        }
    }
}
