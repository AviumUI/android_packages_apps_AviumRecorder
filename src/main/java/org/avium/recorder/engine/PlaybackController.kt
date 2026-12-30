/*
 * Copyright (C) 2026 The AviumUI Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.recorder.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.avium.recorder.data.PlaybackState
import org.avium.recorder.data.RecordingItem

class PlaybackController(
    context: Context,
    private val onPlaybackError: () -> Unit,
) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var mediaPlayer: MediaPlayer? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var progressJob: Job? = null
    private var noisyReceiverRegistered: Boolean = false
    private var preparedRecordingId: Long? = null

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                pause()
            }
        }
    }

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            -> pause()
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                runCatching { mediaPlayer?.setVolume(0.25f, 0.25f) }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                runCatching { mediaPlayer?.setVolume(1.0f, 1.0f) }
            }
        }
    }

    fun selectOrToggle(item: RecordingItem) {
        val current = _state.value
        if (current.activeRecordingId == item.id && mediaPlayer != null) {
            if (current.isPlaying) pause() else resume()
            return
        }
        startItem(item, startPositionMs = 0L, autoPlay = true)
    }

    fun selectWithoutPlaying(item: RecordingItem) {
        if (_state.value.activeRecordingId == item.id) return
        startItem(item, startPositionMs = 0L, autoPlay = false)
    }

    fun toggleActivePlayPause() {
        val current = _state.value
        if (current.activeRecordingId == null || mediaPlayer == null) return
        if (current.isPlaying) pause() else resume()
    }

    fun seekTo(positionMs: Long) {
        val mp = mediaPlayer ?: return
        val duration = _state.value.durationMs.coerceAtLeast(1L)
        val clamped = positionMs.coerceIn(0L, duration)
        runCatching { mp.seekTo(clamped.toInt()) }
        _state.value = _state.value.copy(positionMs = clamped)
    }

    fun skipBy(deltaMs: Long) {
        if (mediaPlayer == null) return
        val target = _state.value.positionMs + deltaMs
        seekTo(target)
    }

    fun jumpToMarker(item: RecordingItem, markerMs: Long) {
        if (_state.value.activeRecordingId != item.id || mediaPlayer == null) {
            startItem(item, startPositionMs = markerMs, autoPlay = true)
        } else {
            seekTo(markerMs)
            if (!_state.value.isPlaying) {
                resume()
            }
        }
    }

    fun cycleSpeed() {
        val currentSpeed = _state.value.speed
        val nextSpeed = when {
            currentSpeed < 0.75f -> 1.0f
            currentSpeed < 1.25f -> 1.5f
            currentSpeed < 1.75f -> 2.0f
            else -> 0.5f
        }
        _state.value = _state.value.copy(speed = nextSpeed)
        val mp = mediaPlayer
        if (mp != null && _state.value.isPlaying) {
            applyPlaybackSpeed(mp, nextSpeed)
        }
    }

    fun pause() {
        val mp = mediaPlayer
        if (mp != null && runCatching { mp.isPlaying }.getOrDefault(false)) {
            runCatching { mp.pause() }
        }
        progressJob?.cancel()
        progressJob = null
        unregisterNoisyReceiver()
        abandonAudioFocus()
        _state.value = _state.value.copy(
            isPlaying = false,
            positionMs = runCatching { mp?.currentPosition?.toLong() }.getOrNull()
                ?: _state.value.positionMs,
        )
    }

    fun stopIfActive(ids: Set<Long>) {
        val active = _state.value.activeRecordingId ?: return
        if (active in ids) {
            stop()
        }
    }

    fun stop() {
        progressJob?.cancel()
        progressJob = null
        unregisterNoisyReceiver()
        abandonAudioFocus()
        releaseMediaPlayer()
        preparedRecordingId = null
        _state.value = PlaybackState(speed = _state.value.speed)
    }

    fun release() {
        stop()
        scope.cancel()
    }

    private fun startItem(item: RecordingItem, startPositionMs: Long, autoPlay: Boolean) {
        progressJob?.cancel()
        progressJob = null
        unregisterNoisyReceiver()
        abandonAudioFocus()
        releaseMediaPlayer()

        val speed = _state.value.speed
        val mp = MediaPlayer()
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

        val prepared = runCatching {
            mp.setAudioAttributes(attributes)
            mp.setDataSource(appContext, item.contentUri)
            mp.prepare()
            true
        }.getOrElse {
            runCatching { mp.release() }
            false
        }

        if (!prepared) {
            preparedRecordingId = null
            _state.value = PlaybackState(speed = speed)
            onPlaybackError()
            return
        }

        val actualDuration = mp.duration.toLong().takeIf { it > 0L } ?: item.durationMs
        val clampedStart = startPositionMs.coerceIn(0L, actualDuration.coerceAtLeast(0L))
        if (clampedStart > 0L) {
            runCatching { mp.seekTo(clampedStart.toInt()) }
        }

        mp.setOnCompletionListener {
            progressJob?.cancel()
            progressJob = null
            unregisterNoisyReceiver()
            abandonAudioFocus()
            _state.value = _state.value.copy(
                isPlaying = false,
                positionMs = 0L,
            )
            runCatching { mp.seekTo(0) }
        }

        mp.setOnErrorListener { _, _, _ ->
            stop()
            onPlaybackError()
            true
        }

        mediaPlayer = mp
        preparedRecordingId = item.id
        _state.value = PlaybackState(
            activeRecordingId = item.id,
            isPlaying = false,
            positionMs = clampedStart,
            durationMs = actualDuration,
            speed = speed,
        )

        if (autoPlay) {
            resume()
        }
    }

    private fun resume() {
        val mp = mediaPlayer ?: return
        if (!requestAudioFocus()) return

        registerNoisyReceiver()
        runCatching { mp.setVolume(1.0f, 1.0f) }
        val speed = _state.value.speed
        // Apply playbackParams only when starting playback so paused players never auto-start
        if (speed != 1.0f) {
            applyPlaybackSpeed(mp, speed)
            if (!runCatching { mp.isPlaying }.getOrDefault(false)) {
                runCatching { mp.start() }
            }
        } else {
            runCatching { mp.start() }
            applyPlaybackSpeed(mp, 1.0f)
        }

        _state.value = _state.value.copy(isPlaying = true)
        startProgressTicker()
    }

    private fun applyPlaybackSpeed(mp: MediaPlayer, speed: Float) {
        runCatching {
            val params = mp.playbackParams
            params.speed = speed
            mp.playbackParams = params
        }
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val mp = mediaPlayer ?: break
                val playing = runCatching { mp.isPlaying }.getOrDefault(false)
                if (!playing) break
                val pos = runCatching { mp.currentPosition.toLong() }.getOrDefault(_state.value.positionMs)
                val dur = runCatching { mp.duration.toLong() }.getOrDefault(_state.value.durationMs)
                    .coerceAtLeast(_state.value.durationMs)
                _state.value = _state.value.copy(
                    positionMs = pos.coerceIn(0L, dur.coerceAtLeast(1L)),
                    durationMs = dur,
                )
                delay(33L)
            }
        }
    }

    private fun requestAudioFocus(): Boolean {
        abandonAudioFocus()
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener(audioFocusListener)
            .build()
        audioFocusRequest = request
        return audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonAudioFocus() {
        audioFocusRequest?.let { req ->
            runCatching { audioManager.abandonAudioFocusRequest(req) }
        }
        audioFocusRequest = null
    }

    private fun registerNoisyReceiver() {
        if (noisyReceiverRegistered) return
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        runCatching {
            ContextCompat.registerReceiver(
                appContext,
                becomingNoisyReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            noisyReceiverRegistered = true
        }
    }

    private fun unregisterNoisyReceiver() {
        if (!noisyReceiverRegistered) return
        runCatching { appContext.unregisterReceiver(becomingNoisyReceiver) }
        noisyReceiverRegistered = false
    }

    private fun releaseMediaPlayer() {
        mediaPlayer?.let { mp ->
            runCatching {
                if (mp.isPlaying) mp.stop()
            }
            runCatching { mp.reset() }
            runCatching { mp.release() }
        }
        mediaPlayer = null
    }
}
