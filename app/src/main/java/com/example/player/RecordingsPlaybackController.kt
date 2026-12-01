package com.example.player

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.data.model.RecordedProgram
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class RecordingPlayerState(
    val activeProgram: RecordedProgram? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L
)

class RecordingsPlaybackController(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var player: ExoPlayer? = null
    private var progressJob: Job? = null

    private val _state = MutableStateFlow(RecordingPlayerState())
    val state: StateFlow<RecordingPlayerState> = _state.asStateFlow()

    private fun ensurePlayer(): ExoPlayer {
        player?.let { return it }
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        return ExoPlayer.Builder(appContext)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .also { exo ->
                exo.addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        _state.update { it.copy(isPlaying = isPlaying) }
                        if (isPlaying) startProgressPolling() else stopProgressPolling()
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        val dur = exo.duration.takeIf { it > 0L } ?: _state.value.durationMs
                        if (playbackState == Player.STATE_ENDED) {
                            exo.seekTo(0L)
                            exo.pause()
                            _state.update {
                                it.copy(isPlaying = false, positionMs = 0L, durationMs = dur)
                            }
                        } else {
                            _state.update {
                                it.copy(
                                    positionMs = exo.currentPosition.coerceAtLeast(0L),
                                    durationMs = dur
                                )
                            }
                        }
                    }
                })
                player = exo
            }
    }

    fun playOrToggle(program: RecordedProgram) {
        val exo = ensurePlayer()
        val current = _state.value.activeProgram
        if (current != null && current.contentUri == program.contentUri) {
            if (exo.isPlaying) {
                exo.pause()
            } else {
                exo.play()
            }
            return
        }

        _state.update {
            RecordingPlayerState(
                activeProgram = program,
                isPlaying = true,
                positionMs = 0L,
                durationMs = program.durationMs.coerceAtLeast(0L)
            )
        }
        exo.setMediaItem(MediaItem.fromUri(program.contentUri))
        exo.prepare()
        exo.play()
        startProgressPolling()
    }

    fun togglePlayPause() {
        val exo = player ?: return
        if (exo.isPlaying) exo.pause() else exo.play()
    }

    fun seekTo(positionMs: Long) {
        val exo = player ?: return
        val maxDur = exo.duration.takeIf { it > 0L } ?: _state.value.durationMs
        val clamped = positionMs.coerceIn(0L, maxDur.coerceAtLeast(0L))
        exo.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
    }

    fun skipBy(deltaMs: Long) {
        val exo = player ?: return
        val maxDur = exo.duration.takeIf { it > 0L } ?: _state.value.durationMs
        val target = (exo.currentPosition + deltaMs).coerceIn(0L, maxDur.coerceAtLeast(0L))
        exo.seekTo(target)
        _state.update { it.copy(positionMs = target) }
    }

    fun stopIfPlaying(program: RecordedProgram) {
        if (_state.value.activeProgram?.contentUri == program.contentUri) {
            stop()
        }
    }

    fun stop() {
        stopProgressPolling()
        player?.stop()
        _state.value = RecordingPlayerState()
    }

    private fun startProgressPolling() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val exo = player ?: break
                val dur = exo.duration.takeIf { it > 0L } ?: _state.value.durationMs
                _state.update {
                    it.copy(
                        positionMs = exo.currentPosition.coerceAtLeast(0L),
                        durationMs = dur,
                        isPlaying = exo.isPlaying
                    )
                }
                delay(250L)
            }
        }
    }

    private fun stopProgressPolling() {
        progressJob?.cancel()
        progressJob = null
    }

    fun release() {
        stopProgressPolling()
        runCatching {
            player?.stop()
            player?.release()
        }
        player = null
        scope.cancel()
    }
}
