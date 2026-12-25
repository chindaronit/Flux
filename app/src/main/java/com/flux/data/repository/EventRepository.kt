package com.flux.data.repository

import com.flux.data.model.ImportedCalendarSeries
import com.flux.data.model.EventCompletionEntity
import com.flux.data.model.EventInstanceModel
import com.flux.data.model.EventModel
import kotlinx.coroutines.flow.Flow

interface EventRepository {
    suspend fun upsertEvent(event: EventModel)
    suspend fun upsertEvents(events: List<EventModel>)
    suspend fun deleteEvent(eventId: String)
    suspend fun transferCalendarEvent(eventId: String, destinations: List<String>, move: Boolean): List<String>
    suspend fun deleteAllWorkspaceEvent(workspaceId: String)
    suspend fun deleteEventInstance(eventInstanceModel: EventInstanceModel)
    suspend fun upsertEventInstance(eventInstanceModel: EventInstanceModel)
    suspend fun loadAllEvents(): List<EventModel>
    suspend fun loadCalendarSeries(id: String): ImportedCalendarSeries?
    suspend fun loadCalendarSeriesForReminders(): List<ImportedCalendarSeries>
    suspend fun saveCalendarDocument(workspaceId: String, eventId: String?, document: String): String
    suspend fun importCalendarSeries(series: List<ImportedCalendarSeries>, replaceExisting: Boolean = false): Int
    suspend fun setCalendarCompletion(eventId: String, occurrenceKey: String, day: Long, done: Boolean)

    fun observeScopedSeries(workspaceIds: List<String>, itemId: String?): Flow<List<ImportedCalendarSeries>>
    fun observeScopedCompletions(workspaceIds: List<String>, itemId: String?): Flow<List<EventCompletionEntity>>
    fun observeLegacyEvents(workspaceIds: List<String>): Flow<List<EventModel>>
    fun observeLegacyInstances(workspaceIds: List<String>, from: Long, until: Long): Flow<List<EventInstanceModel>>
    suspend fun loadWorkspaceEvents(workspaceId: String): List<EventModel>
    suspend fun loadWorkspaceSeries(workspaceId: String): List<ImportedCalendarSeries>
}
