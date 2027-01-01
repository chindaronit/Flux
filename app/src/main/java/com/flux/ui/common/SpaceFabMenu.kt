package com.flux.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuScope
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.flux.R

@Composable
fun SpaceFabMenu(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    content: @Composable FloatingActionButtonMenuScope.() -> Unit,
) {
    if (!expanded) {
        FloatingActionButton(onClick = { onExpandedChange(true) }) {
            Icon(Icons.Default.Add, stringResource(R.string.create))
        }
    } else {
        Dialog(
            onDismissRequest = { onExpandedChange(false) },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            var visible by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { visible = true }
            Box(Modifier.fillMaxSize().clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onExpandedChange(false) }) {
                FloatingActionButtonMenu(
                    expanded = visible,
                    modifier = Modifier.align(Alignment.BottomEnd).systemBarsPadding().padding(16.dp),
                    button = {
                        FloatingActionButton(
                            shape = CircleShape,
                            onClick = { onExpandedChange(false) }
                        ) {
                            Icon(Icons.Outlined.Clear, stringResource(R.string.clear))
                        }
                    },
                    content = content
                )
            }
        }
    }
}
