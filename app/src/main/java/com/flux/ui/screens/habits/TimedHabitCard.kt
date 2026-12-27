package com.flux.ui.screens.habits

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.content.pm.PackageManager
import androidx.compose.runtime.saveable.rememberSaveable
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import android.provider.Settings
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAlarm
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.flux.R
import com.flux.data.model.HabitConfig
import com.flux.data.model.HabitInstanceModel
import com.flux.data.model.HabitModel
import com.flux.data.repository.HabitTimerRepository
import com.flux.data.repository.HabitTimerRepository.Action
import com.flux.ui.viewModel.HabitViewModel
import kotlinx.coroutines.delay
import java.time.LocalDate

@Composable
internal fun TimedHabitCard(
    habit: HabitModel,
    instance: HabitInstanceModel?,
    canStart: Boolean,
    viewModel: HabitViewModel
) {
    val config = habit.habitConfig as HabitConfig.Timed
    val observedSession by viewModel.timerSession.collectAsStateWithLifecycle(initialValue = null)
    val active = observedSession
    val session = active?.takeIf { it.habitId == habit.id }
    val running = session?.startedElapsedMillis != null
    val context = LocalContext.current
    var showManual by remember { mutableStateOf(false) }
    var showAddTime by remember { mutableStateOf(false) }
    var alertsEnabled by remember { mutableStateOf(viewModel.timerNotificationsEnabled()) }
    var requestedPermission by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        alertsEnabled = viewModel.timerNotificationsEnabled()
        viewModel.refreshTimerNotification()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        alertsEnabled = viewModel.timerNotificationsEnabled()
        viewModel.refreshTimerNotification()
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val elapsed by produceState(0L, session, lifecycle) {
        value = session?.elapsedAt(SystemClock.elapsedRealtime()) ?: 0L
        if (session?.startedElapsedMillis != null) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    value = session.elapsedAt(SystemClock.elapsedRealtime())
                    delay(250L)
                }
            }
        }
    }
    val logged = instance?.timeSpent ?: 0L
    val goal = config.durationMillis.coerceAtLeast(60_000L)
    val extra = instance?.extraTimerMillis?.coerceAtLeast(0L) ?: 0L
    val budget = (goal + extra.coerceAtMost(Long.MAX_VALUE - goal)).coerceAtMost(HabitTimerRepository.MAX_DAILY_TIME)
    val nextTarget = (budget - logged.coerceAtLeast(0L)).coerceAtLeast(0L)
    val remaining = ((session?.targetMillis ?: nextTarget) - elapsed).coerceAtLeast(0L)
    val reached = remaining <= 0L
    val timerText = elapsedLabel(remaining)
    val sessionToday = session?.instanceDate == LocalDate.now().toEpochDay()
    val ringProgress = if (reached) 1f else (remaining.toDouble() / goal).toFloat().coerceIn(0f, 1f)
    val goalLabel = formatDuration(goal)
    val dialCaption = when {
        session != null && !running -> stringResource(R.string.habit_timer_paused)
        reached -> stringResource(R.string.habit_timer_goal_reached)
        else -> null
    }
    val playAction = stringResource(when {
        session != null -> R.string.habit_timer_resume
        active != null -> R.string.habit_timer_open_active
        else -> R.string.habit_timer_start
    })

    Card(
        onClick = {},
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp))
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                stringResource(R.string.habit_timer_title),
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.primary
            )
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val sideBySide = maxWidth >= 280.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
                val dialSize = if (sideBySide) minOf(152.dp, maxWidth - 161.dp) else minOf(maxWidth, 152.dp)
                val actions: @Composable (Modifier) -> Unit = { modifier ->
                    TimerControlPanel(
                        modifier = modifier,
                        playAction = playAction,
                        canPlay = session != null || active != null || (canStart && nextTarget > 0L),
                        showPlay = active != null || nextTarget > 0L,
                        canStop = session != null,
                        canLog = canStart && active == null,
                        canAddTime = canStart && (active == null || session != null),
                        hasSession = session != null,
                        goal = goalLabel,
                        today = elapsedLabel(logged, roundUp = false),
                        onPause = session?.takeIf { it.startedElapsedMillis != null }?.let { runningSession ->
                            { viewModel.updateTimer(runningSession, Action.PAUSE) }
                        },
                        onPlay = {
                            when {
                                session != null -> viewModel.updateTimer(session, Action.RESUME)
                                active != null -> viewModel.openActiveTimer(active)
                                else -> viewModel.startTimer(habit.id)
                            }
                        },
                        onStop = { session?.let { viewModel.updateTimer(it, Action.STOP) } },
                        onAddTime = { showAddTime = true },
                        onLog = { showManual = true }
                    )
                }
                if (sideBySide) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TimerDial(timerText, dialCaption, ringProgress, dialSize)
                        actions(Modifier.weight(1f))
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        TimerDial(timerText, dialCaption, ringProgress, dialSize)
                        actions(Modifier.fillMaxWidth())
                    }
                }
            }
            if (session != null && !sessionToday) {
                Text(
                    stringResource(
                        R.string.habit_timer_session_date,
                        LocalDate.ofEpochDay(session.instanceDate).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            if (!alertsEnabled) {
                Text(stringResource(R.string.habit_timer_notifications_off), style = MaterialTheme.typography.bodySmall)
                TextButton({
                    if (Build.VERSION.SDK_INT >= 33 &&
                        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                        !requestedPermission
                    ) {
                        requestedPermission = true
                        permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                    }
                }) {
                    Text(stringResource(R.string.habit_timer_notification_settings))
                }
            }
        }
    }
    if (showAddTime) {
        TimerDialog(60_000L, { showAddTime = false }) {
            viewModel.addTimerTime(habit.id, session?.instanceDate ?: LocalDate.now().toEpochDay(), it)
        }
    }
    if (showManual) {
        TimerDialog(60_000L, { showManual = false }) {
            viewModel.logHabitTime(habit.id, session?.instanceDate ?: LocalDate.now().toEpochDay(), it)
        }
    }
}

@Composable
private fun TimerDial(time: String, caption: String?, progress: Float, diameter: Dp) {
    val colors = MaterialTheme.colorScheme
    val compact = diameter < 140.dp
    Box(Modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val stroke = (if (compact) 7.dp else 9.dp).toPx()
            val topLeft = Offset(stroke / 2f, stroke / 2f)
            val diameter = Size(size.width - stroke, size.height - stroke)
            val line = Stroke(stroke, cap = StrokeCap.Round)
            drawArc(colors.secondaryContainer, -90f, 360f, false, topLeft, diameter, style = line)
            if (progress > 0f) {
                rotate(-90f) {
                    drawArc(
                        brush = Brush.sweepGradient(listOf(colors.primary, colors.tertiary, colors.primary)),
                        startAngle = 0f,
                        sweepAngle = progress * 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = diameter,
                        style = line
                    )
                }
            }
        }
        Column(
            modifier = Modifier.padding(horizontal = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 6.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = colors.secondaryContainer,
                contentColor = colors.onSecondaryContainer
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Default.Eco, contentDescription = null, modifier = Modifier.size(14.dp))
                    Text(stringResource(R.string.habit_timer_focus), style = MaterialTheme.typography.labelMedium)
                }
            }
            Text(
                time,
                style = when {
                    time.length > 7 || compact -> MaterialTheme.typography.titleMedium
                    else -> MaterialTheme.typography.headlineSmall
                },
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
            if (caption != null) {
                Text(
                    caption,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun TimerControlPanel(
    modifier: Modifier,
    playAction: String,
    canPlay: Boolean,
    showPlay: Boolean,
    canStop: Boolean,
    canLog: Boolean,
    canAddTime: Boolean,
    hasSession: Boolean,
    goal: String,
    today: String,
    onPause: (() -> Unit)?,
    onPlay: () -> Unit,
    onStop: () -> Unit,
    onAddTime: () -> Unit,
    onLog: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    val colors = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .clip(shape)
                .border(1.dp, colors.outlineVariant, shape),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onPause != null) {
                IconButton(onPause, Modifier.weight(1f).height(44.dp)) {
                    Icon(Icons.Default.Pause, stringResource(R.string.habit_timer_pause))
                }
            } else if (showPlay) {
                IconButton(onPlay, Modifier.weight(1f).height(44.dp), enabled = canPlay) {
                    Icon(Icons.Default.PlayArrow, playAction)
                }
            }
            if (onPause != null || showPlay) {
                VerticalDivider(Modifier.height(28.dp), color = colors.outlineVariant)
            }
            if (hasSession) {
                IconButton(onStop, Modifier.weight(1f).height(44.dp), enabled = canStop) {
                    Icon(Icons.Default.Stop, stringResource(R.string.habit_timer_stop))
                }
                VerticalDivider(Modifier.height(28.dp), color = colors.outlineVariant)
            }
            IconButton(onAddTime, Modifier.weight(1f).height(44.dp), enabled = canAddTime) {
                Icon(Icons.Default.AddAlarm, stringResource(R.string.habit_timer_add_time))
            }
            if (!hasSession) {
                VerticalDivider(Modifier.height(28.dp), color = colors.outlineVariant)
                IconButton(onLog, Modifier.weight(1f).height(44.dp), enabled = canLog) {
                    Icon(Icons.Default.EditNote, stringResource(R.string.log_time))
                }
            }
        }
        TimerMetric(Icons.Default.TrackChanges, stringResource(R.string.goal), goal)
        TimerMetric(Icons.Default.BarChart, stringResource(R.string.Today), today)
    }
}

@Composable
private fun TimerMetric(icon: ImageVector, label: String, value: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
            val compact = maxWidth < 150.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            if (compact) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                    Text(value, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                    Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}

private fun elapsedLabel(millis: Long, roundUp: Boolean = true): String {
    val seconds = millis.coerceAtLeast(0L) / 1000
    return DateUtils.formatElapsedTime(seconds + if (roundUp && millis % 1000 > 0) 1 else 0)
}
