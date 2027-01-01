package com.flux.data.model


import java.time.temporal.Temporal
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable
import java.time.Instant

@Serializable
@Entity(indices = [Index(value = ["workspaceId", "uid"], unique = true)])
data class CalendarEventEntity(
    @PrimaryKey val id: String,
    val workspaceId: String,
    val uid: String,
    val title: String,
    // VCALENDAR containing the master VEVENT and its timezone definitions.
    val calendarData: String,
    @ColumnInfo(defaultValue = "0") val isImported: Boolean = false,
)

@Serializable
@Entity(
    primaryKeys = ["eventId", "recurrenceId"],
    foreignKeys = [
        ForeignKey(
            entity = CalendarEventEntity::class,
            parentColumns = ["id"],
            childColumns = ["eventId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class CalendarEventOverrideEntity(
    val eventId: String,
    val recurrenceId: String,
    val calendarData: String
)

@Serializable
@Entity(
    primaryKeys = ["eventId", "occurrenceKey"],
    foreignKeys = [
        ForeignKey(
            entity = CalendarEventEntity::class,
            parentColumns = ["id"],
            childColumns = ["eventId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class EventCompletionEntity(val eventId: String, val occurrenceKey: String)

@Serializable
@Entity(primaryKeys = ["eventId", "instanceDate"], indices = [Index("workspaceId")])
data class LegacyEventCompletionEntity(
    val eventId: String,
    val workspaceId: String,
    val instanceDate: Long
)

data class CalendarOccurrence(
    val eventId: String,
    val occurrenceKey: String,
    val title: String,
    val description: String,
    val start: Instant,
    val end: Instant,
    val allDay: Boolean,
    val displayAlarms: List<CalendarDisplayAlarm> = emptyList(),
    val originalStart: Temporal? = null,
    val actualStart: Temporal? = null,
    val actualEnd: Temporal? = null,
    val effectiveComponent: String? = null
)
