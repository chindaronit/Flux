package com.flux.ui.screens.events

import com.flux.ui.common.readableWidth
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.vector.ImageVector
import java.time.format.FormatStyle
import com.flux.other.calendar.ICalendarCodec
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Pending
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Pending
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.flux.navigation.FluxNavigator
import com.flux.R
import com.flux.data.model.ImportedCalendarSeries
import com.flux.ui.state.CalendarFormSession
import com.flux.ui.state.EventEditScope
import com.flux.data.model.EventCompletionEntity
import java.time.LocalDate
import com.flux.data.model.RecurrenceRule
import com.flux.data.model.WorkspaceModel
import com.flux.navigation.NavRoutes
import com.flux.other.shared.DataCopyType
import com.flux.ui.common.DataCopyDialog
import com.flux.ui.common.DeleteAlert
import com.flux.ui.common.EventDropdownMenu
import com.flux.ui.events.TaskEvents
import com.flux.ui.events.WorkspaceEvents
import com.flux.ui.state.Settings
import java.time.ZoneId
import java.time.Instant
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventDetails(
    navController: FluxNavigator,
    workspaces: List<WorkspaceModel>,
    workspaceId: String,
    series: ImportedCalendarSeries,
    instanceDate: Long,
    settings: Settings,
    onTaskEvents: (TaskEvents) -> Unit,
    onWorkspaceEvents: (WorkspaceEvents) -> Unit,
    occurrenceKey: String? = null,
    completions: Collection<EventCompletionEntity> = emptyList()
) {
    val event = series.event
    val day = LocalDate.ofEpochDay(instanceDate)
    val zone = ZoneId.systemDefault()
    val occurrences = calendarOccurrences(listOf(series), day, day.plusDays(1), zone)
    val selected = if (occurrenceKey == null) occurrences.occurrences.singleOrNull()
        else occurrences.occurrences.firstOrNull { it.occurrenceKey == occurrenceKey }
    val schedule = remember(series) {
        runCatching { CalendarFormSession.open(series, null, EventEditScope.SERIES, Instant.EPOCH) }.getOrNull()
    }
    val title = selected?.title ?: event.title
    val description = selected?.description ?: schedule?.initial?.description.orEmpty()
    val pendingStatus = selected?.let { EventCompletionEntity(event.id, it.occurrenceKey) !in completions } ?: true
    val context = LocalContext.current
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showDataCopyDialog by remember { mutableStateOf(false) }
    val contentCopiedString = stringResource(R.string.content_copied)
    val contentMovedString = stringResource(R.string.content_moved)

    val recurring = schedule?.initial?.frequency?.isNotBlank() == true ||
        (series.event.calendarData.contains("RDATE", ignoreCase = true))
    if (showDeleteDialog) {
        if (recurring && occurrenceKey != null && selected == null) {
            AlertDialog(
                onDismissRequest = { showDeleteDialog = false },
                title = { Text(stringResource(R.string.event_delete_title)) },
                text = { Text(stringResource(R.string.calendar_occurrences_unavailable)) },
                confirmButton = { TextButton(onClick = { showDeleteDialog = false }) { Text(stringResource(R.string.calendar_close)) } }
            )
        } else if (recurring && selected != null) {
            val canDeleteSingle = remember(series, selected) {
                runCatching { ICalendarCodec.draftOverride(series, selected, false) }.isSuccess
            }
            val choices = buildList {
                if (canDeleteSingle) add(EventEditScope.OCCURRENCE)
                add(EventEditScope.FOLLOWING)
                add(EventEditScope.SERIES)
            }
            EventScopeDialog(
                deleting = true,
                choices = choices,
                onDismiss = { showDeleteDialog = false },
                onConfirm = { choice ->
                    showDeleteDialog = false
                    if (choice == EventEditScope.SERIES) {
                        onTaskEvents(TaskEvents.DeleteTask(event.id, context))
                        navController.popBackStack()
                    } else {
                        try {
                            val document = ICalendarCodec.cancelOccurrence(
                                series, selected, choice == EventEditScope.FOLLOWING, zone)
                            onTaskEvents(TaskEvents.SaveCalendarDocument(context, workspaceId, event.id, document) { error ->
                                if (error == null) navController.popBackStack()
                                else Toast.makeText(context, R.string.event_delete_failed, Toast.LENGTH_LONG).show()
                            })
                        } catch (_: Exception) {
                            Toast.makeText(context, R.string.event_delete_failed, Toast.LENGTH_LONG).show()
                        }
                    }
                }
            )
        } else {
            DeleteAlert({ showDeleteDialog = false }, {
                onTaskEvents(TaskEvents.DeleteTask(event.id, context))
                navController.popBackStack()
                showDeleteDialog = false
            })
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                title = {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton({ navController.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Default.ArrowBack,"Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            val route = NavRoutes.NewEvent.withArgs(workspaceId, event.id, day.atStartOfDay(zone).toInstant().toEpochMilli())
                            val key = selected?.occurrenceKey
                            navController.navigate(if (key == null) route else "$route?occurrenceKey=${android.net.Uri.encode(key)}")
                        },
                        enabled = occurrenceKey == null || selected != null
                    ) {
                        Icon(Icons.Default.Edit, stringResource(R.string.calendar_edit_event))
                    }
                    EventDropdownMenu(
                        { onTaskEvents(TaskEvents.ExportIcsEvents(context, event.id)) },
                        {showDeleteDialog=true},
                        {showDataCopyDialog=true},
                    )
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    selected?.let {
                        onTaskEvents(TaskEvents.ToggleCalendarCompletion(event.id, it.occurrenceKey, instanceDate, pendingStatus))
                    }
                },
                icon = { Icon( if(pendingStatus) Icons.Filled.Verified else Icons.Default.Pending, null) },
                text = { Text(text = stringResource(
                        if (pendingStatus) R.string.mark_completed else R.string.mark_pending
                    ),
                    fontWeight = FontWeight.SemiBold
                ) },
            )
        }
    ) { innerPadding ->
        LazyColumn(
            Modifier
                .fillMaxSize()
                .padding(innerPadding).readableWidth(maxWidth = 1040.dp)
                .padding(16.dp),
            contentPadding = PaddingValues(bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                val form = schedule?.initial
                val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                val clockFormat = DateTimeFormatter.ofPattern(if (settings.data.is24HourFormat) "HH:mm" else "h:mm a")
                val allDay = selected?.allDay ?: form?.allDay ?: false
                val startLocal = selected?.start?.atZone(zone)?.toLocalDateTime() ?: form?.start
                val endLocal = selected?.end?.atZone(zone)?.toLocalDateTime()?.let {
                    if (allDay) it.minusDays(1) else it
                } ?: form?.end
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(6.dp, MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f))
                ) {
                    Column(Modifier.padding(vertical = 8.dp)) {
                        if (description.isNotBlank()) {
                            EventDetailRow(Icons.Default.Description, description,
                                label = stringResource(R.string.Description))
                            EventDetailDivider()
                        }
                        if (startLocal != null) {
                            val firstDate = startLocal.toLocalDate().format(dateFormat)
                            val lastDate = endLocal?.toLocalDate()?.format(dateFormat)
                            val dates = if (lastDate == null || lastDate == firstDate) firstDate else "$firstDate – $lastDate"
                            EventDetailRow(Icons.Default.Today, dates, label = stringResource(R.string.event_details_date_range))
                            EventDetailDivider()
                            val times = if (allDay) stringResource(R.string.calendar_all_day)
                                else if (endLocal == null || endLocal == startLocal) startLocal.format(clockFormat)
                                else "${startLocal.format(clockFormat)} – ${endLocal.format(clockFormat)}"
                            EventDetailRow(Icons.Default.AccessTime, times, label = stringResource(R.string.event_details_time))
                        }
                        if (form != null) {
                            val repeat = eventRepeatSummary(form)
                            val cutoff = when {
                                form.count.isNotBlank() -> stringResource(R.string.event_details_count, form.count)
                                form.until != null -> stringResource(R.string.event_details_until, form.until.format(dateFormat))
                                else -> null
                            }
                            EventDetailDivider()
                            EventDetailRow(Icons.Default.Refresh, repeat, cutoff, stringResource(R.string.event_form_repeat))
                            EventDetailDivider()
                            EventDetailRow(Icons.Default.Public,
                                form.zone.ifBlank { stringResource(R.string.event_form_local_time) }.replace('_', ' '),
                                label = stringResource(R.string.event_form_timezone))
                            if (form.location.isNotBlank()) EventDetailRow(Icons.Default.Place, form.location)
                            if (form.link.isNotBlank()) EventDetailRow(Icons.Default.Link, form.link)
                        }
                    }
                }
            }

            item {
                val alarms = selected?.displayAlarms
                val offsets = if (alarms == null) schedule?.initial?.reminders else alarms.mapNotNull { alarm ->
                    alarm.relative?.takeIf { !alarm.relatedToEnd && alarm.repeat == 0 && it.seconds <= 0 &&
                        it.seconds % 60 == 0L && it.nano == 0 }?.let { -it.toMinutes() }
                }
                val hasOther = if (alarms == null) schedule?.hasOtherAlarms == true else alarms.size > offsets.orEmpty().size
                val reminders = when {
                    offsets == null -> emptyList()
                    offsets.isEmpty() && !hasOther -> emptyList()
                    else -> offsets.map { minutes ->
                        formatReminderOffset(minutes)
                    }.plus(if (hasOther) listOf(stringResource(R.string.event_form_preserved_reminders)) else emptyList())
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(6.dp, MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f))
                ) {
                    EventReminderTimeline(reminders)
                }
            }

            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(6.dp,
                        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f))
                ) {
                    EventDetailRow(
                        if (pendingStatus) Icons.Outlined.Pending else Icons.Filled.Verified,
                        stringResource(if (pendingStatus) R.string.Status_Pending else R.string.Status_Completed)
                    )
                }
            }
        }
    }

    if(showDataCopyDialog){
        DataCopyDialog(
            workspaces.filterNot { it.workspaceId == workspaceId },
            { dataCopyType, selectedWorkspaces ->
                if(selectedWorkspaces.isEmpty()) return@DataCopyDialog
                val move = dataCopyType == DataCopyType.MOVE
                onTaskEvents(TaskEvents.TransferCalendarEvent(
                    context, event.id, selectedWorkspaces.map { it.workspaceId }, move
                ) { success ->
                    if (success) {
                        selectedWorkspaces.filterNot { 3 in it.selectedSpaces }.forEach { workspace ->
                            onWorkspaceEvents(WorkspaceEvents.UpsertSpace(workspace.copy(selectedSpaces = workspace.selectedSpaces + 3)))
                        }
                        if (move) navController.popBackStack()
                        Toast.makeText(context, if (move) contentMovedString else contentCopiedString, Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, R.string.event_form_save_error, Toast.LENGTH_LONG).show()
                    }
                })
            }
        ) { showDataCopyDialog = false }
    }
}

@Composable
fun formatOnce(selectedDateTime: Long): String {
    val fullDate = Instant.ofEpochMilli(selectedDateTime)
        .atZone(ZoneId.systemDefault())
        .toLocalDate()
        .format(DateTimeFormatter.ofPattern("dd MMM yyyy"))
    return stringResource(R.string.recurrence_once, fullDate)
}

@Composable
fun formatCustom(rule: RecurrenceRule.Custom): String {
    return stringResource(R.string.recurrence_every_x_days, rule.everyXDays)
}

@Composable
fun formatMonthly(selectedDateTime: Long): String {
    val dayOfMonth = Instant.ofEpochMilli(selectedDateTime)
        .atZone(ZoneId.systemDefault())
        .dayOfMonth
    return stringResource(R.string.recurrence_monthly_on, dayOfMonth)
}

@Composable
fun formatYearly(selectedDateTime: Long): String {
    val date = Instant.ofEpochMilli(selectedDateTime)
        .atZone(ZoneId.systemDefault())
        .toLocalDate()
        .format(DateTimeFormatter.ofPattern("dd MMM"))
    return stringResource(R.string.recurrence_yearly_on, date)
}

@Composable
fun getNotificationText(offsetMillis: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    val isEnglish = locale.language == "en"

    return when (offsetMillis) {
        0L -> stringResource(R.string.On_Time)
        5 * 60 * 1000L -> stringResource(R.string.five_minutes_before)
        30 * 60 * 1000L -> stringResource(R.string.thirty_minutes_before)
        else -> {
            val totalMinutes = offsetMillis / (60 * 1000)
            val days = totalMinutes / (24 * 60)
            val hours = (totalMinutes % (24 * 60)) / 60
            val minutes = totalMinutes % 60

            buildString {
                if (days > 0) append("$days ${stringResource(R.string.day)}${if (isEnglish && days > 1) "s" else ""} ")
                if (hours > 0) append("$hours ${stringResource(R.string.hour)}${if (isEnglish && hours > 1) "s" else ""} ")
                if (minutes > 0) append("$minutes ${stringResource(R.string.minute)}${if (isEnglish && minutes > 1) "s" else ""} ")
                append(stringResource(R.string.before))
            }.trim()
        }
    }
}

@Composable
fun getTextFieldColors(): TextFieldColors {
    return TextFieldDefaults.colors(
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp),
        focusedContainerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp),
        focusedTextColor = MaterialTheme.colorScheme.primary,
        focusedPlaceholderColor = MaterialTheme.colorScheme.primary
    )
}
@Composable
private fun EventDetailDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    )
}

@Composable
private fun EventDetailRow(
    icon: ImageVector,
    text: String,
    secondary: String? = null,
    label: String? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        ) {
            Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(19.dp),
                    tint = MaterialTheme.colorScheme.primary)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (label != null) Text(label, style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(text, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface)
            if (secondary != null) Text(secondary, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun EventReminderTimeline(reminders: List<String>) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Surface(shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)) {
            Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.NotificationsActive, contentDescription = null,
                    modifier = Modifier.size(19.dp), tint = MaterialTheme.colorScheme.primary)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.event_form_reminders), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (reminders.isEmpty()) {
                Text(stringResource(R.string.event_form_no_reminders),
                    style = MaterialTheme.typography.bodyMedium)
            } else {
                Column(Modifier.fillMaxWidth().heightIn(max = 104.dp).verticalScroll(rememberScrollState())) {
                    reminders.forEachIndexed { index, text ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Spacer(Modifier.width(1.dp).height(5.dp).background(
                                    if (index == 0) Color.Transparent else MaterialTheme.colorScheme.outlineVariant))
                                Box(Modifier.size(6.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                                Spacer(Modifier.width(1.dp).height(9.dp).background(
                                    if (index == reminders.lastIndex) Color.Transparent else MaterialTheme.colorScheme.outlineVariant))
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(text, style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        }
    }
}
