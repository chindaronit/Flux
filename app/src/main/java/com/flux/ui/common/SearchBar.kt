package com.flux.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.dp
import com.flux.R

@Composable
fun GeneralSearchBar(
    textFieldState: TextFieldState,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    onLeadingIconClicked: () -> Unit = {},
    onTrailingIconClicked: () -> Unit = {},
    onAddClicked: (() -> Unit)? = null,
    onSearch: (String) -> Unit,
    onCloseClicked: () -> Unit,
) {
    val query = textFieldState.text.toString()
    val keyboardController = LocalSoftwareKeyboardController.current

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { isTraversalGroup = true }) {
        GeneralSearchInputField(
            query = query,
            modifier = Modifier.align(Alignment.TopCenter)
                .readableWidth(maxWidth = 1060.dp, compactGutter = 12.dp)
                .fillMaxWidth()
                .wrapContentHeight()
                .semantics { traversalIndex = 0f },
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            onQueryChange = {
                textFieldState.edit { replace(0, length, it) }
                onSearch(it)
            },
            onSearch = {
                keyboardController?.hide()
                onSearch(it)
            },
            onSearchClosed = {
                textFieldState.edit { replace(0, length, "") }
                onCloseClicked()
                onSearch("")
            },
            onAddClicked = onAddClicked,
            onLeadingIconClicked = onLeadingIconClicked,
            onTrailingIconClicked = onTrailingIconClicked,
        )
    }
}

@Composable
private fun GeneralSearchInputField(
    query: String,
    modifier: Modifier,
    leadingIcon: ImageVector?,
    trailingIcon: ImageVector?,
    onQueryChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    onSearchClosed: () -> Unit,
    onAddClicked: (() -> Unit)? = null,
    onLeadingIconClicked: () -> Unit = {},
    onTrailingIconClicked: () -> Unit = {}
) {
    TextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier,
        singleLine = true,
        shape = CircleShape,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch(query) }),
        placeholder = { Text(stringResource(R.string.Search_Here)) },
        leadingIcon = leadingIcon?.let {
            {
                IconButton(onClick = onLeadingIconClicked) {
                    Icon(
                        imageVector = it,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        trailingIcon = {
            Row {
                if (query.isNotBlank()) CloseButton(onSearchClosed)
                trailingIcon?.let {
                    IconButton(onClick = onTrailingIconClicked) {
                        Icon(
                            imageVector = it,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                onAddClicked?.let { onAdd ->
                    IconButton(onClick = onAdd) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Add",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        },
        colors = TextFieldDefaults.colors(
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp),
            focusedContainerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp),
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
    )
}