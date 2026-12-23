package com.smarttech.socialvideodownloader.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.smarttech.socialvideodownloader.domain.model.LibraryFilter
import com.smarttech.socialvideodownloader.domain.model.LibraryMediaItem
import com.smarttech.socialvideodownloader.domain.model.LibrarySort
import com.smarttech.socialvideodownloader.ui.components.HistoryItemCard
import com.smarttech.socialvideodownloader.ui.components.LibrarySearchBar
import com.smarttech.socialvideodownloader.ui.viewmodel.LibraryUiState

@Composable
fun DownloadHistoryContent(
    uiState: LibraryUiState,
    onSearchQueryChange: (String) -> Unit,
    onSelectFilter: (LibraryFilter) -> Unit,
    onSelectSort: (LibrarySort) -> Unit,
    onClearCompletedHistory: () -> Unit,
    onOpenDetails: (LibraryMediaItem) -> Unit,
    onPlay: (LibraryMediaItem) -> Unit,
    onToggleFavorite: (Long) -> Unit,
    onRename: (LibraryMediaItem) -> Unit,
    onShare: (LibraryMediaItem) -> Unit,
    onRequestDelete: (LibraryMediaItem) -> Unit,
    modifier: Modifier = Modifier
) {
    var sortMenuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            LibrarySearchBar(
                query = uiState.historySearchQuery,
                onQueryChange = onSearchQueryChange,
                placeholderText = stringResource(R.string.history_search_hint),
                testTag = "history_search_input",
                modifier = Modifier.weight(1f)
            )
            Box {
                IconButton(
                    onClick = { sortMenuExpanded = true },
                    modifier = Modifier.testTag("history_sort_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Sort,
                        contentDescription = stringResource(R.string.cd_sort_menu)
                    )
                }
                DropdownMenu(
                    expanded = sortMenuExpanded,
                    onDismissRequest = { sortMenuExpanded = false }
                ) {
                    LibrarySort.entries.forEach { sort ->
                        val labelRes = when (sort) {
                            LibrarySort.NEWEST -> R.string.sort_newest
                            LibrarySort.OLDEST -> R.string.sort_oldest
                            LibrarySort.LARGEST -> R.string.sort_largest
                            LibrarySort.SMALLEST -> R.string.sort_smallest
                            LibrarySort.ALPHABETICAL -> R.string.sort_alphabetical
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(labelRes)) },
                            leadingIcon = {
                                RadioButton(
                                    selected = uiState.historySort == sort,
                                    onClick = null
                                )
                            },
                            onClick = {
                                sortMenuExpanded = false
                                onSelectSort(sort)
                            }
                        )
                    }
                }
            }
            if (uiState.allItems.any { it.isCompleted }) {
                IconButton(
                    onClick = onClearCompletedHistory,
                    modifier = Modifier.testTag("history_clear_completed_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteSweep,
                        contentDescription = stringResource(R.string.action_clear_history)
                    )
                }
            }
        }

        // Filter chips (All, Videos, Audio, Completed, Failed, Favorites)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                LibraryFilter.ALL to R.string.filter_all,
                LibraryFilter.VIDEOS to R.string.filter_videos,
                LibraryFilter.AUDIO to R.string.filter_audio,
                LibraryFilter.COMPLETED to R.string.filter_completed,
                LibraryFilter.FAILED to R.string.filter_failed,
                LibraryFilter.FAVORITES to R.string.filter_favorites
            ).forEach { (filter, labelRes) ->
                FilterChip(
                    selected = uiState.historyFilter == filter,
                    onClick = { onSelectFilter(filter) },
                    label = { Text(stringResource(labelRes)) },
                    modifier = Modifier.testTag("history_filter_${filter.name.lowercase()}")
                )
            }
        }

        if (uiState.historyItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        modifier = Modifier.size(52.dp),
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                    )
                    Text(
                        text = stringResource(
                            if (uiState.historySearchQuery.isNotBlank() || uiState.historyFilter != LibraryFilter.ALL) {
                                R.string.library_empty_search_title
                            } else {
                                R.string.history_empty_title
                            }
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = stringResource(
                            if (uiState.historySearchQuery.isNotBlank() || uiState.historyFilter != LibraryFilter.ALL) {
                                R.string.library_empty_search_desc
                            } else {
                                R.string.history_empty_desc
                            }
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(
                    items = uiState.historyItems,
                    key = { it.id }
                ) { item ->
                    HistoryItemCard(
                        item = item,
                        onClick = { onOpenDetails(item) },
                        onPlay = { onPlay(item) },
                        onToggleFavorite = { onToggleFavorite(item.id) },
                        onRename = { onRename(item) },
                        onShare = { onShare(item) },
                        onDelete = { onRequestDelete(item) }
                    )
                }
            }
        }
    }
}
