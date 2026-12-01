package com.example.ui

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.RadioDatabase
import com.example.data.local.RadioStationEntity
import com.example.data.local.ScheduleStatus
import com.example.data.local.ScheduledRecordingEntity
import com.example.data.model.RecordedProgram
import com.example.data.repository.RadioRepository
import com.example.player.RecordingPlayerState
import com.example.player.RecordingsPlaybackController
import com.example.scheduler.RecordingScheduler
import com.example.service.LiveStudioState
import com.example.service.RadioRecordingService
import com.example.service.RadioServiceState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class RadioViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val database = RadioDatabase.getInstance(appContext)
    private val repository = RadioRepository(appContext, database.radioDao())
    private val scheduler = RecordingScheduler(appContext)
    private val recordingsPlayer = RecordingsPlaybackController(appContext)

    val stations: StateFlow<List<RadioStationEntity>> = repository.stations.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = emptyList()
    )

    val schedules: StateFlow<List<ScheduledRecordingEntity>> = repository.schedules.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = emptyList()
    )

    val liveStudioState: StateFlow<LiveStudioState> = RadioServiceState.state

    val recordingPlayerState: StateFlow<RecordingPlayerState> = recordingsPlayer.state

    private val _recordedPrograms = MutableStateFlow<List<RecordedProgram>>(emptyList())
    val recordedPrograms: StateFlow<List<RecordedProgram>> = _recordedPrograms.asStateFlow()

    private val _isLoadingRecordings = MutableStateFlow(false)
    val isLoadingRecordings: StateFlow<Boolean> = _isLoadingRecordings.asStateFlow()

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    init {
        viewModelScope.launch {
            repository.ensurePresetsSeeded()
            refreshRecordings()
        }

        // Automatically refresh recordings list when a recording finishes saving
        viewModelScope.launch {
            liveStudioState.collect { state ->
                val saved = state.lastSavedFileName
                if (!saved.isNullOrBlank()) {
                    RadioServiceState.clearLastSaved()
                    refreshRecordings()
                    _snackbarMessages.tryEmit("Gravação salva: $saved")
                }
                val err = state.errorMessage
                if (!err.isNullOrBlank()) {
                    RadioServiceState.clearError()
                    _snackbarMessages.tryEmit(err)
                }
            }
        }
    }

    fun startListenAndRecord(station: RadioStationEntity) {
        recordingsPlayer.stop()
        RadioRecordingService.startListenAndRecord(
            context = appContext,
            stationId = station.id,
            stationName = station.name,
            stationSubtitle = station.subtitle,
            sourceUrl = station.sourceUrl,
            cachedStreamUrl = station.cachedStreamUrl,
            filePrefix = station.filePrefix
        )
    }

    fun startListenOnly(station: RadioStationEntity) {
        recordingsPlayer.stop()
        RadioRecordingService.startListenOnly(
            context = appContext,
            stationId = station.id,
            stationName = station.name,
            stationSubtitle = station.subtitle,
            sourceUrl = station.sourceUrl,
            cachedStreamUrl = station.cachedStreamUrl,
            filePrefix = station.filePrefix
        )
    }

    fun toggleLocalMute() {
        RadioRecordingService.toggleMute(appContext)
    }

    fun stopLiveSession() {
        RadioRecordingService.stop(appContext)
    }

    fun clearCachedStream(station: RadioStationEntity) {
        viewModelScope.launch {
            repository.updateCachedStreamUrl(station.id, null)
            _snackbarMessages.tryEmit("Cache de stream limpo para ${station.name}. Será redetectado ao iniciar.")
        }
    }

    fun addCustomStation(name: String, subtitle: String, rawUrl: String): String? {
        val cleanName = name.trim()
        val cleanUrl = rawUrl.trim()
        if (cleanName.isBlank()) return "Informe o nome da rádio."
        if (cleanUrl.isBlank()) return "Informe a URL do stream ou site da rádio."
        val normalized = repository.normalizeUrl(cleanUrl)
        if (!normalized.startsWith("http://") && !normalized.startsWith("https://")) {
            return "Informe uma URL válida começando com http:// ou https://"
        }

        viewModelScope.launch {
            repository.addCustomStation(cleanName, subtitle, normalized)
            _snackbarMessages.tryEmit("Rádio \"$cleanName\" adicionada.")
        }
        return null
    }

    fun deleteCustomStation(station: RadioStationEntity) {
        if (station.isPreset) return
        viewModelScope.launch {
            repository.deleteCustomStation(station.id)
            _snackbarMessages.tryEmit("Rádio removida.")
        }
    }

    fun scheduleRecording(
        station: RadioStationEntity,
        startTimeMillis: Long,
        durationMinutes: Int,
        programLabel: String
    ): String? {
        if (startTimeMillis <= System.currentTimeMillis() + 15_000L) {
            return "Escolha um horário pelo menos 1 minuto no futuro."
        }
        if (durationMinutes < 1 || durationMinutes > 480) {
            return "A duração deve estar entre 1 e 480 minutos."
        }

        viewModelScope.launch {
            val entity = ScheduledRecordingEntity(
                stationId = station.id,
                stationName = station.name,
                stationUrl = station.sourceUrl,
                cachedStreamUrl = station.cachedStreamUrl,
                filePrefix = station.filePrefix,
                programLabel = programLabel.trim(),
                startTimeMillis = startTimeMillis,
                durationMinutes = durationMinutes,
                status = ScheduleStatus.PENDING
            )
            val id = repository.insertSchedule(entity)
            scheduler.schedule(entity.copy(id = id))
            _snackbarMessages.tryEmit(
                "Agendado: ${station.filePrefix} em ${FormatUtils.formatDateTime(startTimeMillis)} (${durationMinutes} min)"
            )
        }
        return null
    }

    fun cancelOrDeleteSchedule(schedule: ScheduledRecordingEntity) {
        viewModelScope.launch {
            scheduler.cancel(schedule.id)
            repository.deleteSchedule(schedule.id)
            _snackbarMessages.tryEmit("Agendamento removido.")
        }
    }

    fun refreshRecordings() {
        viewModelScope.launch {
            _isLoadingRecordings.value = true
            _recordedPrograms.value = repository.loadRecordedPrograms()
            _isLoadingRecordings.value = false
        }
    }

    fun playOrToggleRecording(program: RecordedProgram) {
        // Pause or mute live playback if user plays a recorded MP3 while listening
        val live = liveStudioState.value
        if (live.isListening) {
            RadioRecordingService.stop(appContext)
        } else if (live.isRecording && !live.isMuted) {
            RadioRecordingService.toggleMute(appContext)
        }
        recordingsPlayer.playOrToggle(program)
    }

    fun toggleRecordingPlayPause() {
        recordingsPlayer.togglePlayPause()
    }

    fun seekRecordingTo(positionMs: Long) {
        recordingsPlayer.seekTo(positionMs)
    }

    fun rewind15Seconds() {
        recordingsPlayer.skipBy(-15_000L)
    }

    fun forward15Seconds() {
        recordingsPlayer.skipBy(15_000L)
    }

    fun stopRecordingPlayer() {
        recordingsPlayer.stop()
    }

    fun buildShareIntent(program: RecordedProgram): Intent {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "audio/mpeg"
            putExtra(Intent.EXTRA_STREAM, program.contentUri)
            putExtra(Intent.EXTRA_SUBJECT, program.displayName)
            putExtra(Intent.EXTRA_TEXT, "Gravação de rádio: ${program.displayName}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, "Compartilhar gravação MP3")
    }

    fun deleteRecordedProgram(program: RecordedProgram) {
        viewModelScope.launch {
            recordingsPlayer.stopIfPlaying(program)
            val deleted = repository.deleteRecordedProgram(program)
            if (deleted) {
                _snackbarMessages.tryEmit("Arquivo excluído: ${program.displayName}")
                refreshRecordings()
            } else {
                _snackbarMessages.tryEmit("Não foi possível excluir o arquivo.")
            }
        }
    }

    override fun onCleared() {
        recordingsPlayer.release()
        super.onCleared()
    }
}
