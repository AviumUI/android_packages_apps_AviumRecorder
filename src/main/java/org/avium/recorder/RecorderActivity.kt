/*
 * Copyright (C) 2026 The AviumUI Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.recorder

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.avium.recorder.ui.RecorderUiEvent
import org.avium.recorder.ui.RecorderViewModel
import org.avium.recorder.ui.screens.RecorderAppRoot
import org.avium.recorder.ui.theme.AviumRecorderTheme

class RecorderActivity : ComponentActivity() {

    private val viewModel: RecorderViewModel by viewModels()
    private var hasAudioPermissionState by mutableStateOf(false)
    private var pendingStartRecordingAfterGrant: Boolean = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val audioGranted = results[Manifest.permission.RECORD_AUDIO] == true || hasRecordAudioPermission()
        hasAudioPermissionState = audioGranted
        if (audioGranted) {
            viewModel.refreshRecordings()
            if (pendingStartRecordingAfterGrant) {
                pendingStartRecordingAfterGrant = false
                viewModel.startRecording()
            }
        } else {
            pendingStartRecordingAfterGrant = false
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        hasAudioPermissionState = hasRecordAudioPermission()
        handleIncomingIntent(intent)

        if (!hasAudioPermissionState) {
            requestRequiredPermissions()
        }

        setContent {
            AviumRecorderTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val liveState by viewModel.liveRecordingState.collectAsStateWithLifecycle()
                val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
                val settings by viewModel.settings.collectAsStateWithLifecycle()
                val snackbarHostState = remember { SnackbarHostState() }

                // Keep screen on reactively while recording if enabled in settings
                val keepOn = settings.keepScreenOn && liveState.isActive
                DisposableEffect(keepOn) {
                    if (keepOn) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                    onDispose {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }

                // Handle back navigation gracefully across selection / search / studio panels
                BackHandler(
                    enabled = uiState.isStudioOpen || uiState.isSelectionMode || uiState.isSearchActive,
                ) {
                    when {
                        uiState.isStudioOpen -> viewModel.closeStudio()
                        uiState.isSelectionMode -> viewModel.clearSelection()
                        uiState.isSearchActive -> viewModel.setSearchActive(false)
                    }
                }

                LaunchedEffect(Unit) {
                    viewModel.uiEvents.collect { event ->
                        when (event) {
                            is RecorderUiEvent.Snackbar -> {
                                val msg = if (event.formatArg != null) {
                                    getString(event.messageResId, event.formatArg)
                                } else {
                                    getString(event.messageResId)
                                }
                                snackbarHostState.showSnackbar(msg)
                            }
                            is RecorderUiEvent.Share -> {
                                val chooser = Intent.createChooser(
                                    event.intent,
                                    getString(R.string.share_chooser_title),
                                )
                                runCatching { startActivity(chooser) }
                            }
                            is RecorderUiEvent.ReturnRecordedUri -> {
                                val resultIntent = Intent().apply {
                                    data = event.uri
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                setResult(Activity.RESULT_OK, resultIntent)
                                finish()
                            }
                        }
                    }
                }

                RecorderAppRoot(
                    uiState = uiState,
                    liveState = liveState,
                    playbackState = playbackState,
                    settings = settings,
                    hasAudioPermission = hasAudioPermissionState,
                    snackbarHostState = snackbarHostState,
                    onRequestAudioPermission = { requestRequiredPermissions() },
                    onOpenAppSettings = { openAppSettings() },
                    onOpenStudio = { viewModel.openStudio() },
                    onCloseStudio = { viewModel.closeStudio() },
                    onStartRecording = { startRecordingWithPermissionCheck() },
                    onTogglePauseRecording = { viewModel.togglePauseRecording() },
                    onAddMarker = { viewModel.addMarker() },
                    onSaveRecording = { viewModel.saveRecording() },
                    onDiscardRecording = { viewModel.discardRecording() },
                    onTogglePlay = { viewModel.togglePlayRecording(it) },
                    onSeekPlayback = { viewModel.seekPlayback(it) },
                    onSkipPlayback = { viewModel.skipPlayback(it) },
                    onCyclePlaybackSpeed = { viewModel.cyclePlaybackSpeed() },
                    onJumpToMarker = { item, ms -> viewModel.jumpToMarker(item, ms) },
                    onSetSearchActive = { viewModel.setSearchActive(it) },
                    onUpdateSearchQuery = { viewModel.updateSearchQuery(it) },
                    onToggleSelection = { viewModel.toggleSelection(it) },
                    onSelectAll = { viewModel.selectAllVisible() },
                    onClearSelection = { viewModel.clearSelection() },
                    onOpenSettings = { viewModel.openSettings() },
                    onCloseSettings = { viewModel.closeSettings() },
                    onUpdateSettings = { viewModel.updateSettings(it) },
                    onRequestRename = { viewModel.requestRename(it) },
                    onDismissRename = { viewModel.dismissRename() },
                    onConfirmRename = { item, name -> viewModel.confirmRename(item, name) },
                    onRequestDelete = { viewModel.requestDelete(it) },
                    onRequestDeleteSelected = { viewModel.requestDeleteSelected() },
                    onDismissDelete = { viewModel.dismissDelete() },
                    onConfirmDelete = { viewModel.confirmDelete() },
                    onShare = { viewModel.shareRecordings(it) },
                    onShareSelected = { viewModel.shareSelected() },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val granted = hasRecordAudioPermission()
        if (granted != hasAudioPermissionState) {
            hasAudioPermissionState = granted
        }
        viewModel.refreshRecordings()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        when (intent?.action) {
            MediaStore.Audio.Media.RECORD_SOUND_ACTION -> {
                viewModel.setReturnResultMode(true)
            }
            ACTION_OPEN_STUDIO -> {
                viewModel.openStudio()
            }
        }
    }

    private fun startRecordingWithPermissionCheck() {
        if (hasRecordAudioPermission()) {
            viewModel.startRecording()
        } else {
            pendingStartRecordingAfterGrant = true
            requestRequiredPermissions()
        }
    }

    private fun requestRequiredPermissions() {
        val toRequest = buildList {
            if (!hasRecordAudioPermission()) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                if (ContextCompat.checkSelfPermission(
                        this@RecorderActivity,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
                if (ContextCompat.checkSelfPermission(
                        this@RecorderActivity,
                        Manifest.permission.READ_MEDIA_AUDIO,
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    add(Manifest.permission.READ_MEDIA_AUDIO)
                }
            }
        }
        if (toRequest.isNotEmpty()) {
            permissionLauncher.launch(toRequest.toTypedArray())
        }
    }

    private fun hasRecordAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED

    private fun openAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null),
        )
        runCatching { startActivity(intent) }
    }

    companion object {
        const val ACTION_OPEN_STUDIO = "org.avium.recorder.action.OPEN_STUDIO"
    }
}
