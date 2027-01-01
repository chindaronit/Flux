package com.flux.other

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.text.format.DateUtils
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import com.flux.MainActivity
import com.flux.R
import com.flux.data.model.HabitModel
import com.flux.data.model.HabitTimerSession
import com.flux.data.repository.HabitTimerRepository
import com.flux.data.repository.HabitTimerRepository.Action
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class HabitTimerNotifications @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: HabitTimerRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshes = MutableStateFlow(0L)
    private val notificationLock = Mutex()
    private val manager get() = context.getSystemService(NotificationManager::class.java)
    private val alarms get() = context.getSystemService(AlarmManager::class.java)
    private val bootCount get() = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    val session = repository.observe()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeNotifications() {
        scope.launch {
            repository.restore(bootCount)
            session.flatMapLatest<HabitTimerSession?, Pair<HabitTimerSession, HabitModel>?> { active ->
                if (active == null) flowOf(null)
                else repository.observeHabit(active.habitId).combine(refreshes) { habit, _ ->
                    habit?.let { active to it }
                }
            }.collect { reconcile() }
        }
    }

    fun refresh() { refreshes.update { it + 1 } }

    fun notificationsEnabled(): Boolean =
        manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    suspend fun start(habitId: String) {
        repository.start(habitId, SystemClock.elapsedRealtime(), bootCount)
        reconcile()
    }

    suspend fun startScheduled(habitId: String): Boolean {
        val started = repository.start(habitId, SystemClock.elapsedRealtime(), bootCount, scheduled = true)
        reconcile()
        return started
    }

    suspend fun addTime(habitId: String, date: Long, millis: Long) {
        repository.addTimerTime(habitId, date, millis, SystemClock.elapsedRealtime(), bootCount)
        reconcile()
    }

    suspend fun update(id: String, revision: Long, action: Action) {
        repository.update(id, revision, action, SystemClock.elapsedRealtime(), bootCount)
        reconcile()
    }

    private suspend fun reconcile() = notificationLock.withLock {
        val active = repository.restore(bootCount)
        if (active != null && active.startedElapsedMillis != null &&
            active.elapsedAt(SystemClock.elapsedRealtime()) >= active.targetMillis
        ) {
            repository.update(active.sessionId, active.revision, Action.CHECKPOINT, SystemClock.elapsedRealtime(), bootCount)
            alarms.cancel(alarmIntent())
            manager.cancel(TAG, ID)
            return@withLock
        }
        val habit = active?.let { repository.observeHabit(it.habitId).first() }
        if (active == null || habit == null) {
            alarms.cancel(alarmIntent())
            manager.cancel(TAG, ID)
        } else {
            publish(active, habit)
        }
    }

    private fun publish(session: HabitTimerSession, habit: HabitModel) {
        val now = SystemClock.elapsedRealtime()
        val elapsed = session.elapsedAt(now)
        val remaining = session.targetMillis - elapsed
        val running = session.startedElapsedMillis != null
        val alarm = alarmIntent(session)
        alarms.cancel(alarm)
        val countdown = running && remaining > 0L && scheduleGoal(now + remaining, alarm)

        manager.createNotificationChannel(NotificationChannel(
            CHANNEL, context.getString(R.string.habit_timer_title), NotificationManager.IMPORTANCE_LOW
        ))
        if (!notificationsEnabled()) {
            manager.cancel(TAG, ID)
            return
        }

        val subtitle = when {
            !running -> context.getString(R.string.habit_timer_paused_time, DateUtils.formatElapsedTime(elapsed / 1000))
            remaining <= 0L -> context.getString(R.string.habit_timer_goal_reached)
            countdown -> context.getString(R.string.habit_timer_remaining)
            else -> context.getString(R.string.habit_timer_target, DateUtils.formatElapsedTime(session.targetMillis / 1000))
        }
        val content = PendingIntent.getActivity(context, 0, habitDetailsIntent(context, habit.workspaceId, habit.id), FLAGS)
        val timerView = RemoteViews(context.packageName, R.layout.notification_habit_timer).apply {
            setTextViewText(R.id.habit_timer_notification_title, habit.title)
            setTextViewText(R.id.habit_timer_notification_subtitle, subtitle)
            setViewVisibility(R.id.habit_timer_notification_clock, if (running) View.VISIBLE else View.GONE)
            setChronometerCountDown(R.id.habit_timer_notification_clock, countdown)
            val base = if (countdown) now + remaining else now - elapsed
            setChronometer(R.id.habit_timer_notification_clock, base, null, running)
        }
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.alarm)
            .setContentTitle(habit.title)
            .setContentText(subtitle)
            .setContentIntent(content)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setOngoing(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setShowWhen(false)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(timerView)
            .setCustomBigContentView(timerView)
            .addAction(0, context.getString(if (running) R.string.habit_timer_pause else R.string.habit_timer_resume),
                actionIntent(session, if (running) Action.PAUSE else Action.RESUME))
            .addAction(0, context.getString(R.string.habit_timer_stop), actionIntent(session, Action.STOP))
            .build()
        manager.notify(TAG, ID, notification)
        manager.cancel((habit.id + "HABIT").hashCode())
    }

    private fun scheduleGoal(deadline: Long, alarm: PendingIntent): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, deadline, alarm)
                return true
            } catch (_: SecurityException) {
                // The exact alarm permission may have been revoked since the check.
            }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, deadline, alarm)
        return false
    }

    private fun actionIntent(session: HabitTimerSession, action: Action) = PendingIntent.getBroadcast(
        context, 0, Intent(context, HabitTimerReceiver::class.java)
            .setAction(action.name)
            .setData(Uri.Builder().scheme("flux").authority("habit-timer")
                .appendPath(session.sessionId).appendPath(session.revision.toString()).build())
            .putExtra(EXTRA_ID, session.sessionId).putExtra(EXTRA_REVISION, session.revision),
        FLAGS
    )

    private fun alarmIntent(session: HabitTimerSession? = null) = PendingIntent.getBroadcast(
        context, 0, Intent(context, HabitTimerReceiver::class.java)
            .setAction(Action.CHECKPOINT.name)
            .putExtra(EXTRA_ID, session?.sessionId).putExtra(EXTRA_REVISION, session?.revision ?: -1L),
        if (session == null) PendingIntent.FLAG_IMMUTABLE else FLAGS
    )

    companion object {
        private const val CHANNEL = "habit_timer"
        private const val TAG = "habit_timer"
        private const val ID = 1
        private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        internal const val EXTRA_ID = "session_id"
        internal const val EXTRA_REVISION = "session_revision"
    }
}

@AndroidEntryPoint
class HabitTimerReceiver : BroadcastReceiver() {
    @Inject lateinit var timer: HabitTimerNotifications

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(HabitTimerNotifications.EXTRA_ID) ?: return
        val revision = intent.getLongExtra(HabitTimerNotifications.EXTRA_REVISION, -1L)
        val action = Action.entries.firstOrNull { it.name == intent.action } ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                timer.update(id, revision, action)
            } finally {
                pending.finish()
            }
        }
    }
}

internal fun habitDetailsIntent(context: Context, workspaceId: String, habitId: String) =
    Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_VIEW
        data = Uri.Builder().scheme("flux").authority("reminder")
            .appendPath("HABIT_TIMER").appendPath(workspaceId).appendPath(habitId).build()
        flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
    }
