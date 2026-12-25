package com.flux.ui.screens.events

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EditCalendar
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.flux.R
import com.flux.ui.state.EventEditScope

@Composable
internal fun EventScopeDialog(
    deleting: Boolean,
    choices: List<EventEditScope>,
    repeatChanged: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (EventEditScope) -> Unit
) {
    var selected by remember(choices) { mutableStateOf(choices.first()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                if (deleting) Icons.Outlined.DeleteOutline else Icons.Default.EditCalendar,
                contentDescription = null,
                tint = if (deleting) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
            )
        },
        title = { Text(stringResource(if (deleting) R.string.event_delete_title else R.string.event_form_apply_to)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.selectableGroup()) {
                if (repeatChanged) {
                    Text(stringResource(R.string.event_scope_recurrence_explanation),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                choices.forEach { choice ->
                    val active = selected == choice
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = if (active) MaterialTheme.colorScheme.secondaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                            .selectable(selected = active, role = Role.RadioButton, onClick = { selected = choice })
                    ) {
                        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                                Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                                    Icon(
                                        when (choice) {
                                            EventEditScope.OCCURRENCE -> Icons.Default.Event
                                            EventEditScope.FOLLOWING -> Icons.Default.SkipNext
                                            EventEditScope.SERIES -> Icons.Default.EventRepeat
                                        },
                                        contentDescription = null, modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                            Text(stringResource(when (choice) {
                                EventEditScope.OCCURRENCE -> R.string.event_form_scope_occurrence
                                EventEditScope.FOLLOWING -> R.string.event_form_scope_following
                                EventEditScope.SERIES -> R.string.event_form_scope_series
                            }), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            RadioButton(selected = active, onClick = null)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(selected) }) {
                Text(stringResource(if (deleting) R.string.event_scope_delete else R.string.event_scope_apply),
                    color = if (deleting) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(if (deleting) R.string.Cancel else R.string.event_scope_dismiss))
            }
        }
    )
}
