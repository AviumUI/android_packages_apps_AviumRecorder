/*
 * Copyright (C) 2026 The AviumUI Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.recorder.ui

import android.app.Application
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.avium.recorder.R
import org.avium.recorder.data.LiveRecordingState
import org.avium.recorder.data.PlaybackState
import org.avium.recorder.data.RecorderSettings
import org.avium.recorder.data.RecorderSettingsStore
import org.avium.recorder.data.RecordingGroup
import org.avium.recorder.data.RecordingItem
import org.avium.recorder.data.RecordingMetadataStore
import org.avium.recorder.data.RecordingRepository
import org.avium.recorder.data.TimeFormatters
import org.avium.recorder.engine.PlaybackController
import org.avium.recorder.engine.RecordingService
import org.avium.recorder.engine.RecordingServiceEvent

sealed interface RecorderUiEvent {
    data class Snackbar(val messageResId: Int, val formatArg: Int? = null) : RecorderUiEvent
    data class Share(val intent: Intent) : RecorderUiEvent
    data class ReturnRecordedUri(val uri: Uri) : RecorderUiEvent
}

data class RecorderMainUiState(
    val recordings: List<RecordingItem> = emptyList(),
    val groupedRecordings: List<RecordingGroup> = emptyList(),
    val searchQuery: String = "",
    val isSearchActive: Boolean = false,
    val selectedIds: Set<Long> = emptySet(),
    val isStudioOpen: Boolean = false,
    val isSettingsOpen: Boolean = false,
    val renameTarget: RecordingItem? = null,
    val deleteTargets: List<RecordingItem> = emptyList(),
    val isReturnResultMode: Boolean = false,
) {
    val isSelectionMode: Boolean
        get() = selectedIds.isNotEmpty()
}

class RecorderViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsStore = RecorderSettingsStore(application)
    private val metadataStore = RecordingMetadataStore(application)
    private val repository = RecordingRepository(application, metadataStore)
    private val playbackController = PlaybackController(
        context = application,
        onPlaybackError = {
            _uiEvents.tryEmit(RecorderUiEvent.Snackbar(R.string.snackbar_error_playback))
        },
    )

    private val _allRecordings = MutableStateFlow<List<RecordingItem>>(emptyList())
    private val _searchQuery = MutableStateFlow("")
    private val _isSearchActive = MutableStateFlow(false)
    private val _selectedIds = MutableStateFlow<Set<Long>>(emptySet())
    private val _isStudioOpen = MutableStateFlow(false)
    private val _isSettingsOpen = MutableStateFlow(false)
    private val _renameTarget = MutableStateFlow<RecordingItem?>(null)
    private val _deleteTargets = MutableStateFlow<List<RecordingItem>>(emptyList())
    private val _isReturnResultMode = MutableStateFlow(false)

    private val _uiEvents = MutableSharedFlow<RecorderUiEvent>(extraBufferCapacity = 12)
    val uiEvents: SharedFlow<RecorderUiEvent> = _uiEvents.asSharedFlow()

    val settings: StateFlow<RecorderSettings> = settingsStore.settings
    val liveRecordingState: StateFlow<LiveRecordingState> = RecordingService.liveState
    val playbackState: StateFlow<PlaybackState> = playbackController.state

    private val filteredRecordings = combine(_allRecordings, _searchQuery) { list, query ->
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            list
        } else {
            list.filter { item ->
                item.title.contains(trimmed, ignoreCase = true) ||
                    item.displayName.contains(trimmed, ignoreCase = true) ||
                    item.formatLabel.contains(trimmed, ignoreCase = true)
            }
        }
    }

    val uiState: StateFlow<RecorderMainUiState> = combine(
        filteredRecordings,
        _searchQuery,
        _isSearchActive,
        _selectedIds,
        combine(
            _isStudioOpen,
            _isSettingsOpen,
            _renameTarget,
            _deleteTargets,
            _isReturnResultMode,
        ) { studio, settingsOpen, rename, deleteList, returnMode ->
            PanelFlags(studio, settingsOpen, rename, deleteList, returnMode)
        },
    ) { filtered, query, searchActive, selected, flags ->
        RecorderMainUiState(
            recordings = filtered,
            groupedRecordings = TimeFormatters.groupRecordingsByDate(filtered),
            searchQuery = query,
            isSearchActive = searchActive,
            selectedIds = selected,
            isStudioOpen = flags.isStudioOpen,
            isSettingsOpen = flags.isSettingsOpen,
            renameTarget = flags.renameTarget,
            deleteTargets = flags.deleteTargets,
            isReturnResultMode = flags.isReturnResultMode,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = RecorderMainUiState(),
    )

    private var mediaObserver: ContentObserver? = null
    private var refreshDebounceJob: Job? = null

    init {
        refreshRecordings()
        mediaObserver = repository.registerMediaObserver {
            scheduleDebouncedRefresh()
        }

        viewModelScope.launch {
            RecordingService.events.collect { event ->
                when (event) {
                    is RecordingServiceEvent.Saved -> {
                        _isStudioOpen.value = false
                        refreshRecordings()
                        if (_isReturnResultMode.value) {
                            _uiEvents.tryEmit(RecorderUiEvent.ReturnRecordedUri(event.contentUri))
                        } else {
                            _uiEvents.tryEmit(RecorderUiEvent.Snackbar(R.string.snackbar_saved))
                        }
                    }
                    is RecordingServiceEvent.Discarded -> {
                        _isStudioOpen.value = false
                        _uiEvents.tryEmit(RecorderUiEvent.Snackbar(R.string.snackbar_discarded))
                    }
                    is RecordingServiceEvent.Error -> {
                        _uiEvents.tryEmit(RecorderUiEvent.Snackbar(event.messageResId))
                    }
                }
            }
        }
    }

    override fun onCleared() {
        refreshDebounceJob?.cancel()
        mediaObserver?.let { repository.unregisterMediaObserver(it) }
        mediaObserver = null
        playbackController.release()
        super.onCleared()
    }

    fun setReturnResultMode(enabled: Boolean) {
        _isReturnResultMode.value = enabled
        if (enabled) {
            _isStudioOpen.value = true
        }
    }

    fun refreshRecordings() {
        viewModelScope.launch {
            val loaded = repository.loadRecordings()
            _allRecordings.value = loaded
            val validIds = loaded.map { it.id }.toSet()
            _selectedIds.value = _selectedIds.value.intersect(validIds)
        }
    }

    private fun scheduleDebouncedRefresh() {
        refreshDebounceJob?.cancel()
        refreshDebounceJob = viewModelScope.launch {
            delay(250L)
            refreshRecordings()
        }
    }

    fun openStudio() {
        playbackController.pause()
        _isStudioOpen.value = true
    }

    fun closeStudio() {
        _isStudioOpen.value = false
    }

    fun startRecording() {
        playbackController.pause()
        _isStudioOpen.value = true
        RecordingService.sendAction(getApplication(), RecordingService.ACTION_START)
    }

    fun togglePauseRecording() {
        RecordingService.sendAction(getApplication(), RecordingService.ACTION_TOGGLE_PAUSE)
    }

    fun addMarker() {
        RecordingService.sendAction(getApplication(), RecordingService.ACTION_ADD_MARKER)
    }

    fun saveRecording() {
        RecordingService.sendAction(getApplication(), RecordingService.ACTION_SAVE)
    }

    fun discardRecording() {
        RecordingService.sendAction(getApplication(), RecordingService.ACTION_DISCARD)
    }

    fun togglePlayRecording(item: RecordingItem) {
        if (liveRecordingState.value.isActive) return
        playbackController.selectOrToggle(item)
    }

    fun toggleActivePlayPause() {
        if (liveRecordingState.value.isActive) return
        playbackController.toggleActivePlayPause()
    }

    fun seekPlayback(positionMs: Long) {
        playbackController.seekTo(positionMs)
    }

    fun skipPlayback(deltaMs: Long) {
        playbackController.skipBy(deltaMs)
    }

    fun cyclePlaybackSpeed() {
        playbackController.cycleSpeed()
    }

    fun jumpToMarker(item: RecordingItem, markerMs: Long) {
        if (liveRecordingState.value.isActive) return
        playbackController.jumpToMarker(item, markerMs)
    }

    fun setSearchActive(active: Boolean) {
        _isSearchActive.value = active
        if (!active) {
            _searchQuery.value = ""
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun toggleSelection(id: Long) {
        val current = _selectedIds.value
        _selectedIds.value = if (id in current) current - id else current + id
    }

    fun selectAllVisible() {
        val visibleIds = uiState.value.recordings.map { it.id }.toSet()
        _selectedIds.value = if (_selectedIds.value.size == visibleIds.size) {
            emptySet()
        } else {
            visibleIds
        }
    }

    fun clearSelection() {
        _selectedIds.value = emptySet()
    }

    fun openSettings() {
        _isSettingsOpen.value = true
    }

    fun closeSettings() {
        _isSettingsOpen.value = false
    }

    fun updateSettings(transform: (RecorderSettings) -> RecorderSettings) {
        settingsStore.update(transform)
    }

    fun requestRename(item: RecordingItem) {
        _renameTarget.value = item
    }

    fun dismissRename() {
        _renameTarget.value = null
    }

    fun confirmRename(item: RecordingItem, newBaseName: String) {
        _renameTarget.value = null
        viewModelScope.launch {
            val ok = repository.renameRecording(item, newBaseName)
            if (ok) {
                refreshRecordings()
                _uiEvents.tryEmit(RecorderUiEvent.Snackbar(R.string.snackbar_renamed))
            } else {
                _uiEvents.tryEmit(RecorderUiEvent.Snackbar(R.string.snackbar_rename_failed))
            }
        }
    }

    fun requestDelete(items: List<RecordingItem>) {
        if (items.isNotEmpty()) {
            _deleteTargets.value = items
        }
    }

    fun requestDeleteSelected() {
        val ids = _selectedIds.value
        val targets = _allRecordings.value.filter { it.id in ids }
        requestDelete(targets)
    }

    fun dismissDelete() {
        _deleteTargets.value = emptyList()
    }

    fun confirmDelete() {
        val targets = _deleteTargets.value
        _deleteTargets.value = emptyList()
        if (targets.isEmpty()) return

        val targetIds = targets.map { it.id }.toSet()
        playbackController.stopIfActive(targetIds)

        viewModelScope.launch {
            val deleted = repository.deleteRecordings(targets)
            _selectedIds.value = _selectedIds.value - targetIds
            refreshRecordings()
            if (deleted == 1) {
                _uiEvents.tryEmit(RecorderUiEvent.Snackbar(R.string.snackbar_deleted))
            } else if (deleted > 1) {
                _uiEvents.tryEmit(
                    RecorderUiEvent.Snackbar(R.string.snackbar_deleted_multi, deleted),
                )
            }
        }
    }

    fun shareRecordings(items: List<RecordingItem>) {
        val intent = repository.createShareIntent(items) ?: return
        _uiEvents.tryEmit(RecorderUiEvent.Share(intent))
    }

    fun shareSelected() {
        val ids = _selectedIds.value
        val targets = _allRecordings.value.filter { it.id in ids }
        shareRecordings(targets)
    }

    private data class PanelFlags(
        val isStudioOpen: Boolean,
        val isSettingsOpen: Boolean,
        val renameTarget: RecordingItem?,
        val deleteTargets: List<RecordingItem>,
        val isReturnResultMode: Boolean,
    )
}
