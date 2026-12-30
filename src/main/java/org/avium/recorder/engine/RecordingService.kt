/*
 * Copyright (C) 2026 The AviumUI Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.recorder.engine

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.graphics.drawable.Icon
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.avium.recorder.R
import org.avium.recorder.RecorderActivity
import org.avium.recorder.data.AudioQuality
import org.avium.recorder.data.LiveRecordingState
import org.avium.recorder.data.RecorderSettingsStore
import org.avium.recorder.data.RecordingFormat
import org.avium.recorder.data.RecordingMetadataStore
import org.avium.recorder.data.RecordingRepository
import org.avium.recorder.data.RecordingStatus
import org.avium.recorder.data.TimeFormatters
import java.io.File

sealed interface RecordingServiceEvent {
    data class Saved(val id: Long, val contentUri: Uri, val displayName: String) : RecordingServiceEvent
    data object Discarded : RecordingServiceEvent
    data class Error(val messageResId: Int) : RecordingServiceEvent
}

class RecordingService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var settingsStore: RecorderSettingsStore
    private lateinit var metadataStore: RecordingMetadataStore
    private lateinit var repository: RecordingRepository
    private lateinit var audioManager: AudioManager
    private lateinit var notificationManager: NotificationManager

    private var wakeLock: PowerManager.WakeLock? = null
    private var audioFocusRequest: AudioFocusRequest? = null

    private var mediaRecorder: MediaRecorder? = null
    private var wavRecorder: WavAudioRecorder? = null
    private var currentTempFile: File? = null
    private var currentFormat: RecordingFormat = RecordingFormat.M4A
    private var currentQuality: AudioQuality = AudioQuality.HIGH

    private var accumulatedElapsedMs: Long = 0L
    private var segmentStartRealtimeMs: Long = 0L
    private var lastNotifSecond: Long = -1L
    private var samplingJob: Job? = null
    private var isSavingOrStopping: Boolean = false

    private val rollingAmplitudes = ArrayDeque<Float>(MAX_LIVE_SAMPLES)
    private val allWaveformPeaks = ArrayList<Float>(512)
    private val currentMarkers = mutableListOf<Long>()

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            -> {
                if (_liveState.value.status == RecordingStatus.RECORDING) {
                    pauseRecording()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        settingsStore = RecorderSettingsStore(this)
        metadataStore = RecordingMetadataStore(this)
        repository = RecordingRepository(this, metadataStore)
        audioManager = getSystemService(AudioManager::class.java)
        notificationManager = getSystemService(NotificationManager::class.java)
        ensureNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startRecording()
            ACTION_PAUSE -> pauseRecording()
            ACTION_RESUME -> resumeRecording()
            ACTION_TOGGLE_PAUSE -> {
                when (_liveState.value.status) {
                    RecordingStatus.RECORDING -> pauseRecording()
                    RecordingStatus.PAUSED -> resumeRecording()
                    RecordingStatus.IDLE -> Unit
                }
            }
            ACTION_ADD_MARKER -> addMarker()
            ACTION_SAVE -> saveAndStop()
            ACTION_DISCARD -> discardAndStop()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        samplingJob?.cancel()
        samplingJob = null
        releaseRecorders(discardFile = true)
        abandonAudioFocus()
        releaseWakeLock()
        _liveState.value = LiveRecordingState()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startRecording() {
        if (_liveState.value.isActive || isSavingOrStopping) return

        val hasMicPerm = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMicPerm) {
            _events.tryEmit(RecordingServiceEvent.Error(R.string.snackbar_error_start))
            stopSelf()
            return
        }

        val settings = settingsStore.current()
        currentFormat = settings.format
        currentQuality = settings.quality
        val tempFile = File(
            cacheDir,
            "rec_staging_${System.currentTimeMillis()}.${settings.format.extension}",
        )
        currentTempFile = tempFile

        rollingAmplitudes.clear()
        allWaveformPeaks.clear()
        currentMarkers.clear()
        accumulatedElapsedMs = 0L
        lastNotifSecond = -1L

        val started = runCatching {
            requestAudioFocus()
            acquireWakeLock()

            when (settings.format) {
                RecordingFormat.M4A -> startMediaRecorder(
                    outputFile = tempFile,
                    quality = settings.quality,
                    audioSource = settings.audioSource.mediaRecorderSource,
                )
                RecordingFormat.WAV -> {
                    val wav = WavAudioRecorder(
                        outputFile = tempFile,
                        sampleRateHz = settings.quality.sampleRateHz,
                        audioSource = settings.audioSource.mediaRecorderSource,
                    )
                    wav.start()
                    wavRecorder = wav
                }
            }
            true
        }.getOrElse {
            releaseRecorders(discardFile = true)
            abandonAudioFocus()
            releaseWakeLock()
            false
        }

        if (!started) {
            _liveState.value = LiveRecordingState()
            _events.tryEmit(RecordingServiceEvent.Error(R.string.snackbar_error_start))
            stopSelf()
            return
        }

        segmentStartRealtimeMs = SystemClock.elapsedRealtime()
        _liveState.value = LiveRecordingState(
            status = RecordingStatus.RECORDING,
            elapsedMs = 0L,
            amplitudes = emptyList(),
            currentAmplitude = 0f,
            markers = emptyList(),
            format = currentFormat,
            quality = currentQuality,
        )

        val notif = buildNotification(isPaused = false, elapsedMs = 0L)
        startForeground(
            NOTIFICATION_ID,
            notif,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
        )

        startSamplingTicker()
    }

    private fun startMediaRecorder(
        outputFile: File,
        quality: AudioQuality,
        audioSource: Int,
    ) {
        fun tryCreateAndStart(source: Int): MediaRecorder {
            val recorder = MediaRecorder(this)
            try {
                recorder.setAudioSource(source)
                recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                recorder.setAudioChannels(1)
                recorder.setAudioSamplingRate(quality.sampleRateHz)
                recorder.setAudioEncodingBitRate(quality.bitrateBps)
                recorder.setOutputFile(outputFile.absolutePath)
                recorder.prepare()
                recorder.start()
                return recorder
            } catch (t: Throwable) {
                runCatching { recorder.reset() }
                runCatching { recorder.release() }
                throw t
            }
        }

        mediaRecorder = try {
            tryCreateAndStart(audioSource)
        } catch (_: Throwable) {
            if (audioSource != MediaRecorder.AudioSource.MIC) {
                tryCreateAndStart(MediaRecorder.AudioSource.MIC)
            } else {
                throw IllegalStateException("Failed to start MediaRecorder")
            }
        }
    }

    private fun pauseRecording() {
        if (_liveState.value.status != RecordingStatus.RECORDING || isSavingOrStopping) return
        val elapsedNow = computeElapsedMs()
        val pausedOk = runCatching {
            mediaRecorder?.pause()
            wavRecorder?.pause()
            true
        }.getOrDefault(false)

        if (!pausedOk) return

        accumulatedElapsedMs = elapsedNow
        segmentStartRealtimeMs = 0L
        _liveState.value = _liveState.value.copy(
            status = RecordingStatus.PAUSED,
            elapsedMs = accumulatedElapsedMs,
            currentAmplitude = 0f,
        )
        notificationManager.notify(
            NOTIFICATION_ID,
            buildNotification(isPaused = true, elapsedMs = accumulatedElapsedMs),
        )
    }

    private fun resumeRecording() {
        if (_liveState.value.status != RecordingStatus.PAUSED || isSavingOrStopping) return
        requestAudioFocus()
        val resumedOk = runCatching {
            mediaRecorder?.resume()
            wavRecorder?.resume()
            true
        }.getOrDefault(false)

        if (!resumedOk) return

        segmentStartRealtimeMs = SystemClock.elapsedRealtime()
        _liveState.value = _liveState.value.copy(status = RecordingStatus.RECORDING)
        notificationManager.notify(
            NOTIFICATION_ID,
            buildNotification(isPaused = false, elapsedMs = accumulatedElapsedMs),
        )
    }

    private fun addMarker() {
        if (!_liveState.value.isActive || isSavingOrStopping) return
        val timestampMs = computeElapsedMs()
        val lastMarker = currentMarkers.lastOrNull()
        if (lastMarker != null && kotlin.math.abs(timestampMs - lastMarker) < 500L) {
            return
        }
        currentMarkers.add(timestampMs)
        _liveState.value = _liveState.value.copy(markers = currentMarkers.toList())
    }

    private fun saveAndStop() {
        if (!_liveState.value.isActive || isSavingOrStopping) return
        isSavingOrStopping = true
        samplingJob?.cancel()
        samplingJob = null

        val totalDurationMs = computeElapsedMs().coerceAtLeast(100L)
        val formatToSave = currentFormat
        val markersToSave = currentMarkers.toList()
        val previewPeaks = downsamplePeaks(allWaveformPeaks, PREVIEW_PEAK_COUNT)
        val fileToSave = currentTempFile

        serviceScope.launch {
            try {
                stopRecordersSafely()
                abandonAudioFocus()
                releaseWakeLock()
                _liveState.value = LiveRecordingState()

                val saved = if (fileToSave != null) {
                    repository.saveRecordingToMediaStore(
                        tempFile = fileToSave,
                        format = formatToSave,
                        durationMs = totalDurationMs,
                        markers = markersToSave,
                        waveformPeaks = previewPeaks,
                    )
                } else {
                    null
                }

                if (saved != null) {
                    _events.tryEmit(
                        RecordingServiceEvent.Saved(
                            id = saved.id,
                            contentUri = saved.contentUri,
                            displayName = saved.displayName,
                        ),
                    )
                } else {
                    _events.tryEmit(RecordingServiceEvent.Error(R.string.snackbar_error_save))
                }
            } finally {
                currentTempFile = null
                isSavingOrStopping = false
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun discardAndStop() {
        if (isSavingOrStopping) return
        isSavingOrStopping = true
        samplingJob?.cancel()
        samplingJob = null

        releaseRecorders(discardFile = true)
        abandonAudioFocus()
        releaseWakeLock()
        rollingAmplitudes.clear()
        allWaveformPeaks.clear()
        currentMarkers.clear()
        _liveState.value = LiveRecordingState()
        _events.tryEmit(RecordingServiceEvent.Discarded)
        isSavingOrStopping = false

        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startSamplingTicker() {
        samplingJob?.cancel()
        samplingJob = serviceScope.launch {
            while (isActive) {
                val state = _liveState.value
                if (state.status == RecordingStatus.RECORDING) {
                    val amp = readCurrentAmplitude()
                    val elapsed = computeElapsedMs()
                    if (rollingAmplitudes.size >= MAX_LIVE_SAMPLES) {
                        rollingAmplitudes.removeFirst()
                    }
                    rollingAmplitudes.addLast(amp)
                    allWaveformPeaks.add(amp)

                    _liveState.value = state.copy(
                        elapsedMs = elapsed,
                        currentAmplitude = amp,
                        amplitudes = rollingAmplitudes.toList(),
                    )

                    val sec = elapsed / 1000L
                    if (sec != lastNotifSecond) {
                        lastNotifSecond = sec
                        notificationManager.notify(
                            NOTIFICATION_ID,
                            buildNotification(isPaused = false, elapsedMs = elapsed),
                        )
                    }
                }
                delay(SAMPLE_INTERVAL_MS)
            }
        }
    }

    private fun readCurrentAmplitude(): Float {
        wavRecorder?.let { return it.currentAmplitude }
        val mr = mediaRecorder ?: return 0.05f
        val raw = runCatching { mr.maxAmplitude }.getOrDefault(0)
        return WavAudioRecorder.normalizeAmplitude(raw / 32767.0)
    }

    private fun computeElapsedMs(): Long {
        val status = _liveState.value.status
        return if (status == RecordingStatus.RECORDING && segmentStartRealtimeMs > 0L) {
            accumulatedElapsedMs + (SystemClock.elapsedRealtime() - segmentStartRealtimeMs).coerceAtLeast(0L)
        } else {
            accumulatedElapsedMs
        }
    }

    private fun stopRecordersSafely() {
        mediaRecorder?.let { mr ->
            runCatching { mr.stop() }
            runCatching { mr.reset() }
            runCatching { mr.release() }
        }
        mediaRecorder = null

        wavRecorder?.let { wav ->
            runCatching { wav.stop() }
        }
        wavRecorder = null
    }

    private fun releaseRecorders(discardFile: Boolean) {
        mediaRecorder?.let { mr ->
            runCatching { mr.stop() }
            runCatching { mr.reset() }
            runCatching { mr.release() }
        }
        mediaRecorder = null

        wavRecorder?.let { wav ->
            if (discardFile) {
                runCatching { wav.discard() }
            } else {
                runCatching { wav.stop() }
            }
        }
        wavRecorder = null

        if (discardFile) {
            currentTempFile?.let { f -> runCatching { f.delete() } }
            currentTempFile = null
        }
    }

    private fun requestAudioFocus() {
        abandonAudioFocus()
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener(audioFocusListener)
            .setAcceptsDelayedFocusGain(false)
            .build()
        audioFocusRequest = request
        audioManager.requestAudioFocus(request)
    }

    private fun abandonAudioFocus() {
        audioFocusRequest?.let { req ->
            runCatching { audioManager.abandonAudioFocusRequest(req) }
        }
        audioFocusRequest = null
    }

    private fun acquireWakeLock() {
        releaseWakeLock()
        val pm = getSystemService(PowerManager::class.java) ?: return
        val lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG).apply {
            setReferenceCounted(false)
            acquire(WAKE_LOCK_TIMEOUT_MS)
        }
        wakeLock = lock
    }

    private fun releaseWakeLock() {
        wakeLock?.let { lock ->
            if (lock.isHeld) {
                runCatching { lock.release() }
            }
        }
        wakeLock = null
    }

    private fun ensureNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notif_channel_desc)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun buildNotification(isPaused: Boolean, elapsedMs: Long): Notification {
        val openActivityIntent = Intent(this, RecorderActivity::class.java).apply {
            action = RecorderActivity.ACTION_OPEN_STUDIO
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            REQ_OPEN_STUDIO,
            openActivityIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val toggleIntent = Intent(this, RecordingService::class.java).apply {
            action = if (isPaused) ACTION_RESUME else ACTION_PAUSE
        }
        val togglePendingIntent = PendingIntent.getService(
            this,
            REQ_TOGGLE,
            toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, RecordingService::class.java).apply {
            action = ACTION_SAVE
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            REQ_STOP,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = getString(
            if (isPaused) R.string.notif_title_paused else R.string.notif_title_recording,
        )
        val subtitle = "${TimeFormatters.formatDuration(elapsedMs)} · ${currentFormat.badgeLabel}"

        val toggleAction = Notification.Action.Builder(
            Icon.createWithResource(
                this,
                if (isPaused) R.drawable.ic_notif_play else R.drawable.ic_notif_pause,
            ),
            getString(if (isPaused) R.string.action_resume else R.string.action_pause),
            togglePendingIntent,
        ).build()

        val stopAction = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_notif_stop),
            getString(R.string.action_save),
            stopPendingIntent,
        ).build()

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_mic)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(contentPendingIntent)
            .addAction(toggleAction)
            .addAction(stopAction)
            .build()
    }

    private fun downsamplePeaks(source: List<Float>, targetCount: Int): List<Float> {
        if (source.isEmpty()) return emptyList()
        if (source.size <= targetCount) return source.map { it.coerceIn(0.05f, 1f) }
        val result = ArrayList<Float>(targetCount)
        val bucketSize = source.size.toFloat() / targetCount.toFloat()
        for (i in 0 until targetCount) {
            val start = (i * bucketSize).toInt().coerceIn(0, source.lastIndex)
            val end = ((i + 1) * bucketSize).toInt().coerceIn(start + 1, source.size)
            var peak = 0f
            for (j in start until end) {
                if (source[j] > peak) peak = source[j]
            }
            result.add(peak.coerceIn(0.05f, 1f))
        }
        return result
    }

    companion object {
        private const val CHANNEL_ID = "avium_recorder_channel"
        private const val NOTIFICATION_ID = 4101
        private const val REQ_OPEN_STUDIO = 100
        private const val REQ_TOGGLE = 101
        private const val REQ_STOP = 102
        private const val WAKE_LOCK_TAG = "AviumRecorder::RecordingWakeLock"
        private const val WAKE_LOCK_TIMEOUT_MS = 4L * 60L * 60L * 1000L
        private const val SAMPLE_INTERVAL_MS = 33L
        private const val MAX_LIVE_SAMPLES = 160
        private const val PREVIEW_PEAK_COUNT = 72

        const val ACTION_START = "org.avium.recorder.action.START"
        const val ACTION_PAUSE = "org.avium.recorder.action.PAUSE"
        const val ACTION_RESUME = "org.avium.recorder.action.RESUME"
        const val ACTION_TOGGLE_PAUSE = "org.avium.recorder.action.TOGGLE_PAUSE"
        const val ACTION_ADD_MARKER = "org.avium.recorder.action.ADD_MARKER"
        const val ACTION_SAVE = "org.avium.recorder.action.SAVE"
        const val ACTION_DISCARD = "org.avium.recorder.action.DISCARD"

        private val _liveState = MutableStateFlow(LiveRecordingState())
        val liveState: StateFlow<LiveRecordingState> = _liveState.asStateFlow()

        private val _events = MutableSharedFlow<RecordingServiceEvent>(extraBufferCapacity = 8)
        val events: SharedFlow<RecordingServiceEvent> = _events.asSharedFlow()

        fun sendAction(context: Context, action: String) {
            val intent = Intent(context.applicationContext, RecordingService::class.java).apply {
                this.action = action
            }
            if (action == ACTION_START) {
                ContextCompat.startForegroundService(context.applicationContext, intent)
            } else {
                runCatching { context.applicationContext.startService(intent) }
            }
        }
    }
}
