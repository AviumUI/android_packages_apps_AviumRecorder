/*
 * Copyright (C) 2026 The AviumUI Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.recorder.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sin

/**
 * Live 30 Hz scrolling Canvas waveform for the Recording Studio.
 * Displays smooth rounded amplitude bars, subtle center axis, active coral playhead,
 * and vertical bookmark marker flags synced to the rolling time window.
 */
@Composable
fun LiveRecordingWaveform(
    amplitudes: List<Float>,
    currentAmplitude: Float,
    elapsedMs: Long,
    markers: List<Long>,
    isRecording: Boolean,
    modifier: Modifier = Modifier,
    height: Dp = 156.dp,
) {
    val activeBarColor = if (isRecording) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.secondary
    }
    val tailBarColor = MaterialTheme.colorScheme.primaryContainer
    val baselineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val playheadColor = MaterialTheme.colorScheme.error
    val markerColor = MaterialTheme.colorScheme.tertiary

    val smoothLevel by animateFloatAsState(
        targetValue = if (isRecording) currentAmplitude.coerceIn(0.05f, 1f) else 0.06f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "liveAmplitudeSpring",
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
    ) {
        val w = size.width
        val h = size.height
        val centerY = h / 2f
        val maxHalfHeight = (h * 0.44f).coerceAtLeast(12f)
        val minHalfHeight = 3.dp.toPx()

        // Subtle horizontal center baseline
        drawLine(
            color = baselineColor,
            start = Offset(0f, centerY),
            end = Offset(w, centerY),
            strokeWidth = 1.dp.toPx(),
            cap = StrokeCap.Round,
        )

        val barWidth = 3.5.dp.toPx()
        val barGap = 3.5.dp.toPx()
        val step = barWidth + barGap
        val playheadX = w * 0.86f
        val visibleSlots = ((playheadX - 8.dp.toPx()) / step).toInt().coerceAtLeast(12)

        // Draw subtle guide dots ahead of playhead
        var futureX = playheadX + step * 1.5f
        while (futureX < w - barWidth) {
            drawCircle(
                color = baselineColor.copy(alpha = 0.5f),
                radius = 1.5.dp.toPx(),
                center = Offset(futureX, centerY),
            )
            futureX += step * 1.6f
        }

        val sampleCount = amplitudes.size
        val displayCount = minOf(sampleCount, visibleSlots)

        for (i in 0 until displayCount) {
            val sampleIndex = sampleCount - 1 - i
            val rawAmp = if (i == 0) smoothLevel else amplitudes[sampleIndex].coerceIn(0.04f, 1f)
            val x = playheadX - (i + 1) * step
            if (x < 0f) break

            val halfH = (minHalfHeight + rawAmp * (maxHalfHeight - minHalfHeight))
            val ageFraction = (i.toFloat() / visibleSlots.toFloat()).coerceIn(0f, 1f)
            val barColor = if (ageFraction < 0.25f) {
                activeBarColor
            } else {
                lerpColor(activeBarColor, tailBarColor, ((ageFraction - 0.25f) / 0.75f) * 0.55f)
            }

            drawRoundRect(
                color = barColor,
                topLeft = Offset(x, centerY - halfH),
                size = Size(barWidth, halfH * 2f),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }

        // Draw bookmark marker flags that fall inside the visible time window (~33ms per sample)
        val windowDurationMs = visibleSlots * 33L
        if (windowDurationMs > 0L && elapsedMs > 0L) {
            val flagRadius = 4.dp.toPx()
            for (markerMs in markers) {
                val ageMs = elapsedMs - markerMs
                if (ageMs in 0L..windowDurationMs) {
                    val x = playheadX - (ageMs.toFloat() / 33f) * step
                    if (x >= 4.dp.toPx() && x <= playheadX) {
                        drawLine(
                            color = markerColor.copy(alpha = 0.85f),
                            start = Offset(x, 12.dp.toPx()),
                            end = Offset(x, h - 10.dp.toPx()),
                            strokeWidth = 1.5.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                        // Small expressive flag pennant at top
                        val pennant = Path().apply {
                            moveTo(x, 4.dp.toPx())
                            lineTo(x + 9.dp.toPx(), 8.dp.toPx())
                            lineTo(x, 13.dp.toPx())
                            close()
                        }
                        drawPath(path = pennant, color = markerColor)
                        drawCircle(
                            color = markerColor,
                            radius = flagRadius * 0.55f,
                            center = Offset(x, h - 10.dp.toPx()),
                        )
                    }
                }
            }
        }

        // Active playhead vertical needle + pulsing glow cap
        val needleAlpha = if (isRecording) 0.95f else 0.45f
        drawLine(
            color = playheadColor.copy(alpha = needleAlpha),
            start = Offset(playheadX, 6.dp.toPx()),
            end = Offset(playheadX, h - 6.dp.toPx()),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawCircle(
            color = playheadColor.copy(alpha = needleAlpha * 0.24f),
            radius = (5.dp.toPx() + smoothLevel * 5.dp.toPx()),
            center = Offset(playheadX, centerY),
        )
        drawCircle(
            color = playheadColor.copy(alpha = needleAlpha),
            radius = 3.5.dp.toPx(),
            center = Offset(playheadX, centerY),
        )
    }
}

/**
 * Interactive waveform playback scrubber with direct tap and horizontal drag-to-seek,
 * played vs unplayed color contrast, and visual bookmark marker ticks.
 */
@Composable
fun PlaybackWaveformScrubber(
    recordingId: Long,
    waveformPeaks: List<Float>,
    progress: Float,
    durationMs: Long,
    markers: List<Long>,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 56.dp,
) {
    val playedColor = MaterialTheme.colorScheme.primary
    val unplayedColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
    val thumbColor = MaterialTheme.colorScheme.primary
    val markerColor = MaterialTheme.colorScheme.tertiary

    // Generate deterministic visually balanced waveform bars if legacy recording has no stored peaks
    val bars = remember(recordingId, waveformPeaks) {
        if (waveformPeaks.size >= 16) {
            waveformPeaks
        } else {
            generateFallbackPeaks(recordingId, count = 56)
        }
    }

    val clampedProgress = progress.coerceIn(0f, 1f)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .pointerInput(recordingId, durationMs) {
                detectTapGestures { offset ->
                    val fraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                    onSeekFraction(fraction)
                }
            }
            .pointerInput(recordingId, durationMs) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val fraction = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                    onSeekFraction(fraction)
                }
            },
    ) {
        val w = size.width
        val h = size.height
        val centerY = h / 2f
        val barCount = bars.size.coerceAtLeast(1)
        val slotWidth = w / barCount
        val barWidth = (slotWidth * 0.56f).coerceIn(2.dp.toPx(), 4.5.dp.toPx())
        val maxHalf = h * 0.42f
        val minHalf = 3.dp.toPx()

        for (i in 0 until barCount) {
            val barFraction = (i + 0.5f) / barCount.toFloat()
            val x = i * slotWidth + (slotWidth - barWidth) / 2f
            val amp = bars[i].coerceIn(0.08f, 1f)
            val halfH = minHalf + amp * (maxHalf - minHalf)
            val color = if (barFraction <= clampedProgress) playedColor else unplayedColor

            drawRoundRect(
                color = color,
                topLeft = Offset(x, centerY - halfH),
                size = Size(barWidth, halfH * 2f),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }

        // Bookmark marker dots along the top edge
        if (durationMs > 0L && markers.isNotEmpty()) {
            for (markerMs in markers) {
                val frac = (markerMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                val mx = frac * w
                drawLine(
                    color = markerColor.copy(alpha = 0.7f),
                    start = Offset(mx, 4.dp.toPx()),
                    end = Offset(mx, h - 4.dp.toPx()),
                    strokeWidth = 1.5.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawCircle(
                    color = markerColor,
                    radius = 3.dp.toPx(),
                    center = Offset(mx, 4.dp.toPx()),
                )
            }
        }

        // Scrubber playhead handle
        val headX = (clampedProgress * w).coerceIn(2.dp.toPx(), w - 2.dp.toPx())
        drawLine(
            color = thumbColor,
            start = Offset(headX, 2.dp.toPx()),
            end = Offset(headX, h - 2.dp.toPx()),
            strokeWidth = 2.5.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}

private fun generateFallbackPeaks(seed: Long, count: Int): List<Float> {
    val base = (abs(seed) % 997L).toFloat()
    return List(count) { idx ->
        val t = idx.toFloat() / count.toFloat()
        val wave1 = abs(sin((idx * 0.42f + base * 0.13f).toDouble())).toFloat()
        val wave2 = abs(sin((idx * 1.17f + base * 0.37f).toDouble())).toFloat()
        val envelope = sin(t * Math.PI).toFloat().coerceIn(0.25f, 1f)
        (0.14f + (wave1 * 0.55f + wave2 * 0.45f) * 0.76f * envelope).coerceIn(0.12f, 0.95f)
    }
}

private fun lerpColor(start: Color, stop: Color, fraction: Float): Color {
    val f = fraction.coerceIn(0f, 1f)
    return Color(
        red = start.red + (stop.red - start.red) * f,
        green = start.green + (stop.green - start.green) * f,
        blue = start.blue + (stop.blue - start.blue) * f,
        alpha = start.alpha + (stop.alpha - start.alpha) * f,
    )
}
