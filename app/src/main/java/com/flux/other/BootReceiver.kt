package com.flux.other

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.flux.other.calendar.ImportedEventReminders
import com.flux.data.model.RecurrenceRule
import com.flux.data.model.ScheduleRequest
import com.flux.data.model.isLive
import com.flux.data.model.toScheduleRequest
import com.flux.data.repository.EventRepository
import com.flux.data.repository.HabitRepository
import com.flux.data.repository.TodoRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private val reconciliationActions = setOf(
    Intent.ACTION_BOOT_COMPLETED,
    Intent.ACTION_MY_PACKAGE_REPLACED,
    Intent.ACTION_TIME_CHANGED,
    Intent.ACTION_TIMEZONE_CHANGED,
    android.app.AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
)

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {

        if (intent.action !in reconciliationActions) return

        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                EntryPointAccessors.fromApplication(context, ReceiverEntryPoint::class.java)
                    .habitTimerNotifications().refresh()
                val reminders = getStoredReminders(context)

                reminders.forEach { request ->
                    scheduleNextReminder(context, request)
                }
                ImportedEventReminders.reconcile(context)

            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                pendingResult.finish()
            }
        }
    }

    // ---------------------- LOAD + CONVERT ----------------------

    private suspend fun getStoredReminders(context: Context): List<ScheduleRequest> {

        val entryPoint = EntryPointAccessors.fromApplication(
            context,
            ReceiverEntryPoint::class.java
        )

        val habitRepo = entryPoint.habitRepository()
        val todoRepo = entryPoint.todoRepository()

        val habits = habitRepo.loadAllHabits().filter { it.isLive() }.map { it.toScheduleRequest() }
        val todos =  todoRepo.loadAllLists().filter { it.recurrence is RecurrenceRule.Weekly }.map { it.toScheduleRequest() }

        return habits + todos
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface ReceiverEntryPoint {
    fun habitTimerNotifications(): HabitTimerNotifications
    fun habitRepository(): HabitRepository
    fun eventRepository(): EventRepository
    fun todoRepository(): TodoRepository
}
