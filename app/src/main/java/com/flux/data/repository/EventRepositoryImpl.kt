package com.flux.data.repository

import kotlinx.coroutines.flow.first
import androidx.room.withTransaction
import com.flux.data.repository.CalendarLegacyBridge
import com.flux.data.model.ImportedCalendarSeries
import com.flux.other.ICalendarCodec
import com.flux.data.model.EventCompletionEntity
import com.flux.data.database.FluxDatabase
import com.flux.data.model.EventInstanceModel
import com.flux.data.model.EventModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject

class EventRepositoryImpl @Inject constructor(
    private val db: FluxDatabase
) : EventRepository {
    private val bridge = CalendarLegacyBridge(db)

    override suspend fun upsertEvent(event: EventModel) = db.withTransaction {
        bridge.saveEvent(event)
    }

    override suspend fun upsertEvents(events: List<EventModel>) = db.withTransaction {
        events.forEach { bridge.saveEvent(it) }
    }

    override suspend fun upsertEventInstance(eventInstanceModel: EventInstanceModel) = db.withTransaction {
        bridge.saveCompletion(eventInstanceModel)
    }

    override suspend fun deleteEventInstance(eventInstanceModel: EventInstanceModel) = db.withTransaction {
        bridge.deleteCompletion(eventInstanceModel)
    }

    override suspend fun loadAllEvents(): List<EventModel> = db.eventDao.loadAllEvents()

    override suspend fun loadCalendarSeries(id: String): ImportedCalendarSeries? = db.withTransaction {
        db.calendarEventDao.find(id)?.let { ImportedCalendarSeries(it, db.calendarEventDao.overrides(id)) }
    }

    override suspend fun loadCalendarSeriesForReminders(): List<ImportedCalendarSeries> = db.withTransaction {
        db.calendarEventDao.all().map { row ->
            ImportedCalendarSeries(row, db.calendarEventDao.overrides(row.id))
        }
    }

    override suspend fun saveCalendarDocument(
        workspaceId: String, eventId: String?, document: String
    ): String = db.withTransaction {
        val series = ICalendarCodec.readSeries(document, workspaceId).singleOrNull()
            ?: throw IllegalArgumentException("Provide exactly one event series")
        val row = series.event
        val existing = db.calendarEventDao.findByUid(workspaceId, row.uid)
        require(if (eventId == null) existing == null else existing?.id == eventId) {
            "The event UID must be unique and cannot change when editing"
        }
        persistCalendarSeries(series.copy(event = row.copy(
            isImported = existing?.isImported ?: false
        )), eventId ?: row.id)
        eventId ?: row.id
    }

    override suspend fun importCalendarSeries(
        series: List<ImportedCalendarSeries>, replaceExisting: Boolean
    ): Int = db.withTransaction {
        var saved = 0
        for (item in series) {
            val row = item.event
            val existing = db.calendarEventDao.findByUid(row.workspaceId, row.uid)
            if (existing != null && !replaceExisting) continue
            persistCalendarSeries(item, existing?.id ?: row.id)
            saved++
        }
        saved
    }

    private suspend fun persistCalendarSeries(series: ImportedCalendarSeries, id: String) {
        val row = series.event.copy(id = id)
        db.calendarEventDao.upsert(row)
        db.calendarEventDao.deleteOverrides(id)
        db.calendarEventDao.upsertOverrides(series.overrides.map { it.copy(eventId = id) })
    }

    override suspend fun setCalendarCompletion(eventId: String, occurrenceKey: String, day: Long, done: Boolean) =
        db.withTransaction {
            val event = db.calendarEventDao.find(eventId) ?: return@withTransaction
            if (done) {
                db.calendarEventDao.complete(EventCompletionEntity(eventId, occurrenceKey))
            } else {
                db.calendarEventDao.undoCompletion(eventId, occurrenceKey)
            }

        }

    override suspend fun deleteEvent(eventId: String) = db.withTransaction {
        db.eventInstanceDao.deleteAllEventInstance(eventId)
        db.eventDao.findById(eventId)?.let { db.eventDao.deleteEvent(it) }
        db.calendarEventDao.delete(eventId)
        db.calendarEventDao.deleteEventArchive(eventId)
    }

    override suspend fun transferCalendarEvent(eventId: String, destinations: List<String>, move: Boolean): List<String> =
        db.withTransaction {
            val source = requireNotNull(loadCalendarSeries(eventId))
            val targets = destinations.distinct().filter { it != source.event.workspaceId }
            require(targets.isNotEmpty())
            val completions = if (move) db.calendarEventDao.completions(eventId) else emptyList()
            val archived = if (move) db.calendarEventDao.archivedCompletionsForEvent(eventId) else emptyList()
            val ids = targets.map { workspaceId ->
                require(db.calendarEventDao.findByUid(workspaceId, source.event.uid) == null)
                val id = UUID.randomUUID().toString()
                persistCalendarSeries(source.copy(event = source.event.copy(workspaceId = workspaceId)), id)
                completions.forEach { db.calendarEventDao.complete(it.copy(eventId = id)) }
                archived.forEach { db.calendarEventDao.archive(it.copy(eventId = id, workspaceId = workspaceId)) }
                id
            }
            if (move) deleteEvent(eventId)
            ids
        }

    override suspend fun deleteAllWorkspaceEvent(workspaceId: String) = db.withTransaction {
        db.eventDao.deleteAllWorkspaceEvents(workspaceId)
        db.eventInstanceDao.deleteAllWorkspaceInstance(workspaceId)
        db.calendarEventDao.deleteWorkspace(workspaceId)
        db.calendarEventDao.deleteWorkspaceArchive(workspaceId)
    }

    override fun observeScopedSeries(workspaceIds: List<String>, itemId: String?) =
        db.calendarEventDao.observeScoped(workspaceIds, itemId).map { rows ->
            rows.map { ImportedCalendarSeries(it.event, it.overrides) }
        }

    override fun observeScopedCompletions(workspaceIds: List<String>, itemId: String?) =
        db.calendarEventDao.observeScopedCompletions(workspaceIds, itemId)

    override fun observeLegacyEvents(workspaceIds: List<String>) =
        db.eventDao.observeLegacyOnly(workspaceIds)

    override fun observeLegacyInstances(workspaceIds: List<String>, from: Long, until: Long) =
        db.eventInstanceDao.observeLegacyOnly(workspaceIds, from, until)

    override suspend fun loadWorkspaceEvents(workspaceId: String) =
        db.eventDao.loadWorkspaceEvents(workspaceId)

    override suspend fun loadWorkspaceSeries(workspaceId: String) =
        observeScopedSeries(listOf(workspaceId), null).first()
}
