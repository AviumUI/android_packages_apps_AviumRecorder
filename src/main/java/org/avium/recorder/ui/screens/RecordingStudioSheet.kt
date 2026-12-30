/*
 * Copyright (C) 2026 The AviumUI Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.recorder.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.avium.recorder.R
import org.avium.recorder.data.LiveRecordingState
import org.avium.recorder.data.RecorderSettings
import org.avium.recorder.data.RecordingFormat
import org.avium.recorder.data.RecordingStatus
import org.avium.recorder.data.TimeFormatters
import org.avium.recorder.ui.components.LiveRecordingWaveform

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RecordingStudioPanel(
    liveState: LiveRecordingState,
    settings: RecorderSettings,
    onCollapse: () -> Unit,
    onOpenSettings: () -> Unit,
    onStartRecording: () -> Unit,
    onTogglePause: () -> Unit,
    onAddMarker: () -> Unit,
    onSave: () -> Unit,
    onDiscard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    var showDiscardConfirm by remember { mutableStateOf(false) }

    val isRecording = liveState.status == RecordingStatus.RECORDING
    val isPaused = liveState.status == RecordingStatus.PAUSED
    val isActive = liveState.isActive

    val activeFormat = if (isActive) liveState.format else settings.format
    val activeQuality = if (isActive) liveState.quality else settings.quality
    val qualityLabel = if (activeFormat == RecordingFormat.WAV) {
        "${activeQuality.sampleRateHz / 1000} kHz PCM"
    } else {
        "${activeQuality.bitrateBps / 1000} kbps"
    }

    val pulseTransition = rememberInfiniteTransition(label = "recDotPulse")
    val dotAlpha by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "recDotAlpha",
    )

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                FilledTonalIconButton(
                    onClick = onCollapse,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.studio_collapse),
                    )
                }

                // Live status + format pill
                Surface(
                    shape = CircleShape,
                    color = if (isRecording) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .alpha(if (isRecording) dotAlpha else 1f)
                                .clip(CircleShape)
                                .background(
                                    when (liveState.status) {
                                        RecordingStatus.RECORDING -> MaterialTheme.colorScheme.error
                                        RecordingStatus.PAUSED -> MaterialTheme.colorScheme.tertiary
                                        RecordingStatus.IDLE -> MaterialTheme.colorScheme.outline
                                    },
                                ),
                        )
                        val statusText = when (liveState.status) {
                            RecordingStatus.RECORDING -> stringResource(R.string.status_recording)
                            RecordingStatus.PAUSED -> stringResource(R.string.status_paused)
                            RecordingStatus.IDLE -> stringResource(R.string.status_ready)
                        }
                        Text(
                            text = "$statusText · ${activeFormat.badgeLabel} · $qualityLabel",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isRecording) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }

                IconButton(
                    onClick = onOpenSettings,
                    enabled = !isActive,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = stringResource(R.string.action_settings),
                        tint = if (isActive) {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }

            Spacer(modifier = Modifier.weight(0.55f))

            // Huge expressive tabular timer
            Text(
                text = TimeFormatters.formatStudioTimer(liveState.elapsedMs),
                style = MaterialTheme.typography.displayLargeEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Marker summary pill
            if (liveState.markers.isNotEmpty()) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bookmark,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                        Text(
                            text = stringResource(R.string.studio_markers_count, liveState.markers.size),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(24.dp))
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Waveform studio surface card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp, horizontal = 12.dp),
                ) {
                    LiveRecordingWaveform(
                        amplitudes = liveState.amplitudes,
                        currentAmplitude = liveState.currentAmplitude,
                        elapsedMs = liveState.elapsedMs,
                        markers = liveState.markers,
                        isRecording = isRecording,
                        height = 164.dp,
                    )
                }
            }

            // Recent live markers strip
            if (liveState.markers.isNotEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp),
                ) {
                    itemsIndexed(liveState.markers.reversed()) { revIdx, markerMs ->
                        val number = liveState.markers.size - revIdx
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Bookmark,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.tertiary,
                                )
                                Text(
                                    text = "#$number ${TimeFormatters.formatDuration(markerMs)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // Mark button row (visible while active)
            if (isActive) {
                FilledTonalButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onAddMarker()
                    },
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    ),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BookmarkAdd,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_mark),
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
                }
                Spacer(modifier = Modifier.height(22.dp))
            }

            // Expressive bottom transport deck
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 28.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Discard button
                Box(
                    modifier = Modifier.size(60.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isActive) {
                        FilledTonalIconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (liveState.elapsedMs >= 3_000L) {
                                    showDiscardConfirm = true
                                } else {
                                    onDiscard()
                                }
                            },
                            modifier = Modifier.size(56.dp),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.error,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.action_discard),
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                }

                // Morphing Record / Pause / Resume Squircle FAB
                val fabCorner by animateDpAsState(
                    targetValue = when {
                        isRecording -> 24.dp
                        isPaused -> 36.dp
                        else -> 44.dp
                    },
                    animationSpec = spring(dampingRatio = 0.68f, stiffness = 360f),
                    label = "fabCornerMorph",
                )
                val fabContainerColor by animateColorAsState(
                    targetValue = when {
                        isRecording -> MaterialTheme.colorScheme.error
                        isPaused -> MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.error
                    },
                    animationSpec = spring(stiffness = 380f),
                    label = "fabColorMorph",
                )
                val fabContentColor by animateColorAsState(
                    targetValue = when {
                        isRecording -> MaterialTheme.colorScheme.onError
                        isPaused -> MaterialTheme.colorScheme.onPrimaryContainer
                        else -> MaterialTheme.colorScheme.onError
                    },
                    animationSpec = spring(stiffness = 380f),
                    label = "fabContentColorMorph",
                )

                Surface(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (isActive) {
                            onTogglePause()
                        } else {
                            onStartRecording()
                        }
                    },
                    shape = RoundedCornerShape(fabCorner),
                    color = fabContainerColor,
                    contentColor = fabContentColor,
                    shadowElevation = 4.dp,
                    modifier = Modifier.size(88.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        AnimatedContent(
                            targetState = liveState.status,
                            transitionSpec = {
                                (scaleIn(spring(stiffness = 450f)) + fadeIn()) togetherWith
                                    (scaleOut(spring(stiffness = 450f)) + fadeOut())
                            },
                            label = "studioPrimaryIcon",
                        ) { status ->
                            val icon = when (status) {
                                RecordingStatus.RECORDING -> Icons.Rounded.Pause
                                RecordingStatus.PAUSED -> Icons.Rounded.PlayArrow
                                RecordingStatus.IDLE -> Icons.Rounded.Mic
                            }
                            val cd = when (status) {
                                RecordingStatus.RECORDING -> stringResource(R.string.action_pause)
                                RecordingStatus.PAUSED -> stringResource(R.string.action_resume)
                                RecordingStatus.IDLE -> stringResource(R.string.action_record)
                            }
                            Icon(
                                imageVector = icon,
                                contentDescription = cd,
                                modifier = Modifier.size(38.dp),
                            )
                        }
                    }
                }

                // Save / Done button
                Box(
                    modifier = Modifier.size(60.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isActive) {
                        FilledTonalIconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onSave()
                            },
                            modifier = Modifier.size(56.dp),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Done,
                                contentDescription = stringResource(R.string.action_save),
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = {
                Text(text = stringResource(R.string.studio_discard_title))
            },
            text = {
                Text(text = stringResource(R.string.studio_discard_message))
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDiscardConfirm = false
                        onDiscard()
                    },
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(text = stringResource(R.string.action_discard))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirm = false }) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            },
        )
    }
}
