package com.flux.other.calendar

import com.flux.other.NotificationDispatcher
import com.flux.data.model.ImportedCalendarSeries

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.flux.data.model.RecurrenceRule
import com.flux.data.model.ReminderType
import com.flux.data.model.ScheduleRequest
import com.flux.other.ReceiverEntryPoint
import com.flux.other.ReminderReceiver
import com.flux.other.canScheduleReminder
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CancellationException
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** Uses a distinct pending intent, independent of legacy recurrence and snoozes. */
internal object ImportedEventReminders {
    const val ACTION = "com.flux.reminders.IMPORTED_EVENT"
    private const val TRIGGER = "calendarTrigger"
    private val horizons = listOf(Duration.ofHours(1), Duration.ofDays(1), Duration.ofDays(7), Duration.ofDays(35))

    suspend fun reconcile(context: Context) {
        repo(context).loadCalendarSeriesForReminders().forEach { schedule(context, it) }
    }

    fun schedule(context: Context, series: ImportedCalendarSeries) {
        val documents = listOf(series.event.calendarData) + series.overrides.map { it.calendarData }
        if (documents.none { it.contains("ACTION:DISPLAY", ignoreCase = true) }) {
            cancel(context, series.event.id)
            return
        }
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val candidate = try {
            horizons.firstNotNullOfOrNull { horizon ->
                CalendarDisplayAlarmEngine.next(series, now, now + horizon, zone)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w("CalendarReminder", "Could not expand a display alarm", e)
            return
        }
        val time = candidate?.trigger ?: now.plus(Duration.ofDays(30))
        val dispatch = intent(context, series.event.id)
        candidate?.let { dispatch.putExtra(TRIGGER, it.trigger.toEpochMilli()) }
        val pending = PendingIntent.getBroadcast(context, 0, dispatch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if ((candidate != null) && canScheduleReminder(context)) {
            try {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time.toEpochMilli(), pending)
                return
            } catch (_: SecurityException) {
                // Access can be revoked between the permission check and scheduling.
            }
        }
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time.toEpochMilli(), pending)
    }

    suspend fun deliver(context: Context, intent: Intent) {
        val id = intent.data?.lastPathSegment ?: return
        val series = repo(context).loadCalendarSeries(id) ?: return
        try {
            val trigger = intent.getLongExtra(TRIGGER, Long.MIN_VALUE)
            if (trigger == Long.MIN_VALUE) return
            val scheduled = Instant.ofEpochMilli(trigger)
            val zone = ZoneId.systemDefault()
            val current = CalendarDisplayAlarmEngine.next(
                series, scheduled.minusMillis(1), scheduled.plusMillis(1), zone
            ) ?: return
            if (current.trigger.toEpochMilli() != trigger || current.trigger > Instant.now()) return
            NotificationDispatcher.notify(context, ScheduleRequest(
                itemId = id,
                itemType = ReminderType.EVENT,
                title = current.title,
                description = current.description,
                recurrence = RecurrenceRule.NONE,
                startDateTime = current.occurrenceStart.toEpochMilli(),
                endDateTime = -1L,
                notificationOffset = 0L,
                workspaceId = series.event.workspaceId,
                eventOccurrenceDate = current.occurrenceStart.atZone(zone).toLocalDate().toEpochDay(),
                eventOccurrenceKey = current.occurrenceKey
            ))
        } finally {
            schedule(context, series)
        }
    }

    fun cancel(context: Context, id: String) {
        val pending = PendingIntent.getBroadcast(context, 0, intent(context, id),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE) ?: return
        (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending)
        pending.cancel()
    }

    private fun intent(context: Context, id: String): Intent =
        Intent(context, ReminderReceiver::class.java).setAction(ACTION)
            .setData(Uri.Builder().scheme("flux").authority("calendar-reminder").appendPath(id).build())

    private fun repo(context: Context) =
        EntryPointAccessors.fromApplication(context, ReceiverEntryPoint::class.java).eventRepository()
}
