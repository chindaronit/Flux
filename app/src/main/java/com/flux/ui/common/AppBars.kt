package com.flux.ui.common

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.RemoveRedEye
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Summarize
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import coil.compose.AsyncImage
import com.flux.R
import com.flux.navigation.FluxNavigator
import com.flux.navigation.NavRoutes
import com.flux.other.media.icons

@Composable
internal fun DetailTabs(
    firstIcon: ImageVector,
    firstLabel: String,
    secondIcon: ImageVector,
    secondLabel: String,
    secondSelected: Boolean,
    onSelect: (Boolean) -> Unit
) {
    Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
        repeat(2) { index ->
            val second = index == 1
            val selected = secondSelected == second
            val colors = MaterialTheme.colorScheme
            val shape = if (second) RoundedCornerShape(topEnd = 32.dp, bottomEnd = 32.dp)
                else RoundedCornerShape(topStart = 32.dp, bottomStart = 32.dp)
            Box(
                modifier = Modifier
                    .clip(shape)
                    .background(if (selected) colors.primary else colors.surfaceColorAtElevation(6.dp))
                    .selectable(selected, role = Role.Tab, onClick = { onSelect(second) })
                    .padding(8.dp)
            ) {
                Icon(
                    imageVector = if (second) secondIcon else firstIcon,
                    contentDescription = if (second) secondLabel else firstLabel,
                    tint = if (selected) colors.onPrimary else colors.primary
                )
            }
        }
    }
}

@Composable
fun NoteDetailsTopBar(
    isPinned: Boolean,
    isSearching: Boolean,
    isReadView: Boolean,
    onBackPressed: () -> Unit,
    onOutlineClicked: () -> Unit,
    onFolderClicked: () -> Unit,
    onReadClick: () -> Unit,
    onEditClick: ()->Unit,
    onDelete: () -> Unit,
    onAddLabel: () -> Unit,
    onSearchClick: () -> Unit,
    onTogglePinned: () -> Unit,
    onAboutClicked: () -> Unit,
    onShareNote: () -> Unit,
    onSaveNote: () -> Unit,
    onPrintNote: () -> Unit,
    onConvertNote: () ->Unit,
    onCopyNote: () -> Unit,
    onCloneNote: () -> Unit
) {
    CenterAlignedTopAppBar(
        title = {
            DetailTabs(
                firstIcon = Icons.Default.Edit,
                firstLabel = stringResource(R.string.editing_view),
                secondIcon = Icons.Default.RemoveRedEye,
                secondLabel = stringResource(R.string.reading_view),
                secondSelected = isReadView
            ) { read -> if (read) onReadClick() else onEditClick() }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        navigationIcon = { IconButton(onClick = onBackPressed) { Icon(Icons.AutoMirrored.Default.ArrowBack, null) } },
        actions = {
            if (isReadView) {
                IconButton(onClick = onOutlineClicked) { Icon(Icons.Default.Summarize, null) }
            } else {
                IconButton(onClick = onSearchClick) {
                    Icon(if (isSearching) Icons.Default.SearchOff else Icons.Default.Search, null)
                }
                IconButton(onClick = onFolderClicked) {
                    Icon(Icons.Default.Folder, stringResource(R.string.notes_choose_folder))
                }
            }
            DropdownMenuWithDetails(isPinned, onTogglePinned, onAddLabel, onAboutClicked, onShareNote, onSaveNote, onPrintNote, onConvertNote, onCopyNote, onCloneNote, onDelete) }
    )
}

@Composable
fun JournalDetailsTopBar(
    isSearching: Boolean,
    isReadView: Boolean,
    onBackPressed: () -> Unit,
    onOutlineClicked: () -> Unit,
    onReadClick: () -> Unit,
    onEditClick: ()->Unit,
    onDelete: () -> Unit,
    onAddLabel: () -> Unit,
    onSearchClick: () -> Unit,
    onAboutClicked: () -> Unit,
    onShareNote: () -> Unit,
    onSaveNote: () -> Unit,
    onPrintNote: () -> Unit,
    onConvertNote: () ->Unit,
    onCopyNote: () -> Unit,
    onCloneNote: () -> Unit
) {
    CenterAlignedTopAppBar(
        title = {
            Row {
                Box(
                    modifier = Modifier
                        .background(
                            if (!isReadView) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceColorAtElevation(
                                6.dp
                            ),
                            RoundedCornerShape(bottomStart = 32.dp, topStart = 32.dp)
                        )
                        .clip(RoundedCornerShape(bottomStart = 32.dp, topStart = 32.dp))
                        .clickable { onEditClick() }
                        .padding(8.dp)
                ) {
                    Icon(Icons.Default.Edit, null, tint= if(!isReadView) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.width(1.dp))
                Box(
                    modifier = Modifier
                        .background(
                            if (isReadView) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceColorAtElevation(
                                6.dp
                            ),
                            RoundedCornerShape(bottomEnd = 32.dp, topEnd = 32.dp)
                        )
                        .clip(RoundedCornerShape(bottomEnd = 32.dp, topEnd = 32.dp))
                        .clickable { onReadClick() }
                        .padding(8.dp)
                ) { Icon(Icons.Default.RemoveRedEye, null, tint=if(isReadView) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary) }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        navigationIcon = { IconButton(onClick = onBackPressed) { Icon(Icons.AutoMirrored.Default.ArrowBack, null) } },
        actions = {
            if(!isReadView){ IconButton({onSearchClick()}) { Icon(if(isSearching) Icons.Default.SearchOff else Icons.Default.Search, null) } }
            IconButton({onOutlineClicked()}) { Icon(Icons.Default.Summarize, null) }
            JournalDropdownMenu(onAddLabel, onAboutClicked, onShareNote, onSaveNote, onPrintNote, onDelete, onConvertNote, onCopyNote, onCloneNote)
        }
    )
}


@Composable
fun SelectedToolBarRow(
    showDeleteOption: Boolean = true,
    selectionCount: Int,
    isAllSelected: Boolean,
    isAllPinned: Boolean,
    onClear: () -> Unit,
    onDelete: () -> Unit = {},
    onTogglePin: () -> Unit,
    onToggleSelection: () -> Unit,
){
    val shape = if (!showDeleteOption) RoundedCornerShape(bottomEnd = 32.dp, topEnd = 32.dp) else RectangleShape
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClear){
                Icon(
                    Icons.Filled.Clear,
                    null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Text(selectionCount.toString())
        }

        Row(Modifier.padding(end = 8.dp)) {
            Box(
                modifier = Modifier
                    .background(
                        MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp),
                        RoundedCornerShape(bottomStart = 32.dp, topStart = 32.dp)
                    )
                    .clip(RoundedCornerShape(bottomStart = 32.dp, topStart = 32.dp))
                    .clickable { onTogglePin() }
                    .padding(8.dp)
            ) {
                Icon(
                    if(isAllPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                    null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            Spacer(Modifier.width(1.dp))
            Box(
                modifier = Modifier
                    .background(
                        MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp),
                        shape
                    )
                    .clip(shape)
                    .clickable { onToggleSelection() }
                    .padding(8.dp)
            ) {
                Icon(
                    if (isAllSelected) Icons.Default.Deselect else Icons.Default.SelectAll,
                    null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            if (showDeleteOption){
                Spacer(Modifier.width(1.dp))
                Box(Modifier
                    .background(
                        MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp),
                        RoundedCornerShape(bottomEnd = 32.dp, topEnd = 32.dp)
                    )
                    .clip(RoundedCornerShape(bottomEnd = 32.dp, topEnd = 32.dp))
                    .clickable { onDelete() }
                    .padding(8.dp)
                ) {
                    Icon(
                        Icons.Default.DeleteOutline,
                        null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
fun CompactCard(icon: ImageVector, title: String, onClick: () -> Unit){
    Card(
        modifier = Modifier.clip(RoundedCornerShape(50)),
        shape = RoundedCornerShape(50),
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(8.dp),
            contentColor = MaterialTheme.colorScheme.primary
        )
    ) {
        Row(
            Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onClick,
                modifier = Modifier.size(32.dp),
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Icon(
                    icon,
                    null,
                    Modifier.size(18.dp)
                )
            }

            Text(
                title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(end = 8.dp)
                    .widthIn(max = 150.dp),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
            )
        }
    }
}

internal fun Modifier.workspaceContentWidth(): Modifier =
    readableWidth(maxWidth = 1040.dp, compactGutter = 12.dp)

@Composable
fun SpaceTopBar(
    scrollBehavior: TopAppBarScrollBehavior,
    title: String,
    description: String,
    cover: String,
    icon: Int,
    isLocked: Boolean = false,
    onAddCover: () -> Unit,
    onRemoveCover: () -> Unit,
    onEditWorkspace: () -> Unit,
    onBackPressed: () -> Unit,
    onDeleteWorkspace: () -> Unit,
    onToggleLock: () -> Unit
) {
    val hasCover = cover.isNotBlank()
    val hasDescription = description.isNotBlank()
    val density = LocalDensity.current

    val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val windowSize = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
    val wide = with(density) { windowSize.width.toDp() >= 600.dp }
    val coverHeightDp = if (wide) {
        with(density) { windowSize.height.toDp() * 0.42f }.coerceIn(196.dp, 300.dp)
    } else 180.dp
    val coverHeight = coverHeightDp * if (wide) 0.738f else 0.82f
    val toolbarHeight = 48.dp + statusBarHeight

    // Fallback estimate, used only until the real size is measured
    val titleStyle = if (wide) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge
    val bodyStyle = if (wide) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium
    val estimatedTitleSectionDp = 12.dp +
            maxOf(24.dp, with(density) { titleStyle.lineHeight.toDp() }) +
            if (hasDescription) 2.dp + with(density) { bodyStyle.lineHeight.toDp() } else 0.dp

    var measuredTitlePx by remember { mutableIntStateOf(-1) }
    val titleSectionHeightDp =
        if (measuredTitlePx >= 0) with(density) { measuredTitlePx.toDp() }
        else estimatedTitleSectionDp

    // No fudge constants
    val expandedHeightDp = (if (hasCover) coverHeight else toolbarHeight) + titleSectionHeightDp

    val expandedPx = with(density) { expandedHeightDp.toPx() }
    val collapsedPx = with(density) { toolbarHeight.toPx() }

    SideEffect {
        val limit = collapsedPx - expandedPx
        if (scrollBehavior.state.heightOffsetLimit != limit) {
            scrollBehavior.state.heightOffsetLimit = limit
        }
    }

    val fraction            = scrollBehavior.state.collapsedFraction
    val currentHeight       = lerp(expandedHeightDp, toolbarHeight, fraction)
    val coverAlpha          = (1f - fraction * 1.5f).coerceIn(0f, 1f)
    val expandedTitleAlpha  = (1f - fraction * 2f).coerceIn(0f, 1f)
    val collapsedTitleAlpha = ((fraction - 0.5f) * 2f).coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(currentHeight)
            .clipToBounds()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        // ── Cover + title/description stacked flush ───────────────────
        Column(Modifier.fillMaxWidth()) {
            if (hasCover) {
                AsyncImage(
                    model = cover,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(lerp(coverHeight, 0.dp, fraction))
                        .alpha(coverAlpha)
                )
            } else {
                Spacer(Modifier.height(toolbarHeight))
            }

            // Title + description — always visible, fades on scroll
            Box(Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onSizeChanged {
                            measuredTitlePx = it.height
                        }   // must come BEFORE padding/background
                        .alpha(expandedTitleAlpha)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                        .workspaceContentWidth()
                        .padding(vertical = if (wide) 12.dp else 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = title,
                            modifier = Modifier.weight(1f, fill = false),
                            style = titleStyle,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Icon(icons[icon], contentDescription = null)
                    }
                    if (hasDescription) {
                        Text(
                            text = description,
                            style = bodyStyle,
                            fontWeight = FontWeight.Normal,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // ── Toolbar — overlaid, always on top ─────────────────────────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(toolbarHeight)
                .padding(top = statusBarHeight, start = 8.dp, end = 8.dp)
                .align(Alignment.TopStart),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onBackPressed,
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            ) { Icon(Icons.AutoMirrored.Default.ArrowBack, null) }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp)
                    .alpha(collapsedTitleAlpha)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (hasDescription) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.ExtraLight,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            WorkspaceMore(
                isCoverAdded = hasCover,
                isLocked = isLocked,
                onDelete = onDeleteWorkspace,
                onEditDetails = onEditWorkspace,
                onRemoveCover = onRemoveCover,
                onAddCover = onAddCover,
                onToggleLock = onToggleLock
            )
        }
    }
}

sealed class Destination(
    val title: Int,
    val route: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    data object Home : Destination(title = R.string.Home, route = NavRoutes.Workspace.route, selectedIcon = Icons.Filled.Home, unselectedIcon = Icons.Outlined.Home)
    data object Calendar : Destination(title = R.string.combined_calendar_title, route = NavRoutes.Calendar.route, selectedIcon = Icons.Filled.CalendarMonth, unselectedIcon = Icons.Outlined.CalendarMonth)
    data object Search : Destination(title = R.string.calendar_nav_search, route = NavRoutes.Search.route, selectedIcon = Icons.Filled.Search, unselectedIcon = Icons.Outlined.Search)
    data object Settings : Destination(title = R.string.Settings, route = NavRoutes.Settings.route, selectedIcon = Icons.Filled.Settings, unselectedIcon = Icons.Outlined.Settings)
}

@Composable
fun WorkspaceFloatingToolbar(modifier: Modifier = Modifier, navController: FluxNavigator) {
    if (LocalWorkspaceRail.current) return
    val currentDestination = navController.currentRoute
    val showSelectedLabel = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 380
    val navigationItems: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        listOf(Destination.Home, Destination.Search, Destination.Calendar, Destination.Settings).forEach { destination ->
            val selected = currentDestination == destination.route
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .clickable(enabled = !selected) { navController.navigate(destination.route) }
                    .height(48.dp)
                    .padding(horizontal = if (selected && showSelectedLabel) 14.dp else 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    if (selected) destination.selectedIcon else destination.unselectedIcon,
                    contentDescription = if (selected && showSelectedLabel) null else stringResource(destination.title),
                    tint = if (selected) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (selected && showSelectedLabel) {
                    Text(stringResource(destination.title), style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimary)
                }
            }
        }
    }
    if (currentDestination == NavRoutes.Workspace.route) {
        HorizontalFloatingToolbar(
            expanded = true,
            modifier = modifier,
            floatingActionButton = {
                FloatingActionButton(
                    modifier = Modifier.fillMaxSize(),
                    shape = CircleShape,
                    onClick = { navController.navigate(NavRoutes.NewWorkspace.withArgs("")) }
                ) {
                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.create))
                }
            },
            content = navigationItems
        )
    } else {
        HorizontalFloatingToolbar(
            expanded = true,
            modifier = modifier,
            content = navigationItems
        )
    }
}

@Composable
fun SpaceSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onCloseClicked: () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = stringResource(R.string.Search_Here),
    hideCloseWhenEmpty: Boolean = false
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .height(56.dp)
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp))
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton({}){
                Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.width(6.dp))
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = MaterialTheme.colorScheme.onSurface
                ),
                modifier = Modifier.weight(1f).padding(vertical = 2.dp),
                decorationBox = { innerTextField ->
                    if (query.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                    innerTextField()
                }
            )

            if (!hideCloseWhenEmpty || query.isNotEmpty()) IconButton( {
                onCloseClicked()
                onQueryChange("")
            }) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Clear",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
