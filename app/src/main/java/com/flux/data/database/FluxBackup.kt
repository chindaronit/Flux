package com.flux.data.database

import com.flux.data.model.CalendarEventEntity
import com.flux.data.model.CalendarEventOverrideEntity
import com.flux.data.model.EventCompletionEntity
import com.flux.data.model.LegacyEventCompletionEntity
import com.flux.data.model.EventInstanceModel
import com.flux.data.model.EventModel
import com.flux.data.model.HabitInstanceModel
import com.flux.data.model.HabitModel
import com.flux.data.model.JournalModel
import com.flux.data.model.LabelModel
import com.flux.data.model.NotesModel
import com.flux.data.model.NoteFolder
import com.flux.data.model.ProgressBoardModel
import com.flux.data.model.SettingsModel
import com.flux.data.model.TodoInstance
import com.flux.data.model.TodoModel
import com.flux.data.model.WorkspaceModel
import kotlinx.serialization.Serializable

@Serializable
data class FluxBackup(
    val workspaces: List<WorkspaceModel> = emptyList(),
    val notes: List<NotesModel> = emptyList(),
    val noteFolders: List<NoteFolder> = emptyList(),
    val todos: List<TodoModel> = emptyList(),
    val todoInstances: List<TodoInstance> = emptyList(),
    val habits: List<HabitModel> = emptyList(),
    val habitInstances: List<HabitInstanceModel> = emptyList(),
    val journals: List<JournalModel> = emptyList(),
    val labels: List<LabelModel> = emptyList(),
    val events: List<EventModel> = emptyList(),
    val eventInstances: List<EventInstanceModel> = emptyList(),
    val progressBoardItems: List<ProgressBoardModel> = emptyList(),
    val settings: SettingsModel = SettingsModel(),
    val calendar: CalendarBackup? = null,
)

@Serializable
data class CalendarBackup(
    val version: Int = 1,
    val events: List<CalendarEventEntity> = emptyList(),
    val overrides: List<CalendarEventOverrideEntity> = emptyList(),
    val completions: List<EventCompletionEntity> = emptyList(),
    val archivedCompletions: List<LegacyEventCompletionEntity> = emptyList()
)