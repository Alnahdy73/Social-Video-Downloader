package com.smarttech.socialvideodownloader.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.smarttech.socialvideodownloader.domain.model.LibraryMediaItem
import com.smarttech.socialvideodownloader.domain.model.LibraryTab
import com.smarttech.socialvideodownloader.domain.model.LibraryViewMode
import com.smarttech.socialvideodownloader.ui.components.LibrarySearchBar
import com.smarttech.socialvideodownloader.ui.components.MediaGridCard
import com.smarttech.socialvideodownloader.ui.components.MediaListRow
import com.smarttech.socialvideodownloader.ui.components.TopSettingsButton
import com.smarttech.socialvideodownloader.ui.viewmodel.LibraryUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    uiState: LibraryUiState,
    onSelectTab: (LibraryTab) -> Unit,
    onToggleViewMode: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSyncLibrary: () -> Unit,
    onOpenStorageManager: () -> Unit,
    onPlay: (LibraryMediaItem) -> Unit,
    onOpenDetails: (LibraryMediaItem) -> Unit,
    onToggleFavorite: (Long) -> Unit,
    onRename: (LibraryMediaItem) -> Unit,
    onShare: (LibraryMediaItem) -> Unit,
    onRequestDelete: (LibraryMediaItem) -> Unit,
    onOpenSettings: () -> Unit = {}
) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background.copy(alpha = 0.94f),
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                ),
                title = {
                    Text(
                        text = stringResource(R.string.library_title),
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                },
                actions = {
                    IconButton(
                        onClick = onSyncLibrary,
                        enabled = !uiState.isSyncing,
                        modifier = Modifier.testTag("library_refresh_button")
                    ) {
                        if (uiState.isSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.cd_refresh_library)
                            )
                        }
                    }
                    IconButton(
                        onClick = onToggleViewMode,
                        modifier = Modifier.testTag("library_view_mode_button")
                    ) {
                        Icon(
                            imageVector = if (uiState.libraryViewMode == LibraryViewMode.GRID) {
                                Icons.AutoMirrored.Rounded.ViewList
                            } else {
                                Icons.Rounded.GridView
                            },
                            contentDescription = stringResource(
                                if (uiState.libraryViewMode == LibraryViewMode.GRID) {
                                    R.string.cd_view_list
                                } else {
                                    R.string.cd_view_grid
                                }
                            )
                        )
                    }
                    IconButton(
                        onClick = onOpenStorageManager,
                        modifier = Modifier.testTag("library_storage_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Storage,
                            contentDescription = stringResource(R.string.cd_open_storage)
                        )
                    }
                    TopSettingsButton(onClick = onOpenSettings)
                }
            )
        }
    ) { innerPadding ->
        val primaryGlow = MaterialTheme.colorScheme.primary
        val tertiaryGlow = MaterialTheme.colorScheme.tertiary
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawCircle(
                        color = primaryGlow.copy(alpha = 0.06f),
                        radius = size.minDimension * 0.65f,
                        center = Offset(x = size.width * 0.1f, y = size.height * 0.02f)
                    )
                    drawCircle(
                        color = tertiaryGlow.copy(alpha = 0.05f),
                        radius = size.minDimension * 0.45f,
                        center = Offset(x = size.width * 0.94f, y = size.height * 0.35f)
                    )
                }
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 960.dp)
            ) {
                PrimaryTabRow(
                    selectedTabIndex = uiState.libraryTab.ordinal
                ) {
                    Tab(
                        selected = uiState.libraryTab == LibraryTab.VIDEOS,
                        onClick = { onSelectTab(LibraryTab.VIDEOS) },
                        text = { Text(stringResource(R.string.library_tab_videos)) },
                        modifier = Modifier.testTag("library_tab_videos")
                    )
                    Tab(
                        selected = uiState.libraryTab == LibraryTab.AUDIO,
                        onClick = { onSelectTab(LibraryTab.AUDIO) },
                        text = { Text(stringResource(R.string.library_tab_audio)) },
                        modifier = Modifier.testTag("library_tab_audio")
                    )
                    Tab(
                        selected = uiState.libraryTab == LibraryTab.FAVORITES,
                        onClick = { onSelectTab(LibraryTab.FAVORITES) },
                        text = { Text(stringResource(R.string.library_tab_favorites)) },
                        modifier = Modifier.testTag("library_tab_favorites")
                    )
                }

                LibrarySearchBar(
                    query = uiState.librarySearchQuery,
                    onQueryChange = onSearchQueryChange,
                    placeholderText = stringResource(R.string.library_search_hint),
                    testTag = "library_search_input",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )

                if (uiState.libraryItems.isEmpty()) {
                    val isSearching = uiState.librarySearchQuery.isNotBlank()
                    val (icon, titleRes, descRes) = when {
                        isSearching -> Triple(
                            Icons.Rounded.VideoLibrary,
                            R.string.library_empty_search_title,
                            R.string.library_empty_search_desc
                        )
                        uiState.libraryTab == LibraryTab.VIDEOS -> Triple(
                            Icons.Rounded.VideoLibrary,
                            R.string.library_empty_videos_title,
                            R.string.library_empty_videos_desc
                        )
                        uiState.libraryTab == LibraryTab.AUDIO -> Triple(
                            Icons.Rounded.LibraryMusic,
                            R.string.library_empty_audio_title,
                            R.string.library_empty_audio_desc
                        )
                        else -> Triple(
                            Icons.Rounded.StarOutline,
                            R.string.favorites_empty_title,
                            R.string.favorites_empty_desc
                        )
                    }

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
                                imageVector = icon,
                                contentDescription = null,
                                modifier = Modifier.size(56.dp),
                                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                            )
                            Text(
                                text = stringResource(titleRes),
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = stringResource(descRes),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else if (uiState.libraryViewMode == LibraryViewMode.GRID) {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 156.dp),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(
                            items = uiState.libraryItems,
                            key = { it.id }
                        ) { item ->
                            MediaGridCard(
                                item = item,
                                onPlay = { onPlay(item) },
                                onOpenDetails = { onOpenDetails(item) },
                                onToggleFavorite = { onToggleFavorite(item.id) },
                                onRename = { onRename(item) },
                                onShare = { onShare(item) },
                                onDelete = { onRequestDelete(item) }
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(
                            items = uiState.libraryItems,
                            key = { it.id }
                        ) { item ->
                            MediaListRow(
                                item = item,
                                onPlay = { onPlay(item) },
                                onOpenDetails = { onOpenDetails(item) },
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
    }
}
