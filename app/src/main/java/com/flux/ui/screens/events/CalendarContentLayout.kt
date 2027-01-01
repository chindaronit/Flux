package com.flux.ui.screens.events

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.flux.ui.common.readableWidth
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun CalendarContentLayout(
    splitMonth: Boolean,
    selectedDate: LocalDate,
    datePicker: @Composable () -> Unit,
    agenda: LazyListScope.() -> Unit,
) {
    val listState = rememberLazyListState()
    val monthScroll = rememberScrollState()
    BoxWithConstraints(
        Modifier.fillMaxSize().readableWidth(
            maxWidth = if (splitMonth) 1380.dp else 1120.dp,
            compactGutter = 12.dp
        )
    ) {
        val split = splitMonth && maxWidth >= 600.dp
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(if (split) 16.dp else 0.dp)) {
            if (split) {
                Column(
                    Modifier.weight(1f).fillMaxHeight().verticalScroll(monthScroll)
                        .padding(top = 8.dp, bottom = 16.dp)
                ) { datePicker() }

            }
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                state = listState,
                contentPadding = PaddingValues(top = 8.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (split) {
                    item(key = "agenda-date") {
                        Text(
                            selectedDate.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                } else {
                    item(key = "date-picker") { datePicker() }
                }
                agenda()
            }
        }
    }
}
