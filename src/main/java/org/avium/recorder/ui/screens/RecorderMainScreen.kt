/*
 * Copyright (C) 2026 The AviumUI Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.recorder.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicNone
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.avium.recorder.R
import org.avium.recorder.data.DateGroup
import org.avium.recorder.data.LiveRecordingState
import org.avium.recorder.data.PlaybackState
import org.avium.recorder.data.RecorderSettings
import org.avium.recorder.data.RecordingItem
import org.avium.recorder.data.RecordingStatus
import org.avium.recorder.data.TimeFormatters
import org.avium.recorder.ui.RecorderMainUiState
import org.avium.recorder.ui.components.PlaybackWaveformScrubber

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RecorderAppRoot(
    uiState: RecorderMainUiState,
    liveState: LiveRecordingState,
    playbackState: PlaybackState,
    settings: RecorderSettings,
    hasAudioPermission: Boolean,
    snackbarHostState: SnackbarHostState,
    onRequestAudioPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenStudio: () -> Unit,
    onCloseStudio: () -> Unit,
    onStartRecording: () -> Unit,
    onTogglePauseRecording: () -> Unit,
    onAddMarker: () -> Unit,
    onSaveRecording: () -> Unit,
    onDiscardRecording: () -> Unit,
    onTogglePlay: (RecordingItem) -> Unit,
    onSeekPlayback: (Long) -> Unit,
    onSkipPlayback: (Long) -> Unit,
    onCyclePlaybackSpeed: () -> Unit,
    onJumpToMarker: (RecordingItem, Long) -> Unit,
    onSetSearchActive: (Boolean) -> Unit,
    onUpdateSearchQuery: (String) -> Unit,
    onToggleSelection: (Long) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onOpenSettings: () -> Unit,
    onCloseSettings: () -> Unit,
    onUpdateSettings: ((RecorderSettings) -> RecorderSettings) -> Unit,
    onRequestRename: (RecordingItem) -> Unit,
    onDismissRename: () -> Unit,
    onConfirmRename: (RecordingItem, String) -> Unit,
    onRequestDelete: (List<RecordingItem>) -> Unit,
    onRequestDeleteSelected: () -> Unit,
    onDismissDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    onShare: (List<RecordingItem>) -> Unit,
    onShareSelected: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.navigationBarsPadding(),
                )
            },
            topBar = {
                RecorderTopBar(
                    uiState = uiState,
                    onSetSearchActive = onSetSearchActive,
                    onUpdateSearchQuery = onUpdateSearchQuery,
                    onOpenSettings = onOpenSettings,
                    onClearSelection = onClearSelection,
                    onSelectAll = onSelectAll,
                    onShareSelected = onShareSelected,
                    onDeleteSelected = onRequestDeleteSelected,
                )
            },
            floatingActionButton = {
                if (hasAudioPermission && !uiState.isSelectionMode && !uiState.isStudioOpen) {
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (liveState.isActive) {
                                onOpenStudio()
                            } else {
                                onStartRecording()
                            }
                        },
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                        shadowElevation = 6.dp,
                        modifier = Modifier.navigationBarsPadding(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = if (liveState.isActive) Icons.Rounded.GraphicEq else Icons.Rounded.Mic,
                                contentDescription = stringResource(R.string.action_record),
                                modifier = Modifier.size(24.dp),
                            )
                            Text(
                                text = if (liveState.isActive) {
                                    TimeFormatters.formatDuration(liveState.elapsedMs)
                                } else {
                                    stringResource(R.string.action_record)
                                },
                                style = MaterialTheme.typography.titleMediumEmphasized,
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                // Minimized active recording banner
                AnimatedVisibility(
                    visible = liveState.isActive && !uiState.isStudioOpen,
                    enter = expandVertically(spring(stiffness = 380f)) + fadeIn(),
                    exit = shrinkVertically(spring(stiffness = 380f)) + fadeOut(),
                ) {
                    LiveRecordingMiniBanner(
                        liveState = liveState,
                        onClick = onOpenStudio,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }

                when {
                    !hasAudioPermission -> {
                        PermissionRationaleContent(
                            onGrantPermission = onRequestAudioPermission,
                            onOpenAppSettings = onOpenAppSettings,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    uiState.groupedRecordings.isEmpty() -> {
                        EmptyRecordingsContent(
                            isSearching = uiState.isSearchActive && uiState.searchQuery.isNotBlank(),
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 6.dp,
                                bottom = 112.dp,
                            ),
                        ) {
                            uiState.groupedRecordings.forEach { section ->
                                item(key = "header_${section.group.name}") {
                                    val headerRes = when (section.group) {
                                        DateGroup.TODAY -> R.string.section_today
                                        DateGroup.YESTERDAY -> R.string.section_yesterday
                                        DateGroup.EARLIER -> R.string.section_earlier
                                    }
                                    Text(
                                        text = stringResource(headerRes),
                                        style = MaterialTheme.typography.labelLargeEmphasized,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(
                                            start = 10.dp,
                                            top = 14.dp,
                                            bottom = 8.dp,
                                        ),
                                    )
                                }

                                itemsIndexed(
                                    items = section.items,
                                    key = { _, item -> item.id },
                                ) { idx, item ->
                                    val isSelected = item.id in uiState.selectedIds
                                    val isActivePlayback = playbackState.activeRecordingId == item.id
                                    val shape = groupedCardShape(idx, section.items.size)

                                    RecordingCardItem(
                                        item = item,
                                        shape = shape,
                                        isSelectionMode = uiState.isSelectionMode,
                                        isSelected = isSelected,
                                        isActivePlayback = isActivePlayback,
                                        playbackState = playbackState,
                                        onClick = {
                                            if (uiState.isSelectionMode) {
                                                onToggleSelection(item.id)
                                            } else {
                                                onTogglePlay(item)
                                            }
                                        },
                                        onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onToggleSelection(item.id)
                                        },
                                        onSeek = onSeekPlayback,
                                        onSkip = onSkipPlayback,
                                        onCycleSpeed = onCyclePlaybackSpeed,
                                        onJumpToMarker = { markerMs -> onJumpToMarker(item, markerMs) },
                                        onRename = { onRequestRename(item) },
                                        onShare = { onShare(listOf(item)) },
                                        onDelete = { onRequestDelete(listOf(item)) },
                                    )
                                    if (idx < section.items.lastIndex) {
                                        Spacer(modifier = Modifier.height(3.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Full-height Expressive Recording Studio overlay
        AnimatedVisibility(
            visible = uiState.isStudioOpen && hasAudioPermission,
            enter = slideInVertically(
                initialOffsetY = { it / 2 },
                animationSpec = spring(dampingRatio = 0.84f, stiffness = 340f),
            ) + fadeIn(),
            exit = slideOutVertically(
                targetOffsetY = { it / 2 },
                animationSpec = spring(dampingRatio = 0.9f, stiffness = 400f),
            ) + fadeOut(),
        ) {
            RecordingStudioPanel(
                liveState = liveState,
                settings = settings,
                onCollapse = onCloseStudio,
                onOpenSettings = onOpenSettings,
                onStartRecording = onStartRecording,
                onTogglePause = onTogglePauseRecording,
                onAddMarker = onAddMarker,
                onSave = onSaveRecording,
                onDiscard = onDiscardRecording,
            )
        }
    }

    if (uiState.isSettingsOpen) {
        RecorderSettingsSheet(
            settings = settings,
            onUpdateSettings = onUpdateSettings,
            onDismiss = onCloseSettings,
        )
    }

    uiState.renameTarget?.let { target ->
        RenameRecordingDialog(
            item = target,
            onConfirm = { newName -> onConfirmRename(target, newName) },
            onDismiss = onDismissRename,
        )
    }

    if (uiState.deleteTargets.isNotEmpty()) {
        DeleteConfirmationDialog(
            count = uiState.deleteTargets.size,
            onConfirm = onConfirmDelete,
            onDismiss = onDismissDelete,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RecorderTopBar(
    uiState: RecorderMainUiState,
    onSetSearchActive: (Boolean) -> Unit,
    onUpdateSearchQuery: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onClearSelection: () -> Unit,
    onSelectAll: () -> Unit,
    onShareSelected: () -> Unit,
    onDeleteSelected: () -> Unit,
) {
    val barMode = when {
        uiState.isSelectionMode -> 2
        uiState.isSearchActive -> 1
        else -> 0
    }

    Surface(
        color = if (uiState.isSelectionMode) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        AnimatedContent(
            targetState = barMode,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "topBarMode",
            modifier = Modifier
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) { mode ->
            when (mode) {
                2 -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onClearSelection) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.action_close),
                            )
                        }
                        Text(
                            text = stringResource(R.string.selected_count, uiState.selectedIds.size),
                            style = MaterialTheme.typography.titleLargeEmphasized,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 6.dp),
                        )
                        IconButton(onClick = onSelectAll) {
                            Icon(
                                imageVector = Icons.Rounded.SelectAll,
                                contentDescription = stringResource(R.string.action_select_all),
                            )
                        }
                        IconButton(onClick = onShareSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = stringResource(R.string.action_share),
                            )
                        }
                        IconButton(onClick = onDeleteSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = stringResource(R.string.action_delete),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
                1 -> {
                    OutlinedTextField(
                        value = uiState.searchQuery,
                        onValueChange = onUpdateSearchQuery,
                        placeholder = {
                            Text(text = stringResource(R.string.search_placeholder))
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(28.dp),
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                            )
                        },
                        trailingIcon = {
                            IconButton(onClick = { onSetSearchActive(false) }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.action_close),
                                )
                            }
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                else -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineLargeEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 6.dp),
                        )
                        FilledTonalIconButton(
                            onClick = { onSetSearchActive(true) },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = stringResource(R.string.action_search),
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        FilledTonalIconButton(
                            onClick = onOpenSettings,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = stringResource(R.string.action_settings),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RecordingCardItem(
    item: RecordingItem,
    shape: RoundedCornerShape,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    isActivePlayback: Boolean,
    playbackState: PlaybackState,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onSeek: (Long) -> Unit,
    onSkip: (Long) -> Unit,
    onCycleSpeed: () -> Unit,
    onJumpToMarker: (Long) -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    val containerColor = when {
        isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        isActivePlayback -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> MaterialTheme.colorScheme.surfaceContainer
    }

    Surface(
        shape = shape,
        color = containerColor,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Play/Pause or Selection icon badge
                Surface(
                    shape = CircleShape,
                    color = when {
                        isSelected -> MaterialTheme.colorScheme.primary
                        isActivePlayback && playbackState.isPlaying -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                    contentColor = when {
                        isSelected -> MaterialTheme.colorScheme.onPrimary
                        isActivePlayback && playbackState.isPlaying -> MaterialTheme.colorScheme.onPrimary
                        else -> MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        val icon = when {
                            isSelected -> Icons.Rounded.CheckCircle
                            isActivePlayback && playbackState.isPlaying -> Icons.Rounded.Pause
                            else -> Icons.Rounded.PlayArrow
                        }
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Text(
                                text = item.formatLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        Text(
                            text = "${TimeFormatters.formatFileSize(item.sizeBytes)} · ${TimeFormatters.formatDateTime(item.dateAddedSeconds)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = TimeFormatters.formatDuration(
                            if (isActivePlayback && playbackState.durationMs > 0L) {
                                playbackState.durationMs
                            } else {
                                item.durationMs
                            },
                        ),
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = if (isActivePlayback) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                    if (item.markers.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Bookmark,
                                contentDescription = null,
                                modifier = Modifier.size(12.dp),
                                tint = MaterialTheme.colorScheme.tertiary,
                            )
                            Text(
                                text = item.markers.size.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                    }
                }

                if (!isSelectionMode) {
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = stringResource(R.string.action_more),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_rename)) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Edit, contentDescription = null)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onRename()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_share)) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Share, contentDescription = null)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onShare()
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(R.string.action_delete),
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onDelete()
                                },
                            )
                        }
                    }
                }
            }

            // Expandable inline Expressive Playback Deck
            AnimatedVisibility(
                visible = isActivePlayback && !isSelectionMode,
                enter = expandVertically(spring(dampingRatio = 0.82f, stiffness = 360f)) + fadeIn(),
                exit = shrinkVertically(spring(stiffness = 400f)) + fadeOut(),
            ) {
                val effectiveDuration = playbackState.durationMs.takeIf { it > 0L } ?: item.durationMs
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp),
                ) {
                    PlaybackWaveformScrubber(
                        recordingId = item.id,
                        waveformPeaks = item.waveformPeaks,
                        progress = playbackState.progress,
                        durationMs = effectiveDuration,
                        markers = item.markers,
                        onSeekFraction = { frac ->
                            val targetMs = (frac * effectiveDuration.toFloat()).toLong()
                            onSeek(targetMs)
                        },
                        height = 54.dp,
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = TimeFormatters.formatDuration(playbackState.positionMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = TimeFormatters.formatDuration(effectiveDuration),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Playback transport controls: Speed | -10s | Play/Pause | +10s | Share
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilledTonalButton(
                            onClick = onCycleSpeed,
                            shapes = ButtonDefaults.shapes(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.height(36.dp),
                        ) {
                            Text(
                                text = TimeFormatters.formatSpeed(playbackState.speed),
                                style = MaterialTheme.typography.labelLargeEmphasized,
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            IconButton(onClick = { onSkip(-10_000L) }) {
                                Icon(
                                    imageVector = Icons.Rounded.Replay10,
                                    contentDescription = stringResource(R.string.action_skip_back_10s),
                                )
                            }

                            Surface(
                                onClick = onClick,
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(width = 64.dp, height = 44.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (playbackState.isPlaying) {
                                            Icons.Rounded.Pause
                                        } else {
                                            Icons.Rounded.PlayArrow
                                        },
                                        contentDescription = stringResource(
                                            if (playbackState.isPlaying) R.string.action_pause else R.string.action_play,
                                        ),
                                        modifier = Modifier.size(26.dp),
                                    )
                                }
                            }

                            IconButton(onClick = { onSkip(10_000L) }) {
                                Icon(
                                    imageVector = Icons.Rounded.Forward10,
                                    contentDescription = stringResource(R.string.action_skip_forward_10s),
                                )
                            }
                        }

                        IconButton(onClick = onShare) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = stringResource(R.string.action_share),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    // Clickable bookmark marker chips
                    if (item.markers.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            itemsIndexed(item.markers) { mIdx, markerMs ->
                                AssistChip(
                                    onClick = { onJumpToMarker(markerMs) },
                                    label = {
                                        Text(
                                            text = "#${mIdx + 1} · ${TimeFormatters.formatDuration(markerMs)}",
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Bookmark,
                                            contentDescription = null,
                                            modifier = Modifier.size(AssistChipDefaults.IconSize),
                                            tint = MaterialTheme.colorScheme.tertiary,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveRecordingMiniBanner(
    liveState: LiveRecordingState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isRecording = liveState.status == RecordingStatus.RECORDING
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (isRecording) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.tertiaryContainer
        },
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(
                        if (isRecording) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.tertiary
                        },
                    ),
            )
            Text(
                text = stringResource(
                    if (isRecording) R.string.live_banner_recording else R.string.live_banner_paused,
                ),
                style = MaterialTheme.typography.labelLarge,
                color = if (isRecording) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onTertiaryContainer
                },
                modifier = Modifier.weight(1f),
            )
            Text(
                text = TimeFormatters.formatDuration(liveState.elapsedMs),
                style = MaterialTheme.typography.titleSmall,
                color = if (isRecording) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onTertiaryContainer
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PermissionRationaleContent(
    onGrantPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.size(72.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(34.dp),
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
                Text(
                    text = stringResource(R.string.permission_title),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.permission_rationale),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.permission_denied_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(24.dp))
                Button(
                    onClick = onGrantPermission,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = stringResource(R.string.action_grant_permission))
                }
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(onClick = onOpenAppSettings) {
                    Text(text = stringResource(R.string.action_open_settings))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EmptyRecordingsContent(
    isSearching: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.size(84.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (isSearching) Icons.Rounded.Search else Icons.Rounded.MicNone,
                    contentDescription = null,
                    modifier = Modifier.size(38.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = stringResource(if (isSearching) R.string.search_empty_title else R.string.empty_title),
            style = MaterialTheme.typography.titleLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(if (isSearching) R.string.search_empty_subtitle else R.string.empty_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(80.dp))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RenameRecordingDialog(
    item: RecordingItem,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember(item.id) { mutableStateOf(item.baseName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.dialog_rename_title)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text(text = stringResource(R.string.dialog_rename_hint)) },
                suffix = {
                    if (item.extensionWithDot.isNotEmpty()) {
                        Text(
                            text = item.extensionWithDot,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(text) },
                enabled = text.isNotBlank(),
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(text = stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DeleteConfirmationDialog(
    count: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (count <= 1) {
                    stringResource(R.string.dialog_delete_title)
                } else {
                    stringResource(R.string.dialog_delete_multi_title, count)
                },
            )
        },
        text = {
            Text(text = stringResource(R.string.dialog_delete_message))
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) {
                Text(text = stringResource(R.string.action_delete))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel))
            }
        },
    )
}

private fun groupedCardShape(index: Int, count: Int): RoundedCornerShape {
    val outer = 22.dp
    val inner = 6.dp
    return when {
        count <= 1 -> RoundedCornerShape(outer)
        index == 0 -> RoundedCornerShape(
            topStart = outer,
            topEnd = outer,
            bottomStart = inner,
            bottomEnd = inner,
        )
        index == count - 1 -> RoundedCornerShape(
            topStart = inner,
            topEnd = inner,
            bottomStart = outer,
            bottomEnd = outer,
        )
        else -> RoundedCornerShape(inner)
    }
}
