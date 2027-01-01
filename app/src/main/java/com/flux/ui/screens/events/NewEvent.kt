package com.flux.ui.screens.events

import com.flux.ui.common.readableWidth
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.text.BasicTextField
import java.time.DayOfWeek
import java.time.Duration
import java.time.format.TextStyle as DateTextStyle
import com.flux.navigation.Loader
import com.flux.other.calendar.ICalendarCodec
import com.flux.navigation.NavigationExitHandler
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.flux.navigation.FluxNavigator
import com.flux.R
import com.flux.ui.state.CalendarFormValidationException
import com.flux.ui.state.CalendarEventForm
import com.flux.ui.state.CalendarFormSession
import com.flux.data.model.CalendarOccurrence
import com.flux.ui.state.EventEditScope
import com.flux.data.model.ImportedCalendarSeries
import com.flux.ui.state.MonthlyPattern
import com.flux.ui.common.DatePickerModal
import com.flux.ui.common.DiscardChangesDialog
import com.flux.ui.common.TimePicker
import com.flux.ui.events.TaskEvents
import com.flux.ui.state.Settings
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun NewEvent(
    navController: FluxNavigator,
    workspaceId: String,
    startMillis: Long,
    settings: Settings,
    onTaskEvents: (TaskEvents) -> Unit,
    series: ImportedCalendarSeries? = null,
    occurrenceKey: String? = null,
    occurrenceDateMillis: Long = startMillis
) {
    val zone = ZoneId.systemDefault()
    val day = Instant.ofEpochMilli(occurrenceDateMillis).atZone(zone).toLocalDate()
    val occurrence = if (series != null && occurrenceKey != null) {
        calendarOccurrences(listOf(series), day, day.plusDays(1), zone).occurrences
            .firstOrNull { it.occurrenceKey == occurrenceKey }
    } else null
    EventEditor(workspaceId, series, occurrence, Instant.ofEpochMilli(startMillis),
        settings.data.is24HourFormat, onTaskEvents, waitingForOccurrence = occurrenceKey != null && occurrence == null) {
        navController.popBackStack()
    }
}

@Composable
private fun EventEditor(
    workspaceId: String,
    series: ImportedCalendarSeries?,
    occurrence: CalendarOccurrence?,
    start: Instant,
    is24Hour: Boolean,
    onEvent: (TaskEvents) -> Unit,
    waitingForOccurrence: Boolean,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var scope by remember { mutableStateOf(EventEditScope.SERIES) }
    val opened = remember(series, occurrence, scope, start) {
        runCatching { CalendarFormSession.open(series, occurrence, scope, start) }
    }
    val session = opened.getOrNull()
    val canChooseScope = remember(series, occurrence) {
        runCatching { CalendarFormSession.open(series, occurrence, EventEditScope.SERIES, start).canChooseScope }
            .getOrDefault(false)
    }
    var form by remember(session) { mutableStateOf(session?.initial) }
    var error by remember(session) { mutableStateOf<Int?>(null) }
    var validation by remember(session) { mutableStateOf<Int?>(null) }
    var saving by remember { mutableStateOf(false) }
    var datePicker by remember { mutableStateOf<String?>(null) }
    var timePicker by remember { mutableStateOf<String?>(null) }
    var pickingZone by remember { mutableStateOf(false) }
    var showNotificationPicker by remember { mutableStateOf(false) }
    val device = ZoneId.systemDefault()
    val value = form
    if (value != null) {
        datePicker?.let { target ->
            val date = when (target) {
                "end" -> value.end.toLocalDate()
                "repeat" -> value.until ?: value.start.toLocalDate()
                else -> value.start.toLocalDate()
            }
            DatePickerModal(date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), { millis ->
                if (millis != null) {
                    val picked = Instant.ofEpochMilli(millis).atOffset(ZoneOffset.UTC).toLocalDate()
                    form = when (target) {
                        "end" -> value.copy(end = LocalDateTime.of(picked, value.end.toLocalTime()), noEndTime = false)
                        "repeat" -> value.copy(until = picked, count = "")
                        else -> {
                            val newStart = LocalDateTime.of(picked, value.start.toLocalTime())
                            value.copy(start = newStart, end = if (value.end < newStart) newStart.plusHours(1) else value.end)
                        }
                    }
                }
            }, { datePicker = null })
        }
        timePicker?.let { target ->
            val date = if (target == "end") value.end else value.start
            TimePicker(date.atZone(device).toInstant().toEpochMilli(), is24Hour, { millis ->
                val changed = date.with(Instant.ofEpochMilli(millis).atZone(device).toLocalTime())
                form = if (target == "end") value.copy(end = changed, noEndTime = false)
                else value.copy(start = changed, end = if (value.end < changed) changed.plusHours(1) else value.end)
            }, { timePicker = null })
        }
        if (showNotificationPicker) {
            EventReminderPicker({ showNotificationPicker = false }) { minutes ->
                form = value.copy(reminders = (value.reminders + minutes).distinct().sorted())
                showNotificationPicker = false
            }
        }
        if (pickingZone) {
            val eventZone = runCatching { ZoneId.of(value.zone) }.getOrDefault(device)
            EventTimeZoneSheet(value.zone, value.start.atZone(eventZone).toInstant(), { pickingZone = false }) {
                form = value.copy(zone = it)
                pickingZone = false
            }
        }
    }

    var showDiscard by remember { mutableStateOf(false) }
    var showScopeDialog by remember { mutableStateOf(false) }
    val repeatChanged = if (value != null && session != null) with(session.initial) {
        value.frequency != frequency || value.interval != interval || value.count != count ||
            value.until != until || value.weekdays != weekdays || value.monthlyPattern != monthlyPattern ||
            value.monthDay != monthDay || value.monthOrdinal != monthOrdinal || value.monthWeekday != monthWeekday
    } else false
    val singleOccurrenceSupported = remember(series, occurrence) {
        if (series == null || occurrence == null) false else runCatching {
            ICalendarCodec.draftOverride(series, occurrence, false)
        }.isSuccess
    }
    fun closeEditor(chosenScope: EventEditScope? = null) {
        if (saving) return
        if (session == null || value == null || value == session.initial || waitingForOccurrence) {
            onDismiss()
            return
        }
        if (value.title.isBlank()) {
            showDiscard = true
            return
        }
        if (canChooseScope && chosenScope == null) {
            showScopeDialog = true
            return
        }
        validation = null
        error = null
        val document = try {
            val saveSession = if (chosenScope == null || chosenScope == scope) session else
                CalendarFormSession.open(series, occurrence, chosenScope, start)
            val edited = if (saveSession === session) value else {
                val original = session.initial
                val target = saveSession.initial
                fun shifted(targetTime: LocalDateTime, oldTime: LocalDateTime, newTime: LocalDateTime): LocalDateTime =
                    targetTime.plus(Duration.between(oldTime, newTime))
                target.copy(
                    title = if (value.title != original.title) value.title else target.title,
                    description = if (value.description != original.description) value.description else target.description,
                    start = shifted(target.start, original.start, value.start),
                    end = shifted(target.end, original.end, value.end),
                    allDay = if (value.allDay != original.allDay) value.allDay else target.allDay,
                    zone = if (value.zone != original.zone) value.zone else target.zone,
                    noEndTime = if (value.noEndTime != original.noEndTime) value.noEndTime else target.noEndTime,
                    reminders = if (value.reminders != original.reminders) value.reminders else target.reminders,
                    location = if (value.location != original.location) value.location else target.location,
                    link = if (value.link != original.link) value.link else target.link
                )
            }
            saveSession.build(edited)
        } catch (e: CalendarFormValidationException) {
            validation = e.messageRes
            return
        } catch (_: Exception) {
            error = R.string.event_form_save_error
            return
        }
        saving = true
        onEvent(TaskEvents.SaveCalendarDocument(context, workspaceId, series?.event?.id, document) { failure ->
            saving = false
            if (failure == null) onDismiss() else error = R.string.event_form_save_error
        })
    }
    NavigationExitHandler { closeEditor() }
    if (showScopeDialog) {
        val choices = if (repeatChanged) listOf(EventEditScope.SERIES)
            else buildList {
                if (singleOccurrenceSupported) add(EventEditScope.OCCURRENCE)
                add(EventEditScope.FOLLOWING)
                add(EventEditScope.SERIES)
            }
        EventScopeDialog(
            deleting = false,
            choices = choices,
            repeatChanged = repeatChanged,
            onDismiss = { showScopeDialog = false },
            onConfirm = { choice -> showScopeDialog = false; closeEditor(choice) }
        )
    }
    if (showDiscard) DiscardChangesDialog(
        { showDiscard = false; onDismiss() },
        { showDiscard = false }
    )
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        topBar = {
            CenterAlignedTopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(MaterialTheme.colorScheme.surfaceContainerLow),
                title = {
                    Text(stringResource(if (series == null) R.string.event_form_new else R.string.Edit_Event))
                },
                navigationIcon = {
                    IconButton(enabled = !saving, onClick = { closeEditor() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.calendar_close))
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize()
                .padding(padding)
                .readableWidth(maxWidth = 820.dp)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 12.dp)
        ) {
            if (waitingForOccurrence) {
                Loader(Modifier.fillMaxWidth().height(72.dp))
            } else if (value == null) {
                Text(stringResource(R.string.event_form_scope_unavailable), color = MaterialTheme.colorScheme.error)
            } else {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    TextField(
                        value = value.title,
                        onValueChange = { form = value.copy(title = it) },
                        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
                        placeholder = { Text(stringResource(R.string.Title)) },
                        textStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions.Default.copy(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction = ImeAction.Next
                        ),
                        colors = getTextFieldColors()
                    )
                    TextField(
                        value = value.description,
                        onValueChange = { form = value.copy(description = it) },
                        placeholder = { Text(stringResource(R.string.Description)) },
                        textStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraLight),
                        shape = RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp, top = 4.dp),
                        keyboardOptions = KeyboardOptions.Default.copy(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Done
                        ),
                        colors = getTextFieldColors()
                    )
                }
                HorizontalDivider()
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.calendar_all_day), style = MaterialTheme.typography.titleMedium)
                        Switch(value.allDay, { form = value.copy(allDay = it) })
                    }
                    EventDateRow(R.string.event_form_event_starts, value.start, value.allDay, is24Hour,
                        { datePicker = "start" }, { timePicker = "start" })
                    EventDateRow(R.string.event_form_event_ends, value.end, value.allDay, is24Hour,
                        { datePicker = "end" }, { timePicker = "end" })
                }
                HorizontalDivider()
                EventExpandableRow(
                    value.zone.ifBlank { device.id }.replace('_', ' '),
                    Icons.Default.Public,
                    onClick = { pickingZone = true }
                )
                HorizontalDivider()
                if (scope == EventEditScope.SERIES) key(session) {
                    RepeatFields(value, { form = it }, { datePicker = "repeat" })
                    HorizontalDivider()
                }
                Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.NotificationsActive, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.event_form_reminders), Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium)
                        IconButton(onClick = { showNotificationPicker = true }) {
                            Icon(Icons.Default.Add, stringResource(R.string.event_form_add_reminder))
                        }
                    }
                    value.reminders.forEach { minutes ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.NotificationsActive, contentDescription = null)
                            Text(formatReminderOffset(minutes),
                                Modifier.weight(1f))
                            IconButton(onClick = { form = value.copy(reminders = value.reminders - minutes) }) {
                                Icon(Icons.Default.RemoveCircleOutline, stringResource(R.string.event_form_remove), tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                    if (session?.hasOtherAlarms == true) Text(stringResource(R.string.event_form_preserved_reminders),
                        style = MaterialTheme.typography.bodySmall)
                }

            }
            error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            validation?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
        }
    }
}

private val EventEditScope.label: Int get() = when (this) {
    EventEditScope.SERIES -> R.string.event_form_scope_series
    EventEditScope.OCCURRENCE -> R.string.event_form_scope_occurrence
    EventEditScope.FOLLOWING -> R.string.event_form_scope_following
}

@Composable
private fun EventDateRow(label: Int, value: LocalDateTime, allDay: Boolean, is24Hour: Boolean,
                         onDate: () -> Unit, onTime: () -> Unit) {
    Column {
        Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            EventEditorAction(value.toLocalDate().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)),
                Icons.Default.Today, onDate, MaterialTheme.typography.bodyMedium)
            if (!allDay) EventEditorAction(value.format(DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h:mm a")),
                Icons.Default.AccessTime, onTime, MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun EventEditorAction(
    label: String,
    icon: ImageVector? = null,
    onClick: () -> Unit,
    textStyle: TextStyle? = null
) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onClick)
            .heightIn(min = 48.dp).padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        icon?.let { Icon(it, contentDescription = null) }
        Text(label, style = textStyle ?: MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun EventExpandableRow(
    label: String,
    icon: ImageVector,
    expanded: Boolean = false,
    subtitle: String? = null,
    onClick: () -> Unit
) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 52.dp)
        .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null)
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
        Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
            contentDescription = null)
    }
}

@Composable
private fun RepeatFields(value: CalendarEventForm, onChange: (CalendarEventForm) -> Unit, pickUntil: () -> Unit) {
    val presets = listOf("", "DAILY", "WEEKLY", "MONTHLY", "YEARLY")
    val customFrequencies = listOf("MINUTELY", "HOURLY", "DAILY", "WEEKLY", "MONTHLY", "YEARLY")
    val numeric = KeyboardOptions(keyboardType = KeyboardType.Number)
    var expanded by remember { mutableStateOf(false) }
    var custom by remember { mutableStateOf(value.frequency.isNotBlank() &&
        (value.frequency !in presets || value.interval != "1")) }
    fun changeFrequency(frequency: String, interval: String) {
        onChange(value.copy(frequency = frequency, interval = interval,
            weekdays = if (frequency == value.frequency) value.weekdays else emptySet()))
    }
    EventExpandableRow(
        stringResource(if (custom) R.string.Custom else eventFrequencyLabel(value.frequency)),
        Icons.Default.Repeat, expanded, onClick = { expanded = !expanded }
    )
    if (!expanded) return

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            presets.forEach { frequency ->
                FilterChip(!custom && value.frequency == frequency, {
                    custom = false
                    changeFrequency(frequency, "1")
                }, { Text(stringResource(if (frequency.isEmpty()) R.string.event_form_repeat_never_ends else eventFrequencyLabel(frequency))) })
            }
            FilterChip(custom, {
                custom = true
                if (value.frequency.isBlank()) changeFrequency("DAILY", "1")
            }, { Text(stringResource(R.string.Custom)) })
        }
        if (value.frequency.isNotBlank()) {
            if (custom) {
                var frequencyExpanded by remember { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.event_form_repeat_interval), style = MaterialTheme.typography.bodyMedium)
                    BasicTextField(
                        value = value.interval,
                        onValueChange = { input ->
                            if (input.isEmpty() || input.all(Char::isDigit) &&
                                input.toIntOrNull()?.let { it > 0 } == true) {
                                onChange(value.copy(interval = input))
                            }
                        },
                        modifier = Modifier.width(48.dp).height(40.dp),
                        singleLine = true, keyboardOptions = numeric,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center),
                        decorationBox = { inner ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { inner() }
                                HorizontalDivider()
                            }
                        }
                    )
                    Box {
                        Row(Modifier.clip(RoundedCornerShape(50)).clickable { frequencyExpanded = true }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(eventFrequencyUnit(value.frequency)),
                                style = MaterialTheme.typography.bodyMedium)
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = null)
                        }
                        DropdownMenu(frequencyExpanded, { frequencyExpanded = false }) {
                            customFrequencies.forEach { frequency ->
                                DropdownMenuItem(text = { Text(stringResource(eventFrequencyUnit(frequency))) },
                                    onClick = { frequencyExpanded = false; changeFrequency(frequency, value.interval) })
                            }
                        }
                    }
                }
            }
            if (value.frequency == "WEEKLY") {
                WeekdayButtons(value.weekdays) { day ->
                    onChange(value.copy(weekdays = if (day in value.weekdays) value.weekdays - day else value.weekdays + day))
                }
            }
            if (value.frequency == "MONTHLY") MonthlyFields(value, onChange)
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.event_form_repeat_ends), style = MaterialTheme.typography.titleSmall)
            val ending = when {
                value.until != null -> 2
                value.count.isNotEmpty() -> 1
                else -> 0
            }
            val labels = listOf(R.string.event_form_repeat_never_ends, R.string.event_form_after,
                R.string.event_form_repeat_on_date)
            val options = labels.indices
            options.forEach { option ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    val select = {
                        onChange(value.copy(count = if (option == 1) value.count.takeIf { it.toIntOrNull()?.let { n -> n > 0 } == true } ?: "5" else "",
                            until = if (option == 2) value.until ?: value.start.toLocalDate().plusMonths(1) else null))
                    }
                    RadioButton(ending == option, onClick = select)
                    when (option) {
                        1 -> {
                            Text(stringResource(R.string.event_form_after), style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.width(6.dp))
                            BasicTextField(
                                value = value.count.takeUnless { it == "0" }.orEmpty(),
                                onValueChange = { input ->
                                    if (input.isEmpty() || input.all(Char::isDigit) &&
                                        input.toIntOrNull()?.let { it > 0 } == true) {
                                        onChange(value.copy(count = input.ifBlank { "0" }, until = null))
                                    }
                                },
                                modifier = Modifier.width(48.dp).heightIn(min = 40.dp)
                                    .clickable(onClick = select),
                                singleLine = true,
                                keyboardOptions = numeric,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center),
                                decorationBox = { inner ->
                                    Column(horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center) {
                                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { inner() }
                                        HorizontalDivider()
                                    }
                                }
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.event_form_occurrences), style = MaterialTheme.typography.bodyMedium)
                        }
                        2 -> {
                            val date = value.until ?: value.start.toLocalDate().plusMonths(1)
                            val dateLabel = date.format(DateTimeFormatter.ofPattern("d MMM, uuuu", LocalConfiguration.current.locales[0]))
                            Text(stringResource(R.string.event_form_on_date_value, dateLabel),
                                Modifier.clickable {
                                    if (ending != option) select()
                                    pickUntil()
                                }.padding(vertical = 8.dp),
                                style = MaterialTheme.typography.bodyMedium)
                        }
                        else -> Text(stringResource(labels[option]),
                            Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthlyFields(value: CalendarEventForm, onChange: (CalendarEventForm) -> Unit) {
    Text(stringResource(R.string.event_form_monthly_pattern), style = MaterialTheme.typography.titleSmall)
    val date = value.start.toLocalDate()
    val initialOrdinal = ((date.dayOfMonth - 1) / 7 + 1).let { if (it > 4) -1 else it }
    val ordinal = value.monthOrdinal ?: initialOrdinal
    val weekday = value.monthWeekday ?: date.dayOfWeek.name.take(2)
    val dayName = DayOfWeek.entries.first { it.name.startsWith(weekday) }
        .getDisplayName(DateTextStyle.FULL, LocalConfiguration.current.locales[0])
    val patterns = listOf(
        MonthlyPattern.DAY_OF_MONTH to stringResource(R.string.event_form_on_month_day, value.monthDay ?: date.dayOfMonth),
        MonthlyPattern.LAST_DAY to stringResource(R.string.event_form_last_month_day),
        MonthlyPattern.ORDINAL_WEEKDAY to stringResource(R.string.event_form_on_ordinal_day,
            stringResource(ordinalLabel(ordinal)), dayName)
    )
    if (value.monthlyPattern == MonthlyPattern.IMPORTED) Text(stringResource(R.string.event_form_imported_pattern))
    patterns.forEach { (pattern, label) ->
        val select = {
            onChange(value.copy(monthlyPattern = pattern, monthDay = null,
                monthOrdinal = if (pattern == MonthlyPattern.ORDINAL_WEEKDAY) ordinal else null,
                monthWeekday = if (pattern == MonthlyPattern.ORDINAL_WEEKDAY) weekday else null))
        }
        Row(Modifier.fillMaxWidth().clickable(onClick = select), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(value.monthlyPattern == pattern, onClick = select)
            Text(label, style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (value.monthlyPattern == MonthlyPattern.ORDINAL_WEEKDAY) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(1, 2, 3, 4, -1).forEach { position ->
                FilterChip(ordinal == position, { onChange(value.copy(monthOrdinal = position, monthWeekday = weekday)) },
                    { Text(stringResource(ordinalLabel(position))) })
            }
        }
        Text(stringResource(R.string.event_form_weekday), style = MaterialTheme.typography.labelLarge)
        WeekdayButtons(setOf(weekday)) { onChange(value.copy(monthWeekday = it, monthOrdinal = ordinal)) }
    }
}

private fun ordinalLabel(value: Int): Int = when (value) {
    1 -> R.string.event_form_first
    2 -> R.string.event_form_second
    3 -> R.string.event_form_third
    4 -> R.string.event_form_fourth
    else -> R.string.event_form_last
}

@Composable
private fun WeekdayButtons(selected: Set<String>, toggle: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        val locale = LocalConfiguration.current.locales[0]
        val days = listOf(DayOfWeek.SUNDAY) + DayOfWeek.entries.take(6)
        days.forEach { day ->
            val key = day.name.take(2)
            val name = day.getDisplayName(DateTextStyle.FULL, locale)
            val active = key in selected
            Card(onClick = { toggle(key) },
                modifier = Modifier.weight(1f).semantics { contentDescription = name },
                colors = CardDefaults.cardColors(
                    containerColor = if (active) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceColorAtElevation(8.dp),
                    contentColor = if (active) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurface)) {
                Box(Modifier.fillMaxWidth().heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
                    Text(day.getDisplayName(DateTextStyle.NARROW, locale))
                }
            }
        }
    }
}

internal fun eventFrequencyLabel(frequency: String): Int = when (frequency) {
    "DAILY" -> R.string.event_form_repeat_daily
    "WEEKLY" -> R.string.event_form_repeat_weekly
    "MONTHLY" -> R.string.event_form_repeat_monthly
    "YEARLY" -> R.string.event_form_repeat_yearly
    "HOURLY" -> R.string.event_form_repeat_hourly
    "MINUTELY" -> R.string.event_form_repeat_minutely
    "SECONDLY" -> R.string.event_form_repeat_secondly
    else -> R.string.event_form_repeat_never
}

private fun eventFrequencyUnit(frequency: String): Int = when (frequency) {
    "MINUTELY" -> R.string.event_unit_minutes
    "HOURLY" -> R.string.event_unit_hours
    "DAILY" -> R.string.event_unit_days
    "WEEKLY" -> R.string.event_unit_weeks
    "MONTHLY" -> R.string.event_unit_months
    "YEARLY" -> R.string.event_unit_years
    "SECONDLY" -> R.string.event_unit_seconds
    else -> R.string.event_form_repeat_never
}

@Composable
internal fun eventRepeatSummary(form: CalendarEventForm): String {
    if (form.frequency.isBlank()) return stringResource(R.string.event_form_repeat_never)
    val interval = form.interval.toIntOrNull() ?: 1
    val unit = stringResource(eventFrequencyUnit(form.frequency))
    val locale = LocalConfiguration.current.locales[0]
    val days = if (form.frequency == "WEEKLY" && form.weekdays.isNotEmpty()) {
        val names = DayOfWeek.entries.filter { it.name.take(2) in form.weekdays }
            .map { it.getDisplayName(DateTextStyle.SHORT, locale) }
        " · " + names.joinToString(", ")
    } else ""
    return stringResource(R.string.event_details_repeats_every, interval, unit) + days
}
