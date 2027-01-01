package com.flux.ui.screens.events

import com.flux.ui.common.AdaptiveDialog
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.LocalContentColor
import java.time.DayOfWeek
import java.time.format.FormatStyle
import com.flux.ui.state.CalendarFormSession
import com.flux.ui.state.EventEditScope
import com.flux.data.model.CalendarOccurrence
import android.content.Context
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.flux.R
import com.flux.data.model.RecurrenceRule
import com.flux.ui.screens.settings.CircleWrapper
import com.flux.ui.screens.settings.shapeManager
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.filled.ArrowBackIos
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material3.ElevatedCard
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.flux.other.calendar.ICalendarCodec
import com.flux.data.model.ImportedCalendarSeries
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth

// ------------- Dialogs -------------
@Composable
fun EventNotificationDialog(
    currentOffset: Long,
    onChange: (Long) -> Unit,
    onCustomClick: () -> Unit,
    onDismissRequest: () -> Unit
) {
    val options = listOf(
        0L to stringResource(R.string.On_Time),
        5L to stringResource(R.string.five_minutes_before),
        30L to stringResource(R.string.thirty_minutes_before)
    )

    // Convert to minutes for comparison
    val currentMinutes = currentOffset / 1000 / 60

    AdaptiveDialog(onDismissRequest = onDismissRequest) {
        Card(Modifier.fillMaxWidth()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircleWrapper(MaterialTheme.colorScheme.primary) {
                    Icon(
                        Icons.Outlined.NotificationsActive,
                        contentDescription = "Notification Icon",
                        tint = MaterialTheme.colorScheme.onPrimary
                    )
                }

                Text(
                    stringResource(R.string.Add_Notification),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
                )
                Spacer(Modifier.height(16.dp))
                options.forEach { (minutesBefore, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                onChange(minutesBefore * 60 * 1000)
                                onDismissRequest()
                            }
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(label)
                        RadioButton(
                            selected = currentMinutes == minutesBefore,
                            onClick = {
                                onChange(minutesBefore * 60 * 1000)
                                onDismissRequest()
                            }
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            onCustomClick()
                            onDismissRequest()
                        }
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.Custom))
                    RadioButton(
                        selected = options.none { it.first == currentMinutes },
                        onClick = {
                            onCustomClick()
                            onDismissRequest()
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun CustomNotificationDialog(
    onDismissRequest: () -> Unit,
    onConfirm: (offsetMillis: Long) -> Unit
) {
    val timeUnits = listOf(
        stringResource(R.string.minutes),
        stringResource(R.string.hours),
        stringResource(R.string.days)
    )
    var selectedUnit by remember { mutableStateOf(timeUnits[0]) }
    var amountText by remember { mutableStateOf("1") }
    val amount = amountText.toIntOrNull()?.coerceAtLeast(1) ?: 1

    val offsetMillis = when (selectedUnit) {
        stringResource(R.string.minutes) -> amount * 60_000L
        stringResource(R.string.hours) -> amount * 60 * 60_000L
        stringResource(R.string.days) -> amount * 24 * 60 * 60_000L
        else -> 0L
    }

    AdaptiveDialog(onDismissRequest = onDismissRequest) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    stringResource(R.string.Custom_Notification),
                    style = MaterialTheme.typography.titleLarge
                )
                Spacer(Modifier.height(8.dp))

                timeUnits.forEach { unit ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .selectable(
                                selected = selectedUnit == unit,
                                onClick = { selectedUnit = unit }
                            )
                            .padding(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedUnit == unit,
                            onClick = { selectedUnit = unit }
                        )
                        Text(unit, modifier = Modifier.padding(start = 8.dp))
                    }
                }
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { if (it.all { c -> c.isDigit() }) amountText = it },
                    label = { Text(stringResource(R.string.Amount)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions.Default.copy(
                        keyboardType = KeyboardType.Number
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(16.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismissRequest) { Text(stringResource(R.string.Cancel)) }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = {
                        onConfirm(offsetMillis)
                        onDismissRequest()
                    }) {
                        Text(stringResource(R.string.Set))
                    }
                }
            }
        }
    }
}

@Composable
fun IconRadioButton(
    modifier: Modifier = Modifier,
    uncheckedTint: Color = MaterialTheme.colorScheme.onSurface,
    checkedTint: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    selected: Boolean,
    onClick: () -> Unit
) {
    IconButton(modifier = modifier, onClick = onClick) {
        if (selected) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = "Selected",
                tint = checkedTint
            )
        } else {
            Icon(
                imageVector = Icons.Default.RadioButtonUnchecked,
                contentDescription = "Unselected",
                tint = uncheckedTint
            )
        }
    }
}

@Composable
fun EventCard(
    radius: Int,
    is24HourFormat: Boolean,
    isPending: Boolean,
    title: String,
    repeat: RecurrenceRule,
    startDateTime: Long,
    onChangeStatus: () -> Unit,
    onClick: () -> Unit,
    onLongPressed: () -> Unit,
    occurrence: CalendarOccurrence? = null,
    series: ImportedCalendarSeries? = null,
) {
    val containerColor =
        if (isPending) MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp)
        else MaterialTheme.colorScheme.primaryContainer
    val contentColor =
        if (isPending) MaterialTheme.colorScheme.onSurface
        else MaterialTheme.colorScheme.onPrimaryContainer

    val context = LocalContext.current
    val time = startDateTime.toFormattedTime(is24HourFormat)

    val hapticFeedback = LocalHapticFeedback.current
    val handleLongPress = {
        hapticFeedback.performHapticFeedback(
            HapticFeedbackType.LongPress
        )
        onLongPressed()
    }

    Card(
        modifier = Modifier.fillMaxWidth().combinedClickable(
            onClick = onClick,
            onLongClick = handleLongPress
        ),
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor
        ),
        shape = shapeManager(radius = radius * 2)
    ) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            IconRadioButton(
                selected = !isPending,
                onClick = onChangeStatus
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                if (occurrence == null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Refresh, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.calendar_recurrence_at, getRecurrenceText(context, repeat, startDateTime), time),
                            style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    val zone = ZoneId.systemDefault()
                    val format = DateTimeFormatter.ofPattern(
                        if (is24HourFormat) "HH:mm" else "h:mm a")
                    val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                    val first = occurrence.start.atZone(zone)
                    val last = occurrence.end.atZone(zone)
                    val firstDate = first.toLocalDate()
                    val lastDate = if (occurrence.allDay) last.toLocalDate().minusDays(1) else last.toLocalDate()
                    val dateText = if (firstDate == lastDate) firstDate.format(dateFormat)
                        else "${firstDate.format(dateFormat)} – ${lastDate.format(dateFormat)}"
                    val form = remember(series) {
                        series?.let {
                            runCatching { CalendarFormSession.open(
                                it, null, EventEditScope.SERIES, Instant.EPOCH
                            ).initial }.getOrNull()
                        }
                    }
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        EventCardMetadata(Icons.Default.Today, dateText)
                        EventCardMetadata(Icons.Default.AccessTime,
                            if (occurrence.allDay) stringResource(R.string.calendar_all_day)
                            else if (occurrence.start == occurrence.end) first.format(format)
                            else "${first.format(format)} – ${last.format(format)}")
                        if (form != null && form.frequency.isNotBlank()) {
                            EventCardMetadata(Icons.Default.Refresh, eventRepeatSummary(form))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EventCardMetadata(icon: ImageVector, text: String) {
    Row(
        modifier = Modifier.padding(top = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(15.dp),
            tint = LocalContentColor.current.copy(alpha = 0.7f))
        Text(text, style = MaterialTheme.typography.bodySmall,
            color = LocalContentColor.current.copy(alpha = 0.8f),
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

fun getRecurrenceText(context: Context, repeat: RecurrenceRule, startDateTime: Long): String {
    val localDate = Instant.ofEpochMilli(startDateTime)
        .atZone(ZoneId.systemDefault())
        .toLocalDate()

    return when (repeat) {
        is RecurrenceRule.Once -> {
            context.getString(
                R.string.recurrence_once,
                localDate.format(DateTimeFormatter.ofPattern("MMM dd, yyyy"))
            )
        }

        is RecurrenceRule.Custom -> {
            if (repeat.everyXDays == 1) {
                context.getString(R.string.recurrence_daily)
            } else {
                context.getString(R.string.recurrence_every_x_days, repeat.everyXDays)
            }
        }

        is RecurrenceRule.Weekly -> {
            val days = listOf("M", "T", "W", "T", "F", "S", "S")
            if (repeat.daysOfWeek.size == 7) {
                context.getString(R.string.recurrence_daily)
            } else {
                val daysText = repeat.daysOfWeek.sorted().joinToString(", ") { days[it] }
                context.getString(R.string.recurrence_weekly_on, daysText)
            }
        }

        is RecurrenceRule.Monthly -> {
            context.getString(R.string.recurrence_monthly_on, localDate.dayOfMonth)
        }

        is RecurrenceRule.Yearly -> {
            context.getString(
                R.string.recurrence_yearly_on,
                localDate.format(DateTimeFormatter.ofPattern("MMM dd"))
            )
        }

        else -> ""
    }
}

fun Long.toFormattedTime(is24Hour: Boolean = false): String {
    val pattern = if (is24Hour) "HH:mm" else "hh:mm a"
    val formatter = SimpleDateFormat(pattern, Locale.getDefault())
    return formatter.format(Date(this))
}

fun Long.toFormattedDate(): String {
    val date = Date(this)
    val format = SimpleDateFormat("dd MMMM, yyyy", Locale.getDefault())
    return format.format(date)
}

@Composable
fun DailyViewDateCard(date: Long, day: String, isSelected: Boolean, onClick: () -> Unit) {
    val localDate = LocalDate.ofEpochDay(date)

    val containerColor =
        if (isSelected) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.surfaceContainerHighest
    val contentColor =
        if (isSelected) MaterialTheme.colorScheme.onPrimary
        else MaterialTheme.colorScheme.onSurface

    Card(
        modifier = Modifier.width(60.dp),
        colors = CardDefaults.cardColors(
            containerColor = containerColor.copy(alpha = 0.6f),
            contentColor = contentColor
        ),
        shape = RoundedCornerShape(8.dp),
        onClick = onClick
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                day,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.ExtraLight),
                modifier = Modifier.padding(top = 4.dp)
            )
            ElevatedCard(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = containerColor,
                    contentColor = contentColor
                ),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    localDate.dayOfMonth.toString(),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp)
                )
            }
        }
    }
}

@Composable
fun MonthlyViewDateCard(
    date: Long,
    count: Int,
    maxCount: Int = 0,
    isSelected: Boolean,
    onClick: () -> Unit,
    highlightWeekends: Boolean = false
) {
    val today = LocalDate.now()
    val localDate = LocalDate.ofEpochDay(date)
    val isToday = date == today.toEpochDay()

    val fraction =
        if (maxCount > 0 && count > 0) {
            count.toFloat() / maxCount.toFloat()
        } else {
            0f
        }

    val scheme = MaterialTheme.colorScheme
    val isWeekend = highlightWeekends && localDate.dayOfWeek in
        setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
    val weekendRed = Color(0xFFCF3338)
    val accent = if (isWeekend) weekendRed else scheme.primary
    Box(
        modifier = Modifier.fillMaxWidth().height(if (highlightWeekends) 40.dp else 48.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier.size(if (highlightWeekends) 38.dp else 42.dp).clip(CircleShape)
                .background(when {
                    isSelected -> scheme.primary
                    count > 0 -> scheme.surfaceContainerLow
                    else -> Color.Transparent
                })
                .drawBehind {
                    if (count > 0 && !isSelected) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(scheme.primary.copy(alpha = 0.15f + 0.45f * fraction), Color.Transparent),
                                center = center,
                                radius = size.minDimension / 2f
                            )
                        )
                    }
                    if (isToday && !isSelected) drawCircle(
                        color = scheme.primary,
                        style = Stroke(width = 1.5.dp.toPx()),
                        radius = size.minDimension / 2f - 1.dp.toPx()
                    )
                }
                .clickable { onClick() },
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(localDate.dayOfMonth.toString(),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium),
                    color = when {
                        isSelected -> scheme.onPrimary
                        isWeekend -> weekendRed
                        else -> scheme.onSurface
                    })
            }
        }
    }
}

@Composable
fun DailyViewCalendar(
    selectedMonth: YearMonth,
    selectedDate: Long,
    onDateChange: (Long) -> Unit,
    onMonthChange: (YearMonth) -> Unit
) {
    val daysInMonth = selectedMonth.lengthOfMonth()
    val dateList = (1..daysInMonth).map { day -> selectedMonth.atDay(day) }
    val listState = rememberLazyListState()

    LaunchedEffect(selectedMonth, selectedDate) {
        val todayIndex = dateList.indexOfFirst { it.toEpochDay() == selectedDate }
        if (todayIndex >= 0) {
            listState.animateScrollToItem(
                index = maxOf(0, todayIndex - 2)
            )
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(1f)) {
                Text(
                    text = selectedMonth.month.name.lowercase().replaceFirstChar { it.uppercaseChar() } + ", ${selectedMonth.year}",
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            IconButton(onClick = {
                val prevMonth = selectedMonth.minusMonths(1)
                onMonthChange(prevMonth)
                onDateChange(prevMonth.atDay(1).toEpochDay())
            }) {
                Icon(
                    Icons.AutoMirrored.Default.ArrowBackIos,
                    tint = MaterialTheme.colorScheme.primary,
                    contentDescription = stringResource(R.string.calendar_previous),
                    modifier = Modifier.size(18.dp)
                )
            }

            IconButton(onClick = {
                val nextMonth = selectedMonth.plusMonths(1)
                onMonthChange(nextMonth)
                onDateChange(nextMonth.atDay(1).toEpochDay())
            }) {
                Icon(
                    Icons.AutoMirrored.Default.ArrowForwardIos,
                    tint = MaterialTheme.colorScheme.primary,
                    contentDescription = stringResource(R.string.calendar_next),
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            state = listState
        ) {
            items(dateList) { date ->
                val dayName = date.dayOfWeek.name
                    .take(3)
                    .lowercase()
                    .replaceFirstChar { it.uppercaseChar() }

                DailyViewDateCard(
                    date = date.toEpochDay(),
                    day = dayName,
                    isSelected = date.toEpochDay() == selectedDate,
                    onClick = { onDateChange(date.toEpochDay()) }
                )
            }
        }
    }
}

@Composable
fun MonthlyViewCalendar(
    currentMonth: YearMonth,
    selectedDate: Long,
    monthlyJournalCount:  Map<LocalDate, Int> = emptyMap(),
    onMonthChange: (YearMonth) -> Unit,
    onDateChange: (Long) -> Unit,
    sundayFirst: Boolean = false
) {
    val daysOfWeek = listOf(
        stringResource(R.string.monday_short),
        stringResource(R.string.tuesday_short),
        stringResource(R.string.wednesday_short),
        stringResource(R.string.thursday_short),
        stringResource(R.string.friday_short),
        stringResource(R.string.saturday_short),
        stringResource(R.string.sunday_short)
    )
    val orderedDays = if (sundayFirst) listOf(daysOfWeek.last()) + daysOfWeek.dropLast(1) else daysOfWeek
    val firstDayOfMonth = currentMonth.atDay(1)
    val firstDayOffset = if (sundayFirst) firstDayOfMonth.dayOfWeek.value % 7
        else (firstDayOfMonth.dayOfWeek.value - 1) % 7
    val daysInMonth = currentMonth.lengthOfMonth()

    val allDates = buildList {
        repeat(firstDayOffset) { add(null) }
        for (day in 1..daysInMonth) {
            add(currentMonth.atDay(day).toEpochDay())
        }
    }

    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(1f)) {
                Text(
                    text = currentMonth.month.name.lowercase()
                        .replaceFirstChar { it.uppercaseChar() } + ", ${currentMonth.year}",
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            IconButton(onClick = {
                val prevMonth = currentMonth.minusMonths(1)
                onMonthChange(prevMonth)
                onDateChange(prevMonth.atDay(1).toEpochDay())
            }) {
                Icon(
                    Icons.AutoMirrored.Default.ArrowBackIos,
                    tint = MaterialTheme.colorScheme.primary,
                    contentDescription = stringResource(R.string.calendar_previous),
                    modifier = Modifier.size(18.dp)
                )
            }

            IconButton(onClick = {
                val nextMonth = currentMonth.plusMonths(1)
                onMonthChange(nextMonth)
                onDateChange(nextMonth.atDay(1).toEpochDay())
            }) {
                Icon(
                    Icons.AutoMirrored.Default.ArrowForwardIos,
                    tint = MaterialTheme.colorScheme.primary,
                    contentDescription = stringResource(R.string.calendar_next),
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Weekday Row
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            orderedDays.forEachIndexed { index, day ->
                val weekend = if (sundayFirst) index == 0 || index == 6 else index >= 5
                Text(
                    text = if (sundayFirst) day.take(1) else day,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    color = if (sundayFirst && weekend) Color(0xFFCF3338)
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                )
            }
        }
        Spacer(Modifier.height(if (sundayFirst) 2.dp else 8.dp))

        // Calendar Grid
        LazyVerticalGrid(
            columns = GridCells.Fixed(7),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 100.dp, max = 300.dp),
            userScrollEnabled = false
        ) {
            items(allDates) { date ->
                if (date == null) {
                    Box(modifier = Modifier.fillMaxWidth().height(if (sundayFirst) 40.dp else 48.dp))
                } else {
                    MonthlyViewDateCard(
                        date = date,
                        isSelected = selectedDate == date,
                        count = monthlyJournalCount[LocalDate.ofEpochDay(date)] ?: 0,
                        maxCount = monthlyJournalCount.values.maxOrNull() ?: 0,
                        highlightWeekends = sundayFirst,
                        onClick = { onDateChange(date) }
                    )
                }
            }
        }
    }
}

@Composable
fun rememberIcsImportLauncher(
    context: Context,
    workspaceId: String,
    onPreview: (List<ImportedCalendarSeries>) -> Unit
): ActivityResultLauncher<Array<String>> {
    val scope = rememberCoroutineScope()
    return rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val series = withContext(Dispatchers.IO) {
                    val input = context.contentResolver.openInputStream(uri)
                        ?: error("Calendar could not be opened")
                    val text = input.bufferedReader(Charsets.UTF_8).use { reader ->
                        val chars = CharArray(8192)
                        buildString {
                            while (true) {
                                val read = reader.read(chars)
                                if (read == -1) break
                                require(length + read <= 8 * 1024 * 1024) { "Calendar is too large" }
                                append(chars, 0, read)
                            }
                        }
                    }
                    ICalendarCodec.readSeries(text, workspaceId)
                }
                if (series.isEmpty()) {
                    Toast.makeText(context, R.string.calendar_import_empty, Toast.LENGTH_LONG).show()
                } else onPreview(series)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Toast.makeText(context, R.string.calendar_import_error, Toast.LENGTH_LONG).show()
            }
        }
    }
}

@Composable
internal fun formatReminderOffset(minutes: Long): String {
    if (minutes == 0L) return stringResource(R.string.event_form_at_start)
    val days = minutes / 1440
    val hours = minutes % 1440 / 60
    val remainingMinutes = minutes % 60
    val parts = mutableListOf<String>()
    val resources = LocalContext.current.resources
    fun quantity(id: Int, amount: Long): String =
        resources.getQuantityString(id, amount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), amount)
    if (days > 0) parts += quantity(R.plurals.event_reminder_days, days)
    if (hours > 0) parts += quantity(R.plurals.event_reminder_hours, hours)
    if (remainingMinutes > 0) parts += quantity(R.plurals.event_reminder_minutes, remainingMinutes)
    return stringResource(R.string.event_reminder_before, parts.joinToString(" "))
}
