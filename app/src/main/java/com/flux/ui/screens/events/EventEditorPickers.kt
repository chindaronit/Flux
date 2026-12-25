package com.flux.ui.screens.events

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.flux.R
import com.flux.ui.common.SpaceSearchBar
import com.flux.ui.common.EmptyData
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.drop
import kotlin.math.abs
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EventTimeZoneSheet(
    current: String,
    instant: Instant,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    val device = ZoneId.systemDefault()
    val selected = current.ifEmpty { device.id }
    var search by remember { mutableStateOf("") }
    val locale = LocalConfiguration.current.locales[0]
    val zones by produceState(emptyList(), instant, locale) {
        value = withContext(Dispatchers.Default) {
            val ids = ZoneId.getAvailableZoneIds() + device.id
            ids.groupBy(::canonicalZoneId).map { (canonical, aliases) ->
                val preferred = modernZoneNames[canonical]?.takeIf { it in ids }
                    ?: canonical.takeIf { it in ids }
                    ?: aliases.first()
                zoneLabel(ZoneId.of(preferred), instant, locale).copy(aliases = aliases)
            }.sortedWith(compareBy<ZoneLabel> { it.offsetSeconds }.thenBy { it.city })
        }
    }
    val matches = remember(zones, search) {
        val terms = search.trim().split(Regex("\\s+")).filter(String::isNotEmpty)
        zones.filter { zone ->
            val text = "${zone.city} ${zone.country} ${zone.offset} ${zone.id} ${zone.aliases.joinToString(" ")}"
            terms.all { text.contains(it, ignoreCase = true) }
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
        )) {
        Column(Modifier.fillMaxHeight().fillMaxWidth().imePadding().padding(horizontal = 16.dp)) {
            SpaceSearchBar(search, { search = it }, { search = "" }, hideCloseWhenEmpty = true)
            Spacer(Modifier.height(16.dp))
            LazyColumn(Modifier.weight(1f)) {
                if (search.isBlank()) {
                    item {
                        Text(stringResource(R.string.event_form_device_timezone), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                        EventZoneRow(zoneLabel(device, instant, locale), canonicalZoneId(selected) == canonicalZoneId(device.id)) { onSelect(device.id) }
                        val currentZone = runCatching { ZoneId.of(selected) }.getOrNull()
                        if (currentZone != null && canonicalZoneId(currentZone.id) != canonicalZoneId(device.id)) {
                            Text(stringResource(R.string.event_form_selected_timezone), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                            EventZoneRow(zoneLabel(currentZone, instant, locale), true) { onSelect(currentZone.id) }
                        }
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        Text(stringResource(R.string.event_form_all_timezones), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    }
                }
                items(matches, key = ZoneLabel::id) { zone ->
                    EventZoneRow(zone, canonicalZoneId(zone.id) == canonicalZoneId(selected)) { onSelect(zone.id) }
                }
                if (matches.isEmpty() && zones.isNotEmpty()) {
                    item { EmptyData() }
                }
            }
        }
    }
}

private val modernZoneNames = mapOf(
    "Asia/Calcutta" to "Asia/Kolkata",
    "Asia/Katmandu" to "Asia/Kathmandu",
    "Asia/Rangoon" to "Asia/Yangon",
    "Europe/Kiev" to "Europe/Kyiv"
)

private fun canonicalZoneId(id: String): String =
    android.icu.util.TimeZone.getCanonicalID(id) ?: id

private data class ZoneLabel(
    val id: String, val city: String, val country: String, val offset: String,
    val offsetSeconds: Int, val aliases: Collection<String> = emptyList()
)

private fun zoneLabel(zone: ZoneId, at: Instant, locale: Locale): ZoneLabel {
    val region = runCatching { android.icu.util.TimeZone.getRegion(zone.id) }.getOrNull()
    val country = if (region?.length == 2) Locale.Builder().setRegion(region).build().getDisplayCountry(locale) else ""
    val offset = zone.rules.getOffset(at)
    return ZoneLabel(zone.id, zone.id.substringAfterLast('/').replace('_', ' '), country,
        "GMT" + if (offset.totalSeconds == 0) "+00:00" else offset.id, offset.totalSeconds)
}

@Composable
private fun EventZoneRow(zone: ZoneLabel, selected: Boolean, onSelect: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onSelect).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(zone.city, style = MaterialTheme.typography.bodyMedium)
            Text(listOf(zone.country, zone.offset, zone.id).filter(String::isNotBlank).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall)
        }
        RadioButton(selected, onClick = null)
    }
}

@Composable
internal fun EventReminderPicker(onDismiss: () -> Unit, onAdd: (Long) -> Unit) {
    val days = rememberLazyListState(initialFirstVisibleItemIndex = wheelStart(31))
    val hours = rememberLazyListState(initialFirstVisibleItemIndex = wheelStart(24))
    val minutes = rememberLazyListState(initialFirstVisibleItemIndex = wheelStart(12))
    val total by remember {
        derivedStateOf {
            days.centerItem() % 31 * 1440L + hours.centerItem() % 24 * 60L + minutes.centerItem() % 12 * 5L
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Add, contentDescription = null)
                Text(stringResource(R.string.event_form_add_reminder))
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReminderWheel(R.string.days, 31, 1, days, Modifier.weight(1f))
                    ReminderWheel(R.string.hours, 24, 1, hours, Modifier.weight(1f))
                    ReminderWheel(R.string.minutes, 12, 5, minutes, Modifier.weight(1f))
                }
                Text(formatReminderOffset(total))
            }
        },
        confirmButton = {
            TextButton(
                enabled = !days.isScrollInProgress && !hours.isScrollInProgress && !minutes.isScrollInProgress,
                onClick = { onAdd(total) }
            ) { Text(stringResource(R.string.event_form_confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.Cancel)) } }
    )
}

@Composable
private fun ReminderWheel(label: Int, count: Int, step: Int, list: LazyListState, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val selected by remember(list) { derivedStateOf { list.centerItem() } }
    LaunchedEffect(list, haptics) {
        snapshotFlow { list.centerItem() }.drop(1).collect {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
        }
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(label), style = MaterialTheme.typography.labelMedium, maxLines = 1)
        Box(Modifier.height(160.dp), contentAlignment = Alignment.Center) {
            Surface(Modifier.fillMaxWidth().height(40.dp), shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.secondaryContainer) {}
            LazyColumn(
                Modifier.fillMaxSize(),
                state = list,
                contentPadding = PaddingValues(vertical = 60.dp),
                flingBehavior = rememberSnapFlingBehavior(list),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                items(Int.MAX_VALUE) { index ->
                    Box(
                        Modifier.fillMaxWidth().height(40.dp).graphicsLayer {
                            val layout = list.layoutInfo
                            val row = layout.visibleItemsInfo.firstOrNull { it.index == index }
                            val center = (layout.viewportStartOffset + layout.viewportEndOffset) / 2f
                            val distance = row?.let { (it.offset + it.size / 2f - center) / it.size }
                                ?.coerceIn(-2f, 2f) ?: 0f
                            val depth = abs(distance) / 2f
                            rotationX = -distance * 23f
                            cameraDistance = 12f * density
                            alpha = 1f - depth * 0.72f
                            scaleX = 1f - depth * 0.24f
                            scaleY = 1f - depth * 0.14f
                        }.clickable {
                            scope.launch { list.animateScrollToItem(index) }
                        },
                        contentAlignment = Alignment.Center
                    ) {
                        Text((index % count * step).toString(),
                            style = if (selected == index) MaterialTheme.typography.titleLarge
                                else MaterialTheme.typography.bodyMedium,
                            color = if (selected == index) MaterialTheme.colorScheme.onSecondaryContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

private fun wheelStart(valueCount: Int): Int =
    (Int.MAX_VALUE / 2 / valueCount) * valueCount

private fun LazyListState.centerItem(): Int {
    val layout = layoutInfo
    val center = (layout.viewportStartOffset + layout.viewportEndOffset) / 2
    return layout.visibleItemsInfo.minByOrNull { kotlin.math.abs(it.offset + it.size / 2 - center) }?.index ?: firstVisibleItemIndex
}
