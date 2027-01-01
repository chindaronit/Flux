package com.flux.ui.common

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.flux.R
import com.flux.navigation.FluxNavigator
import com.flux.navigation.NavRoutes

/** Sizes the content using its own pane constraints, including in split windows. */
fun Modifier.readableWidth(
    maxWidth: Dp = 880.dp,
    compactGutter: Dp = 0.dp,
): Modifier = layout { measurable, constraints ->
    if (!constraints.hasBoundedWidth) {
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
    } else {
        val width = constraints.maxWidth
        val gutter = when {
            width >= 1000.dp.roundToPx() -> 32.dp
            width >= 600.dp.roundToPx() -> 24.dp
            else -> compactGutter
        }.roundToPx()
        val contentWidth = (width - (2 * gutter)).coerceIn(0, maxWidth.roundToPx())
        val placeable = measurable.measure(
            constraints.copy(minWidth = contentWidth, maxWidth = contentWidth),
        )
        layout(width, placeable.height) { placeable.placeRelative((width - contentWidth) / 2, 0) }
    }
}

internal val LocalWorkspaceRail = staticCompositionLocalOf { false }

@Composable
internal fun WorkspaceNavigationFrame(
    navController: FluxNavigator,
    selectedRoute: String,
    showNavigation: Boolean,
    showCreateAction: Boolean,
    content: @Composable () -> Unit
) {
    val currentContent = rememberUpdatedState(content)
    val screen = remember { movableContentOf { currentContent.value() } }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (!showNavigation || maxWidth < 600.dp) {
            screen()
        } else {
            Row(Modifier.fillMaxSize()) {
                NavigationRail(Modifier.width(96.dp).fillMaxHeight()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(
                            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            listOf(Destination.Home, Destination.Search, Destination.Calendar, Destination.Settings)
                                .forEach { destination ->
                                    val selected = selectedRoute == destination.route
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = {
                                            if (navController.currentRoute != destination.route) {
                                                navController.navigate(destination.route) {
                                                    if (selected) popUpTo(destination.route)
                                                    launchSingleTop = true
                                                }
                                            }
                                        },
                                        icon = {
                                            Icon(
                                                if (selected) destination.selectedIcon else destination.unselectedIcon,
                                                contentDescription = stringResource(destination.title)
                                            )
                                        }
                                    )
                                }
                        }
                    }
                }
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    CompositionLocalProvider(LocalWorkspaceRail provides true) { screen() }
                    if (showCreateAction) {
                        FloatingActionButton(
                            onClick = { navController.navigate(NavRoutes.NewWorkspace.withArgs("")) },
                            modifier = Modifier.align(Alignment.BottomEnd)
                                .safeDrawingPadding().padding(24.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.create))
                        }
                    }
                }
            }
        }
    }
}
