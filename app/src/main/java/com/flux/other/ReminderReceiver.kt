package com.flux.other

import com.flux.other.calendar.CalendarOccurrenceEngine
import com.flux.other.calendar.ImportedEventReminders
import com.flux.other.calendar.getNextOccurrence
import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.flux.MainActivity
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.flux.R
import com.flux.data.model.HabitConfig
import com.flux.data.model.HabitInstanceModel
import com.flux.data.model.isCompleted
import com.flux.data.model.toScheduleRequest
import kotlinx.coroutines.flow.first
import com.flux.data.model.RecurrenceRule
import com.flux.data.model.ReminderType
import com.flux.data.model.ScheduleRequest
import com.flux.data.model.toIntent
import com.flux.other.shared.Constants.Other.ACTION_MARK_DONE
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.Instant

private const val ACTION_SNOOZE = "com.flux.reminders.SNOOZE"
private const val ACTION_DELIVER_SNOOZE = "com.flux.reminders.DELIVER_SNOOZE"
private const val SNOOZE_MILLIS = 10 * 60 * 1000L

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {

        if (intent.action == ImportedEventReminders.ACTION) {
            val result = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    ImportedEventReminders.deliver(context.applicationContext, intent)
                } catch (e: Exception) {
                    android.util.Log.w("CalendarReminder", "Could not deliver reminder", e)
                } finally {
                    result.finish()
                }
            }
            return
        }
        if (intent.action == ACTION_MARK_DONE) {
            MarkDoneHandler.handle(context, intent)
            return
        }

        val request = ScheduleRequest.fromIntent(intent) ?: return

        if (intent.action == ACTION_SNOOZE) {
            snoozeReminder(context, request)
            return
        }

        // An alarm registered by an older build can still fire after the upgrade.
        if (request.itemType == ReminderType.EVENT && intent.action != ACTION_DELIVER_SNOOZE) return

        if (request.itemType == ReminderType.HABIT) {
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val entryPoint = EntryPointAccessors.fromApplication(context, ReceiverEntryPoint::class.java)
                    val repository = entryPoint.habitRepository()
                    val habit = repository.observeScoped(listOf(request.workspaceId), request.itemId).first().singleOrNull()
                        ?: return@launch
                    val currentRequest = habit.toScheduleRequest()
                    val today = LocalDate.now(zone)
                    val instance = repository.getHabitInstance(habit.id, today.toEpochDay())
                    val complete = instance?.isCompleted(habit) == true

                    if (!complete) {
                        if (habit.habitConfig is HabitConfig.Timed) {
                            if (!entryPoint.habitTimerNotifications().startScheduled(habit.id)) {
                                val latest = repository.getHabitInstance(habit.id, today.toEpochDay())
                                if (latest?.isCompleted(habit) != true) {
                                    NotificationDispatcher.notify(context, currentRequest)
                                }
                            }
                        } else {
                            NotificationDispatcher.notify(context, currentRequest)
                        }
                    } else {
                        context.getSystemService(NotificationManager::class.java)
                            .cancel((habit.id + ReminderType.HABIT.name).hashCode())
                    }

                    if (intent.action != ACTION_DELIVER_SNOOZE && habit.recurrence !is RecurrenceRule.Once) {
                        if (complete && habit.habitConfig is HabitConfig.Counted) {
                            scheduleNextCountedReminder(context, currentRequest, habit.habitConfig, today.plusDays(1))
                        } else {
                            scheduleNextReminder(context, currentRequest)
                        }
                    }
                } catch (e: Exception) {
                    android.util.Log.w("HabitReminder", "Could not process habit reminder", e)
                } finally {
                    pending.finish()
                }
            }
            return
        }

        NotificationDispatcher.notify(context, request)
        if (intent.action != ACTION_DELIVER_SNOOZE && request.recurrence !is RecurrenceRule.Once) {
            scheduleNextReminder(context, request)
        }
    }
}

object MarkDoneHandler {
    fun handle(context: Context, intent: Intent) {
        val itemId = intent.getStringExtra("itemId") ?: return
        val itemType = intent.getStringExtra("itemType") ?: return
        val workspaceId = intent.getStringExtra("workspaceId") ?: return
        val markedDone = context.getString(R.string.marked_done)
        val failed = context.getString(R.string.failed)
        val notificationId = (itemId + itemType).hashCode()
        cancelSnooze(context, itemId, itemType)

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val entryPoint = EntryPointAccessors
                    .fromApplication(context, ReceiverEntryPoint::class.java)

                when (itemType) {
                    "EVENT" -> {
                        val date = intent.getLongExtra("eventOccurrenceDate", LocalDate.now().toEpochDay())
                        val occurrence = intent.getStringExtra("eventOccurrenceKey")
                        val repository = entryPoint.eventRepository()
                        if (occurrence != null) repository.setCalendarCompletion(itemId, occurrence, date, true)
                        else {
                            val series = repository.loadCalendarSeries(itemId)
                            if (series != null && series.event.workspaceId == workspaceId) {
                                val zone = ZoneId.systemDefault()
                                val day = LocalDate.ofEpochDay(date)
                                val matches = CalendarOccurrenceEngine.between(
                                    series, day.atStartOfDay(zone).toInstant(),
                                    day.plusDays(1).atStartOfDay(zone).toInstant(), zone,
                                )
                                matches.singleOrNull()?.let {
                                    repository.setCalendarCompletion(itemId, it.occurrenceKey, date, true)
                                }
                            }
                        }
                    }

                    "HABIT" -> {
                        val config = intent.getStringExtra("habitConfig")
                            ?.let { runCatching { Json.decodeFromString<HabitConfig>(it) }.getOrNull() }

                        val repo = entryPoint.habitRepository()

                        if (config is HabitConfig.Counted) {
                            val today = LocalDate.now().toEpochDay()
                            val existing = repo.getHabitInstance(itemId, today)
                            val updated = existing
                                ?.copy(count = existing.count + 1)
                                ?: HabitInstanceModel(habitId = itemId, workspaceId = workspaceId, instanceDate = today, count = 1)
                            repo.upsertHabitInstance(updated)
                        } else { repo.upsertHabitInstance(HabitInstanceModel(itemId, workspaceId)) }
                    }
                }

                withContext(Dispatchers.Main) {
                    Toast.makeText(context, markedDone, Toast.LENGTH_SHORT).show()
                }

            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, failed, Toast.LENGTH_LONG).show()
                }
            }
        }

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.cancel(notificationId)
    }
}

object NotificationDispatcher {

    private const val CHANNEL_ID = "notification_channel"

    fun notify(context: Context, request: ScheduleRequest) {
        ensureChannel(context)

        val isHabit = request.itemType == ReminderType.HABIT
        val isEvent = request.itemType == ReminderType.EVENT

        val doneIntent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_MARK_DONE
            putExtra("itemId", request.itemId)
            putExtra("itemType", request.itemType.name)
            putExtra("workspaceId", request.workspaceId)
            request.eventOccurrenceDate?.let { putExtra("eventOccurrenceDate", it) }
            request.eventOccurrenceKey?.let { putExtra("eventOccurrenceKey", it) }
            request.habitConfig?.let {
                putExtra("habitConfig", Json.encodeToString(it))
            }
        }

        val donePendingIntent = PendingIntent.getBroadcast(
            context,
            getUniqueRequestCode(request.itemType.name, request.itemId),
            doneIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeAction = PendingIntent.getBroadcast(
            context,
            getUniqueRequestCode(request.itemType.name, request.itemId),
            request.toIntent(context).setAction(ACTION_SNOOZE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val contentIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.Builder().scheme("flux").authority("reminder")
                .appendPath(request.itemType.name).appendPath(request.workspaceId)
                .appendPath(request.itemId).build()
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val timed = isHabit && request.habitConfig is HabitConfig.Timed
        val contentPendingIntent = PendingIntent.getActivity(
            context, 0, if (timed) habitDetailsIntent(context, request.workspaceId, request.itemId) else contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setContentIntent(contentPendingIntent)
            .addAction(0, context.getString(R.string.reminder_snooze), snoozeAction)
            .setContentTitle(request.title)
            .setContentText(request.description)
            .setSmallIcon(
                if (isHabit) R.drawable.alarm
                else if(isEvent) R.drawable.event
                else  R.drawable.task
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)

        builder.setOngoing(!timed).setAutoCancel(timed)
        if (!timed && request.itemType != ReminderType.TODO) {
            builder.addAction(
                R.drawable.check_list,
                "Done",
                donePendingIntent
            )
        }

        val notification = builder.build()
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify((request.itemId + request.itemType.name).hashCode(), notification)
    }

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            "Reminders",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            enableVibration(true)
        }

        manager.createNotificationChannel(channel)
    }
}

fun scheduleReminder(context: Context, request: ScheduleRequest, triggerAt: Long) {
    val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (!alarmManager.canScheduleExactAlarms()) {
            requestExactAlarmPermission(context)
            return
        }
    }

    val intent = request.toIntent(context)

    val pendingIntent = PendingIntent.getBroadcast(
        context,
        getUniqueRequestCode(request.itemType.name, request.itemId),
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    alarmManager.setExactAndAllowWhileIdle(
        AlarmManager.RTC_WAKEUP,
        triggerAt,
        pendingIntent
    )
}

private fun snoozeReminder(context: Context, request: ScheduleRequest) {
    val manager = context.getSystemService(AlarmManager::class.java)
    val alarm = PendingIntent.getBroadcast(
        context,
        getUniqueRequestCode(request.itemType.name, request.itemId),
        request.toIntent(context).setAction(ACTION_DELIVER_SNOOZE),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    val trigger = SystemClock.elapsedRealtime() + SNOOZE_MILLIS
    if (canScheduleReminder(context)) {
        try {
            manager.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, trigger, alarm)
        } catch (_: SecurityException) {
            manager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, trigger, alarm)
        }
    } else {
        manager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, trigger, alarm)
    }
    context.getSystemService(NotificationManager::class.java)
        .cancel((request.itemId + request.itemType.name).hashCode())
}

private fun cancelSnooze(context: Context, id: String, type: String) {
    val intent = Intent(context, ReminderReceiver::class.java).setAction(ACTION_DELIVER_SNOOZE)
    val pending = PendingIntent.getBroadcast(
        context,
        getUniqueRequestCode(type, id),
        intent,
        PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
    ) ?: return
    context.getSystemService(AlarmManager::class.java).cancel(pending)
    pending.cancel()
}

private val zone: ZoneId get() = ZoneId.systemDefault()

fun scheduleNextReminder(
    context: Context,
    request: ScheduleRequest
) {
    when (val config = request.habitConfig) {
        is HabitConfig.Counted -> { scheduleNextCountedReminder(context, request, config) }
        else -> { scheduleStandardReminder(context, request) }
    }
}

private fun scheduleStandardReminder(
    context: Context,
    request: ScheduleRequest
) {
    val now = System.currentTimeMillis()
    val leadTime = request.notificationOffset
    val occurrence = getNextOccurrence(request.recurrence, request.startDateTime, now + leadTime)
        ?: return
    val triggerAt = occurrence - leadTime
    if (triggerAt <= now) return

    if (request.endDateTime != -1L && triggerAt > request.endDateTime) return
    val scheduled = if (request.itemType == ReminderType.EVENT) {
        request.copy(eventOccurrenceDate = Instant.ofEpochMilli(occurrence).atZone(zone).toLocalDate().toEpochDay())
    } else request
    scheduleReminder(context, scheduled, triggerAt)
}

private fun scheduleNextCountedReminder(
    context: Context,
    request: ScheduleRequest,
    config: HabitConfig.Counted,
    earliestDate: LocalDate = LocalDate.now(zone)
) {
    val now = ZonedDateTime.now(zone)
    val nextTrigger = calculateNextCountedTrigger(now, request, config, earliestDate) ?: run { return }

    if (request.endDateTime != -1L) {
        val endDate = Instant.ofEpochMilli(request.endDateTime).atZone(zone).toLocalDate()
        val finalAllowed = ZonedDateTime.of(endDate, millisToLocalTime(config.activeEndTime), zone)

        if (nextTrigger.isAfter(finalAllowed)) { return }
    }

    scheduleReminder(context, request, nextTrigger.toInstant().toEpochMilli())
}

private fun calculateNextCountedTrigger(
    now: ZonedDateTime,
    request: ScheduleRequest,
    config: HabitConfig.Counted,
    earliestDate: LocalDate
): ZonedDateTime? {
    val recurrence = request.recurrence as? RecurrenceRule.Weekly ?: run { return null }

    var currentDate = maxOf(now.toLocalDate(), earliestDate)

    repeat(14) {
        // Monday=0 ... Sunday=6
        val currentDayOfWeek = currentDate.dayOfWeek.value - 1
        val isValidDay = currentDayOfWeek in recurrence.daysOfWeek

        if (isValidDay) {
            val startTime = millisToLocalTime(config.activeStartTime)
            val endTime = millisToLocalTime(config.activeEndTime)

            val windowStart = ZonedDateTime.of(currentDate, startTime, zone)
            val windowEnd = ZonedDateTime.of(currentDate, endTime, zone)

            when {
                now.isBefore(windowStart) || now.isEqual(windowStart) -> { return windowStart }
                now.isBefore(windowEnd) -> {
                    val elapsedMillis = Duration.between(windowStart, now).toMillis()
                    val intervalsPassed = elapsedMillis / config.intervalMillis + 1
                    val nextSlot = windowStart.plus(Duration.ofMillis(intervalsPassed * config.intervalMillis))
                    if (nextSlot.isBefore(windowEnd) || nextSlot.isEqual(windowEnd)) {
                        return nextSlot
                    }
                }
            }
        }

        currentDate = currentDate.plusDays(1)
    }

    return null
}

private fun millisToLocalTime(millis: Long): LocalTime {
    return Instant.ofEpochMilli(millis).atZone(zone).toLocalTime()
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
fun createNotificationChannel(context: Context) {
    if (!isNotificationPermissionGranted(context)) {
        requestNotificationPermission(context as Activity)
    }

    val importance = NotificationManager.IMPORTANCE_HIGH
    val channel = NotificationChannel("notification_channel", "Reminders", importance)
    channel.enableVibration(true)
    channel.lockscreenVisibility = Notification.VISIBILITY_PUBLIC

    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    manager.createNotificationChannel(channel)
}

@RequiresApi(Build.VERSION_CODES.S)
fun requestExactAlarmPermission(context: Context) {
    val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
        data = "package:${context.packageName}".toUri()
        flags = Intent.FLAG_ACTIVITY_NEW_TASK
    }

    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        e.printStackTrace()
        Toast.makeText(context, context.getString(R.string.Error_Alarm_Permission_Settings), Toast.LENGTH_LONG)
            .show()
    }
}

fun canScheduleReminder(context: Context): Boolean {
    val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        alarmManager.canScheduleExactAlarms()
    } else {
        true
    }
}

fun cancelReminder(
    context: Context,
    request: ScheduleRequest
) {
    try {
        cancelSnooze(context, request.itemId, request.itemType.name)
        if (request.itemType == ReminderType.EVENT) ImportedEventReminders.cancel(context, request.itemId)
        val intent = request.toIntent(context)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            getUniqueRequestCode(request.itemType.name, request.itemId),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(pendingIntent)
    } catch (e: SecurityException) {
        e.printStackTrace()
        Toast.makeText(context, context.getString(R.string.Error_Cancel_Alarm_Failed), Toast.LENGTH_LONG).show()
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
fun isNotificationPermissionGranted(context: Context): Boolean {
    return ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS
    ) == PackageManager.PERMISSION_GRANTED
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
fun requestNotificationPermission(activity: Activity, requestCode: Int = 1001) {
    ActivityCompat.requestPermissions(
        activity,
        arrayOf(Manifest.permission.POST_NOTIFICATIONS),
        requestCode
    )
}

fun openAppNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }
    context.startActivity(intent)
}

fun getUniqueRequestCode(type: String, uuid: String): Int {
    return (type + uuid).hashCode()
}