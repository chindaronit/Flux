package com.flux.data.repository

import com.flux.data.model.EventCompletionEntity
import com.flux.data.model.LegacyEventCompletionEntity
import com.flux.other.calendar.ICalendarCodec
import com.flux.other.calendar.LegacyCalendarEvent

import com.flux.data.database.FluxDatabase
import com.flux.data.model.EventInstanceModel
import com.flux.data.model.EventModel
import java.time.ZoneId
import java.util.UUID

/** Keeps the existing event screens and history consistent during the transition. */
internal class CalendarLegacyBridge(private val db: FluxDatabase) {
    private val calendar get() = db.calendarEventDao

    suspend fun saveEvent(event: EventModel) {
        val converter = LegacyCalendarEvent(ZoneId.systemDefault())
        val existing = calendar.find(event.id)
        if (existing?.isImported == true) {
            val old = requireNotNull(db.eventDao.findById(event.id))
            require(event.copy(title = old.title, description = old.description) == old) {
                "Imported event timing must be edited using iCalendar."
            }
            db.eventDao.upsertEvent(event)
            calendar.upsert(ICalendarCodec.editImportedText(existing, event.title, event.description))
            return
        }
        val preferredUid = existing?.uid ?: LegacyCalendarEvent.legacyUid(event.id)
        val owner = calendar.findByUid(event.workspaceId, preferredUid)
        val uid = if ((owner == null) || (owner.id == event.id)) preferredUid else UUID.randomUUID().toString() + "@flux"
        db.eventDao.upsertEvent(event)
        calendar.upsert(converter.convert(event, uid))
    }

    suspend fun saveCompletion(instance: EventInstanceModel) {
        db.eventInstanceDao.upsertEventInstance(instance)
        val key = occurrenceKey(instance)
        if (key == null) {
            calendar.archive(LegacyEventCompletionEntity(instance.eventId, instance.workspaceId, instance.instanceDate))
        } else {
            calendar.complete(EventCompletionEntity(instance.eventId, key))
            calendar.deleteArchivedCompletion(instance.eventId, instance.instanceDate)
        }
    }

    suspend fun deleteCompletion(instance: EventInstanceModel) {
        db.eventInstanceDao.deleteEventInstance(instance)
        occurrenceKey(instance)?.let { calendar.undoCompletion(instance.eventId, it) }
        calendar.deleteArchivedCompletion(instance.eventId, instance.instanceDate)
    }

    private suspend fun occurrenceKey(instance: EventInstanceModel): String? {
        if (calendar.find(instance.eventId)?.workspaceId != instance.workspaceId) return null
        val event = db.eventDao.findById(instance.eventId) ?: return null
        return LegacyCalendarEvent(ZoneId.systemDefault()).completionKey(event, instance.instanceDate)
    }
}
