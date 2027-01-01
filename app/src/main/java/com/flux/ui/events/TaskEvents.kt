package com.flux.ui.events

import android.content.Context
import com.flux.data.model.ImportedCalendarSeries
import java.time.YearMonth

sealed class TaskEvents {
    data class DeleteAllWorkspaceEvents(val workspaceId: String, val context: Context) : TaskEvents()
    data class ImportIcsEvents(
        val context: Context, val series: List<ImportedCalendarSeries>, val replaceExisting: Boolean = false,
    ) : TaskEvents()
    data class SaveCalendarDocument(
        val context: Context,
        val workspaceId: String,
        val eventId: String?,
        val document: String,
        val onResult: (String?) -> Unit
    ) : TaskEvents()
    data class ExportWorkspaceCalendar(val context: Context, val workspaceId: String, val title: String) : TaskEvents()
    data class ToggleCalendarCompletion(val eventId: String, val key: String, val day: Long, val done: Boolean) : TaskEvents()
    data class ExportIcsEvents(val context: Context, val eventId: String) : TaskEvents()
    data class DeleteTask(val eventId: String, val context: Context) : TaskEvents()
    data class TransferCalendarEvent(
        val context: Context,
        val eventId: String,
        val destinationIds: List<String>,
        val move: Boolean,
        val onResult: (Boolean) -> Unit
    ) : TaskEvents()
    data class ChangeMonth(val newYearMonth: YearMonth) : TaskEvents()
    data class ChangeDate(val newLocalDate: Long) : TaskEvents()
}