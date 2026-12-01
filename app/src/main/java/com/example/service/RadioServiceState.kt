package com.example.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class StudioPhase {
    IDLE,
    EXTRACTING,
    CONNECTING,
    LISTENING,
    RECORDING
}

data class LiveStudioState(
    val phase: StudioPhase = StudioPhase.IDLE,
    val activeStationId: Long? = null,
    val stationName: String = "",
    val stationSubtitle: String = "",
    val sourceUrl: String = "",
    val resolvedStreamUrl: String? = null,
    val isMuted: Boolean = false,
    val isBuffering: Boolean = false,
    val elapsedSeconds: Long = 0L,
    val bytesWritten: Long = 0L,
    val currentFileName: String? = null,
    val scheduledEndTimeMillis: Long? = null,
    val lastSavedFileName: String? = null,
    val errorMessage: String? = null
) {
    val isRecording: Boolean get() = phase == StudioPhase.RECORDING
    val isListening: Boolean get() = phase == StudioPhase.LISTENING
    val isBusy: Boolean get() = phase != StudioPhase.IDLE
    val sizeMegabytes: Double get() = bytesWritten / (1024.0 * 1024.0)
}

object RadioServiceState {
    private val _state = MutableStateFlow(LiveStudioState())
    val state: StateFlow<LiveStudioState> = _state.asStateFlow()

    fun update(transform: (LiveStudioState) -> LiveStudioState) {
        _state.update(transform)
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    fun clearLastSaved() {
        _state.update { it.copy(lastSavedFileName = null) }
    }
}
