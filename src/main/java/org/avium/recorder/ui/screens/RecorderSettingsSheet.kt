/*
 * Copyright (C) 2026 The AviumUI Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.recorder.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TonalToggleButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.avium.recorder.R
import org.avium.recorder.data.AudioInputSource
import org.avium.recorder.data.AudioQuality
import org.avium.recorder.data.RecorderSettings
import org.avium.recorder.data.RecordingFormat

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalLayoutApi::class,
    ExperimentalMaterial3ExpressiveApi::class,
)
@Composable
fun RecorderSettingsSheet(
    settings: RecorderSettings,
    onUpdateSettings: ((RecorderSettings) -> RecorderSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = LocalHapticFeedback.current
    val segmentedColors = ListItemDefaults.segmentedColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding(),
        ) {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
            )

            SettingsSectionHeader(title = stringResource(R.string.settings_section_audio))

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                // Format selection
                SegmentedListItem(
                    shapes = ListItemDefaults.segmentedShapes(index = 0, count = 3),
                    colors = segmentedColors,
                    modifier = Modifier.defaultMinSize(minHeight = 76.dp),
                    supportingContent = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = stringResource(
                                    if (settings.format == RecordingFormat.M4A) {
                                        R.string.settings_format_m4a_desc
                                    } else {
                                        R.string.settings_format_wav_desc
                                    },
                                ),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            val formats = listOf(
                                RecordingFormat.M4A to stringResource(R.string.settings_format_m4a),
                                RecordingFormat.WAV to stringResource(R.string.settings_format_wav),
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                formats.forEachIndexed { idx, (fmt, label) ->
                                    val shapes = if (idx == 0) {
                                        ButtonGroupDefaults.connectedLeadingButtonShapes()
                                    } else {
                                        ButtonGroupDefaults.connectedTrailingButtonShapes()
                                    }
                                    TonalToggleButton(
                                        checked = settings.format == fmt,
                                        onCheckedChange = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onUpdateSettings { it.copy(format = fmt) }
                                        },
                                        shapes = shapes,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelLarge,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                            }
                        }
                    },
                ) {
                    Text(
                        text = stringResource(R.string.settings_format),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }

                // Quality selection
                SegmentedListItem(
                    shapes = ListItemDefaults.segmentedShapes(index = 1, count = 3),
                    colors = segmentedColors,
                    modifier = Modifier.defaultMinSize(minHeight = 76.dp),
                    supportingContent = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            val qualityDescRes = if (settings.format == RecordingFormat.WAV) {
                                if (settings.quality == AudioQuality.STUDIO) {
                                    R.string.settings_quality_wav_48
                                } else {
                                    R.string.settings_quality_wav_44
                                }
                            } else {
                                when (settings.quality) {
                                    AudioQuality.STANDARD -> R.string.settings_quality_standard_desc
                                    AudioQuality.HIGH -> R.string.settings_quality_high_desc
                                    AudioQuality.STUDIO -> R.string.settings_quality_studio_desc
                                }
                            }
                            Text(
                                text = stringResource(qualityDescRes),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            val qualities = listOf(
                                AudioQuality.STANDARD to stringResource(R.string.settings_quality_standard),
                                AudioQuality.HIGH to stringResource(R.string.settings_quality_high),
                                AudioQuality.STUDIO to stringResource(R.string.settings_quality_studio),
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                qualities.forEachIndexed { idx, (quality, label) ->
                                    val shapes = when (idx) {
                                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                        qualities.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                    }
                                    TonalToggleButton(
                                        checked = settings.quality == quality,
                                        onCheckedChange = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onUpdateSettings { it.copy(quality = quality) }
                                        },
                                        shapes = shapes,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelLarge,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                            }
                        }
                    },
                ) {
                    Text(
                        text = stringResource(R.string.settings_quality),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }

                // Audio source selection
                SegmentedListItem(
                    shapes = ListItemDefaults.segmentedShapes(index = 2, count = 3),
                    colors = segmentedColors,
                    modifier = Modifier.defaultMinSize(minHeight = 76.dp),
                    supportingContent = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            val sourceDescRes = when (settings.audioSource) {
                                AudioInputSource.DEFAULT -> R.string.settings_source_default_desc
                                AudioInputSource.VOICE_RECOGNITION -> R.string.settings_source_voice_desc
                                AudioInputSource.UNPROCESSED -> R.string.settings_source_unprocessed_desc
                            }
                            Text(
                                text = stringResource(sourceDescRes),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            val sources = listOf(
                                AudioInputSource.DEFAULT to stringResource(R.string.settings_source_default),
                                AudioInputSource.VOICE_RECOGNITION to stringResource(R.string.settings_source_voice),
                                AudioInputSource.UNPROCESSED to stringResource(R.string.settings_source_unprocessed),
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                sources.forEachIndexed { idx, (source, label) ->
                                    val shapes = when (idx) {
                                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                        sources.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                    }
                                    TonalToggleButton(
                                        checked = settings.audioSource == source,
                                        onCheckedChange = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onUpdateSettings { it.copy(audioSource = source) }
                                        },
                                        shapes = shapes,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelLarge,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                            }
                        }
                    },
                ) {
                    Text(
                        text = stringResource(R.string.settings_source),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }

            SettingsSectionHeader(title = stringResource(R.string.settings_section_behavior))

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                SegmentedListItem(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onUpdateSettings { it.copy(keepScreenOn = !it.keepScreenOn) }
                    },
                    shapes = ListItemDefaults.segmentedShapes(index = 0, count = 2),
                    colors = segmentedColors,
                    modifier = Modifier.defaultMinSize(minHeight = 72.dp),
                    supportingContent = {
                        Text(
                            text = stringResource(R.string.settings_keep_screen_on_desc),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    },
                    trailingContent = {
                        ExpressiveSwitch(
                            checked = settings.keepScreenOn,
                            onCheckedChange = { checked ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onUpdateSettings { it.copy(keepScreenOn = checked) }
                            },
                        )
                    },
                ) {
                    Text(
                        text = stringResource(R.string.settings_keep_screen_on),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }

                SegmentedListItem(
                    shapes = ListItemDefaults.segmentedShapes(index = 1, count = 2),
                    colors = segmentedColors,
                    modifier = Modifier.defaultMinSize(minHeight = 68.dp),
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    supportingContent = {
                        Text(
                            text = stringResource(R.string.settings_storage_path),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    },
                ) {
                    Text(
                        text = stringResource(R.string.settings_storage_location),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SettingsSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLargeEmphasized,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 8.dp, top = 18.dp, bottom = 8.dp),
    )
}

@Composable
private fun ExpressiveSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        thumbContent = {
            Icon(
                imageVector = if (checked) Icons.Rounded.Check else Icons.Rounded.Close,
                contentDescription = null,
                modifier = Modifier.size(SwitchDefaults.IconSize),
                tint = if (checked) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
            )
        },
    )
}
