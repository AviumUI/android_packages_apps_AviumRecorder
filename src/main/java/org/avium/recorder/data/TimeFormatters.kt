/*
 * Copyright (C) 2026 The AviumUI Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.recorder.data

import java.text.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale

object TimeFormatters {
    fun formatStudioTimer(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val totalTenths = safe / 100L
        val tenths = (totalTenths % 10L).toInt()
        val totalSeconds = totalTenths / 10L
        val seconds = (totalSeconds % 60L).toInt()
        val totalMinutes = totalSeconds / 60L
        val minutes = (totalMinutes % 60L).toInt()
        val hours = (totalMinutes / 60L).toInt()
        return if (hours > 0) {
            String.format(Locale.US, "%02d:%02d:%02d.%d", hours, minutes, seconds, tenths)
        } else {
            String.format(Locale.US, "%02d:%02d.%d", minutes, seconds, tenths)
        }
    }

    fun formatDuration(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val totalSeconds = safe / 1000L
        val seconds = (totalSeconds % 60L).toInt()
        val totalMinutes = totalSeconds / 60L
        val minutes = (totalMinutes % 60L).toInt()
        val hours = (totalMinutes / 60L).toInt()
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatFileSize(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1024L -> "$safe B"
            safe < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", safe / 1024.0)
            safe < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
            else -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
        }
    }

    fun formatDateTime(epochSeconds: Long): String {
        if (epochSeconds <= 0L) return ""
        val date = Date(epochSeconds * 1000L)
        return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(date)
    }

    fun formatSpeed(speed: Float): String {
        return if (speed % 1f == 0f) {
            String.format(Locale.US, "%.1fx", speed)
        } else {
            String.format(Locale.US, "%sx", speed.toString().trimEnd('0').trimEnd('.'))
        }
    }

    fun groupRecordingsByDate(items: List<RecordingItem>): List<RecordingGroup> {
        if (items.isEmpty()) return emptyList()
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val yesterday = today.minusDays(1)

        val todayItems = mutableListOf<RecordingItem>()
        val yesterdayItems = mutableListOf<RecordingItem>()
        val earlierItems = mutableListOf<RecordingItem>()

        for (item in items) {
            val itemDate = Instant.ofEpochSecond(item.dateAddedSeconds)
                .atZone(zone)
                .toLocalDate()
            when {
                !itemDate.isBefore(today) -> todayItems.add(item)
                itemDate == yesterday -> yesterdayItems.add(item)
                else -> earlierItems.add(item)
            }
        }

        return buildList {
            if (todayItems.isNotEmpty()) add(RecordingGroup(DateGroup.TODAY, todayItems))
            if (yesterdayItems.isNotEmpty()) add(RecordingGroup(DateGroup.YESTERDAY, yesterdayItems))
            if (earlierItems.isNotEmpty()) add(RecordingGroup(DateGroup.EARLIER, earlierItems))
        }
    }
}
