/*
 * Copyright (C) 2026 The AviumUI Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.recorder.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class RecorderSettingsStore(context: Context) {
    private val prefs: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<RecorderSettings> = _settings.asStateFlow()

    fun current(): RecorderSettings = readSettings()

    fun update(transform: (RecorderSettings) -> RecorderSettings) {
        val next = transform(_settings.value)
        prefs.edit()
            .putString(KEY_FORMAT, next.format.name)
            .putString(KEY_QUALITY, next.quality.name)
            .putString(KEY_AUDIO_SOURCE, next.audioSource.name)
            .putBoolean(KEY_KEEP_SCREEN_ON, next.keepScreenOn)
            .apply()
        _settings.value = next
    }

    private fun readSettings(): RecorderSettings = RecorderSettings(
        format = RecordingFormat.fromStored(prefs.getString(KEY_FORMAT, null)),
        quality = AudioQuality.fromStored(prefs.getString(KEY_QUALITY, null)),
        audioSource = AudioInputSource.fromStored(prefs.getString(KEY_AUDIO_SOURCE, null)),
        keepScreenOn = prefs.getBoolean(KEY_KEEP_SCREEN_ON, true),
    )

    companion object {
        private const val PREFS_NAME = "avium_recorder_settings"
        private const val KEY_FORMAT = "recording_format"
        private const val KEY_QUALITY = "audio_quality"
        private const val KEY_AUDIO_SOURCE = "audio_source"
        private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
    }
}
