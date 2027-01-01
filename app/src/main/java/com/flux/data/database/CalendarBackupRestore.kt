package com.flux.data.database

import com.flux.data.repository.CalendarLegacyBridge
import com.flux.other.calendar.ICalendarCodec
import com.flux.data.model.ScheduleRequest
import com.flux.data.model.toScheduleRequest

/** Called within the transaction that restores the rest of the workspace. */
internal suspend fun FluxDatabase.restoreEventBackup(backup: FluxBackup): List<ScheduleRequest> {
    val payload = backup.calendar
    require((payload == null) || (payload.version == 1)) { "Unsupported calendar backup version" }
    val bridge = CalendarLegacyBridge(this)
    val added = mutableSetOf<String>()
    val canonicalIds = payload?.events?.mapTo(mutableSetOf()) { it.id }.orEmpty()
    val reminders = mutableListOf<ScheduleRequest>()

    backup.events.forEach { event ->
        if (event.id !in canonicalIds && calendarEventDao.find(event.id) == null && !eventDao.exists(event.id)) {
            bridge.saveEvent(event)
            added += event.id
            reminders += event.toScheduleRequest()
        }
    }

    if (payload == null) {
        backup.eventInstances.forEach { instance ->
            if (!eventInstanceDao.exists(instance.eventId, instance.instanceDate)) bridge.saveCompletion(instance)
        }
        return reminders
    }

    // Current backups already contain exact completion records.
    backup.eventInstances.forEach { instance ->
        if (!eventInstanceDao.exists(instance.eventId, instance.instanceDate)) {
            eventInstanceDao.upsertEventInstance(instance)
        }
    }

    val match = mutableSetOf<String>()
    for (row in payload.events) {
        val existing = calendarEventDao.find(row.id)
        val uidOwner = calendarEventDao.findByUid(row.workspaceId, row.uid)
        if (uidOwner != null && uidOwner.id != row.id) continue
        if (existing == null || (row.id in added && existing.workspaceId == row.workspaceId)) {
            require(ICalendarCodec.readSeries(row.calendarData, row.workspaceId).single().event.uid == row.uid) {
                "Calendar backup has inconsistent event identity"
            }
            calendarEventDao.upsert(row)
            calendarEventDao.upsertOverrides(payload.overrides.filter { it.eventId == row.id })
            match += row.id
        } else if (existing.uid == row.uid && existing.workspaceId == row.workspaceId) {
            match += row.id
        }
    }
    payload.completions.filter { it.eventId in match }.forEach { calendarEventDao.complete(it) }
    for (completion in payload.archivedCompletions) {
        val event = calendarEventDao.find(completion.eventId)
        if (event == null || (event.id in match && event.workspaceId == completion.workspaceId)) {
            calendarEventDao.archive(completion)
        }
    }

    return reminders
}
