/*
 * Copyright (C) 2026 The AviumUI Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.recorder.data

import android.media.MediaRecorder
import android.net.Uri

enum class RecordingFormat(
    val extension: String,
    val mimeType: String,
    val badgeLabel: String,
) {
    M4A(extension = "m4a", mimeType = "audio/mp4", badgeLabel = "M4A"),
    WAV(extension = "wav", mimeType = "audio/wav", badgeLabel = "WAV");

    companion object {
        fun fromStored(value: String?): RecordingFormat =
            entries.firstOrNull { it.name == value } ?: M4A

        fun fromDisplayNameOrMime(displayName: String, mimeType: String): String {
            val lowerName = displayName.lowercase()
            val lowerMime = mimeType.lowercase()
            return when {
                lowerName.endsWith(".wav") || lowerMime.contains("wav") -> "WAV"
                lowerName.endsWith(".m4a") || lowerMime.contains("mp4") || lowerMime.contains("aac") -> "M4A"
                lowerName.endsWith(".ogg") || lowerMime.contains("ogg") -> "OGG"
                lowerName.endsWith(".mp3") || lowerMime.contains("mpeg") -> "MP3"
                else -> "AUDIO"
            }
        }
    }
}

enum class AudioQuality(
    val bitrateBps: Int,
    val sampleRateHz: Int,
) {
    STANDARD(bitrateBps = 128_000, sampleRateHz = 44_100),
    HIGH(bitrateBps = 192_000, sampleRateHz = 44_100),
    STUDIO(bitrateBps = 256_000, sampleRateHz = 48_000);

    companion object {
        fun fromStored(value: String?): AudioQuality =
            entries.firstOrNull { it.name == value } ?: HIGH
    }
}

enum class AudioInputSource(val mediaRecorderSource: Int) {
    DEFAULT(MediaRecorder.AudioSource.MIC),
    VOICE_RECOGNITION(MediaRecorder.AudioSource.VOICE_RECOGNITION),
    UNPROCESSED(MediaRecorder.AudioSource.UNPROCESSED);

    companion object {
        fun fromStored(value: String?): AudioInputSource =
            entries.firstOrNull { it.name == value } ?: DEFAULT
    }
}

data class RecorderSettings(
    val format: RecordingFormat = RecordingFormat.M4A,
    val quality: AudioQuality = AudioQuality.HIGH,
    val audioSource: AudioInputSource = AudioInputSource.DEFAULT,
    val keepScreenOn: Boolean = true,
)

enum class RecordingStatus {
    IDLE,
    RECORDING,
    PAUSED,
}

data class LiveRecordingState(
    val status: RecordingStatus = RecordingStatus.IDLE,
    val elapsedMs: Long = 0L,
    val amplitudes: List<Float> = emptyList(),
    val currentAmplitude: Float = 0f,
    val markers: List<Long> = emptyList(),
    val format: RecordingFormat = RecordingFormat.M4A,
    val quality: AudioQuality = AudioQuality.HIGH,
) {
    val isActive: Boolean
        get() = status == RecordingStatus.RECORDING || status == RecordingStatus.PAUSED
}

data class RecordingMetadata(
    val markers: List<Long> = emptyList(),
    val waveformPeaks: List<Float> = emptyList(),
)

data class RecordingItem(
    val id: Long,
    val contentUri: Uri,
    val displayName: String,
    val title: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateAddedSeconds: Long,
    val mimeType: String,
    val formatLabel: String,
    val markers: List<Long> = emptyList(),
    val waveformPeaks: List<Float> = emptyList(),
) {
    val baseName: String
        get() {
            val dot = displayName.lastIndexOf('.')
            return if (dot > 0) displayName.substring(0, dot) else displayName
        }

    val extensionWithDot: String
        get() {
            val dot = displayName.lastIndexOf('.')
            return if (dot > 0) displayName.substring(dot) else ""
        }
}

data class PlaybackState(
    val activeRecordingId: Long? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val speed: Float = 1.0f,
) {
    val progress: Float
        get() = if (durationMs > 0L) {
            (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}

enum class DateGroup {
    TODAY,
    YESTERDAY,
    EARLIER,
}

data class RecordingGroup(
    val group: DateGroup,
    val items: List<RecordingItem>,
)
