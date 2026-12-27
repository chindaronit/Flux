package com.flux.data.database

import androidx.room.withTransaction
import com.flux.data.model.SettingsModel

internal suspend fun FluxDatabase.backupSnapshot(): FluxBackup = withTransaction {
    FluxBackup(
        workspaces = workspaceDao.getAll(),
        notes = notesDao.loadAllNotes(),
        noteFolders = notesDao.loadAllFolders(),
        todos = todoDao.loadAllLists(),
        todoInstances = todoInstanceDao.loadAllInstances(),
        habits = habitDao.loadAllHabits(),
        habitInstances = habitInstanceDao.loadAllInstances(),
        journals = journalDao.loadAllEntries(),
        labels = labelDao.getAll(),
        events = eventDao.loadAllEvents(),
        eventInstances = eventInstanceDao.getAll(),
        settings = settingsDao.loadSetting() ?: SettingsModel(),
        progressBoardItems = progressBoardDao.getAllBoardItems(),
        calendar = CalendarBackup(
            events = calendarEventDao.all(),
            overrides = calendarEventDao.allOverrides(),
            completions = calendarEventDao.allCompletions(),
            archivedCompletions = calendarEventDao.archivedCompletions()
        )
    )
}
