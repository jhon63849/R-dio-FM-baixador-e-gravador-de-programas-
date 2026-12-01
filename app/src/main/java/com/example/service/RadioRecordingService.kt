package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.example.MainActivity
import com.example.R
import com.example.data.local.RadioDatabase
import com.example.data.local.ScheduleStatus
import com.example.data.repository.RadioRepository
import com.example.stream.StreamRecorderEngine
import com.example.stream.StreamUrlExtractor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.Locale
import java.util.concurrent.TimeUnit

class RadioRecordingService : Service() {

    companion object {
        const val CHANNEL_ID = "radio_gravador_live_channel"
        const val NOTIFICATION_ID = 9873

        const val ACTION_START_RECORD_AND_LISTEN = "com.example.action.START_RECORD_AND_LISTEN"
        const val ACTION_START_LISTEN_ONLY = "com.example.action.START_LISTEN_ONLY"
        const val ACTION_TOGGLE_MUTE = "com.example.action.TOGGLE_MUTE"
        const val ACTION_STOP = "com.example.action.STOP"

        const val EXTRA_STATION_ID = "extra_station_id"
        const val EXTRA_STATION_NAME = "extra_station_name"
        const val EXTRA_STATION_SUBTITLE = "extra_station_subtitle"
        const val EXTRA_SOURCE_URL = "extra_source_url"
        const val EXTRA_CACHED_STREAM_URL = "extra_cached_stream_url"
        const val EXTRA_FILE_PREFIX = "extra_file_prefix"
        const val EXTRA_PROGRAM_LABEL = "extra_program_label"
        const val EXTRA_DURATION_MINUTES = "extra_duration_minutes"
        const val EXTRA_SCHEDULE_ID = "extra_schedule_id"
        const val EXTRA_START_MUTED = "extra_start_muted"

        fun startListenAndRecord(
            context: Context,
            stationId: Long,
            stationName: String,
            stationSubtitle: String,
            sourceUrl: String,
            cachedStreamUrl: String?,
            filePrefix: String,
            programLabel: String = "",
            durationMinutes: Int = 0,
            scheduleId: Long = -1L,
            startMuted: Boolean = false
        ) {
            val intent = Intent(context, RadioRecordingService::class.java).apply {
                action = ACTION_START_RECORD_AND_LISTEN
                putExtra(EXTRA_STATION_ID, stationId)
                putExtra(EXTRA_STATION_NAME, stationName)
                putExtra(EXTRA_STATION_SUBTITLE, stationSubtitle)
                putExtra(EXTRA_SOURCE_URL, sourceUrl)
                putExtra(EXTRA_CACHED_STREAM_URL, cachedStreamUrl)
                putExtra(EXTRA_FILE_PREFIX, filePrefix)
                putExtra(EXTRA_PROGRAM_LABEL, programLabel)
                putExtra(EXTRA_DURATION_MINUTES, durationMinutes)
                putExtra(EXTRA_SCHEDULE_ID, scheduleId)
                putExtra(EXTRA_START_MUTED, startMuted)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun startListenOnly(
            context: Context,
            stationId: Long,
            stationName: String,
            stationSubtitle: String,
            sourceUrl: String,
            cachedStreamUrl: String?,
            filePrefix: String
        ) {
            val intent = Intent(context, RadioRecordingService::class.java).apply {
                action = ACTION_START_LISTEN_ONLY
                putExtra(EXTRA_STATION_ID, stationId)
                putExtra(EXTRA_STATION_NAME, stationName)
                putExtra(EXTRA_STATION_SUBTITLE, stationSubtitle)
                putExtra(EXTRA_SOURCE_URL, sourceUrl)
                putExtra(EXTRA_CACHED_STREAM_URL, cachedStreamUrl)
                putExtra(EXTRA_FILE_PREFIX, filePrefix)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun toggleMute(context: Context) {
            val intent = Intent(context, RadioRecordingService::class.java).apply {
                action = ACTION_TOGGLE_MUTE
            }
            context.startService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, RadioRecordingService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var notificationManager: NotificationManager
    private lateinit var repository: RadioRepository
    private lateinit var extractor: StreamUrlExtractor
    private lateinit var recorderEngine: StreamRecorderEngine
    private lateinit var okHttpClient: OkHttpClient

    private var exoPlayer: ExoPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    private var sessionJob: Job? = null
    private var recorderJob: Job? = null
    private var tickerJob: Job? = null
    private var autoStopJob: Job? = null

    private var currentScheduleId: Long = -1L

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(NotificationManager::class.java)
        createNotificationChannel()

        okHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()

        val db = RadioDatabase.getInstance(applicationContext)
        repository = RadioRepository(applicationContext, db.radioDao())
        extractor = StreamUrlExtractor(applicationContext, okHttpClient)
        recorderEngine = StreamRecorderEngine(applicationContext, okHttpClient)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_RECORD_AND_LISTEN -> handleStartSession(intent, recordAudio = true)
            ACTION_START_LISTEN_ONLY -> handleStartSession(intent, recordAudio = false)
            ACTION_TOGGLE_MUTE -> handleToggleMute()
            ACTION_STOP -> stopSessionAndService()
            else -> {
                if (!RadioServiceState.state.value.isBusy) {
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun handleStartSession(intent: Intent, recordAudio: Boolean) {
        val stationId = intent.getLongExtra(EXTRA_STATION_ID, -1L)
        val stationName = intent.getStringExtra(EXTRA_STATION_NAME).orEmpty().ifBlank { "Rádio FM" }
        val stationSubtitle = intent.getStringExtra(EXTRA_STATION_SUBTITLE).orEmpty()
        val sourceUrl = intent.getStringExtra(EXTRA_SOURCE_URL).orEmpty()
        val cachedStreamUrl = intent.getStringExtra(EXTRA_CACHED_STREAM_URL)
        val filePrefix = intent.getStringExtra(EXTRA_FILE_PREFIX).orEmpty().ifBlank { "RadioFM" }
        val programLabel = intent.getStringExtra(EXTRA_PROGRAM_LABEL).orEmpty()
        val durationMinutes = intent.getIntExtra(EXTRA_DURATION_MINUTES, 0)
        val scheduleId = intent.getLongExtra(EXTRA_SCHEDULE_ID, -1L)
        val startMuted = intent.getBooleanExtra(EXTRA_START_MUTED, false)

        // Immediately enter foreground to satisfy Android 12+/14+ FGS requirements
        startForegroundSafe(
            buildNotification(
                title = if (recordAudio) {
                    getString(R.string.notification_recording_title)
                } else {
                    getString(R.string.notification_listening_title)
                },
                contentText = "$stationName • Detectando fluxo de áudio...",
                isRecording = recordAudio,
                isMuted = startMuted
            )
        )

        cancelActiveJobsOnly()
        acquireLocks()
        currentScheduleId = scheduleId

        val scheduledEndMillis = if (durationMinutes > 0) {
            System.currentTimeMillis() + durationMinutes * 60_000L
        } else {
            null
        }

        RadioServiceState.update {
            LiveStudioState(
                phase = StudioPhase.EXTRACTING,
                activeStationId = stationId.takeIf { id -> id > 0L },
                stationName = stationName,
                stationSubtitle = stationSubtitle,
                sourceUrl = sourceUrl,
                resolvedStreamUrl = null,
                isMuted = startMuted,
                isBuffering = true,
                elapsedSeconds = 0L,
                bytesWritten = 0L,
                currentFileName = null,
                scheduledEndTimeMillis = scheduledEndMillis,
                lastSavedFileName = it.lastSavedFileName,
                errorMessage = null
            )
        }

        sessionJob = serviceScope.launch {
            if (scheduleId > 0L) {
                repository.updateScheduleStatus(scheduleId, ScheduleStatus.RUNNING)
            }

            // Try cached stream first if available, otherwise resolve via WebView / OkHttp extractor
            var resolved = if (!cachedStreamUrl.isNullOrBlank()) {
                extractor.resolveStreamUrl(cachedStreamUrl).getOrNull()
            } else {
                null
            }

            if (resolved == null) {
                resolved = extractor.resolveStreamUrl(sourceUrl).getOrElse { error ->
                    if (scheduleId > 0L) {
                        repository.updateScheduleStatus(scheduleId, ScheduleStatus.FAILED)
                    }
                    RadioServiceState.update {
                        it.copy(
                            phase = StudioPhase.IDLE,
                            isBuffering = false,
                            errorMessage = error.message ?: "Falha ao detectar stream da rádio."
                        )
                    }
                    releaseLocks()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return@launch
                }
            }

            if (stationId > 0L) {
                repository.updateCachedStreamUrl(stationId, resolved.streamUrl)
            }

            RadioServiceState.update {
                it.copy(
                    phase = if (recordAudio) StudioPhase.RECORDING else StudioPhase.LISTENING,
                    resolvedStreamUrl = resolved.streamUrl,
                    isBuffering = true,
                    errorMessage = null
                )
            }

            // Start simultaneous ExoPlayer playback (can be muted locally at any time)
            startExoPlayer(resolved.streamUrl, startMuted)

            // Start live chronometer & notification updater
            val sessionStart = System.currentTimeMillis()
            startLiveTicker(sessionStart, recordAudio)

            // Schedule automatic stop if this is a timed/scheduled recording
            if (durationMinutes > 0) {
                autoStopJob = launch {
                    delay(durationMinutes * 60_000L)
                    if (isActive) {
                        stopSessionAndService(completedSchedule = true)
                    }
                }
            }

            // Start direct OkHttp MP3 recording if requested
            if (recordAudio) {
                recorderJob = launch(Dispatchers.IO) {
                    try {
                        val result = recorderEngine.recordStreamToMp3(
                            streamUrl = resolved.streamUrl,
                            filePrefix = filePrefix,
                            programLabel = programLabel,
                            isHlsHint = resolved.isHls,
                            onFileCreated = { createdName ->
                                RadioServiceState.update { it.copy(currentFileName = createdName) }
                            },
                            onProgress = { bytes, elapsedMs ->
                                RadioServiceState.update {
                                    it.copy(
                                        bytesWritten = bytes,
                                        elapsedSeconds = elapsedMs / 1000L
                                    )
                                }
                            }
                        )
                        if (result.savedSuccessfully) {
                            RadioServiceState.update {
                                it.copy(lastSavedFileName = result.fileName)
                            }
                        }
                    } catch (_: CancellationException) {
                        // Clean stop triggered by user or timer; MediaStoreMp3Writer finalizes inside finally
                        val savedName = RadioServiceState.state.value.currentFileName
                        val savedBytes = RadioServiceState.state.value.bytesWritten
                        if (!savedName.isNullOrBlank() && savedBytes > 0L) {
                            RadioServiceState.update { it.copy(lastSavedFileName = savedName) }
                        }
                    } catch (e: Exception) {
                        if (scheduleId > 0L) {
                            repository.updateScheduleStatus(scheduleId, ScheduleStatus.FAILED)
                        }
                        withContext(Dispatchers.Main) {
                            RadioServiceState.update {
                                it.copy(
                                    errorMessage = "Erro na gravação: ${e.message ?: "conexão perdida"}"
                                )
                            }
                            stopSessionAndService()
                        }
                    }
                }
            }
        }
    }

    @OptIn(UnstableApi::class)
    private fun startExoPlayer(streamUrl: String, startMuted: Boolean) {
        releaseExoPlayer()

        val dataSourceFactory = OkHttpDataSource.Factory(okHttpClient)
            .setUserAgent("RadioGravadorFM/1.0 (AndroidX Media3)")
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(applicationContext)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttributes, !startMuted)
            .setHandleAudioBecomingNoisy(false)
            .build()

        player.volume = if (startMuted) 0f else 1f
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                val buffering = playbackState == Player.STATE_BUFFERING
                RadioServiceState.update { it.copy(isBuffering = buffering) }
            }

            override fun onPlayerError(error: PlaybackException) {
                // If recording is active, keep OkHttp recording alive even if local playback glitches
                RadioServiceState.update { state ->
                    if (state.isRecording) {
                        state.copy(isBuffering = false)
                    } else {
                        state.copy(
                            isBuffering = false,
                            errorMessage = "Erro ao reproduzir áudio: ${error.errorCodeName}"
                        )
                    }
                }
            }
        })

        player.setMediaItem(MediaItem.fromUri(streamUrl))
        player.prepare()
        player.playWhenReady = true
        exoPlayer = player
    }

    private fun handleToggleMute() {
        val current = RadioServiceState.state.value
        val nextMuted = !current.isMuted
        exoPlayer?.volume = if (nextMuted) 0f else 1f
        RadioServiceState.update { it.copy(isMuted = nextMuted) }
        updateLiveNotification()
    }

    private fun startLiveTicker(sessionStart: Long, isRecording: Boolean) {
        tickerJob?.cancel()
        tickerJob = serviceScope.launch {
            while (isActive) {
                val elapsed = ((System.currentTimeMillis() - sessionStart) / 1000L).coerceAtLeast(0L)
                if (!isRecording) {
                    RadioServiceState.update { it.copy(elapsedSeconds = elapsed) }
                } else {
                    RadioServiceState.update { state ->
                        state.copy(elapsedSeconds = maxOf(state.elapsedSeconds, elapsed))
                    }
                }
                updateLiveNotification()
                delay(1000L)
            }
        }
    }

    private fun updateLiveNotification() {
        val s = RadioServiceState.state.value
        if (!s.isBusy) return
        val timer = formatElapsed(s.elapsedSeconds)
        val sizeText = String.format(Locale("pt", "BR"), "%.2f MB", s.sizeMegabytes)
        val muteSuffix = if (s.isMuted) " • Mutado" else ""

        val title = if (s.isRecording) {
            getString(R.string.notification_recording_title)
        } else {
            getString(R.string.notification_listening_title)
        }
        val text = if (s.isRecording) {
            "${s.stationName} • $timer • $sizeText$muteSuffix"
        } else {
            "${s.stationName} • $timer$muteSuffix"
        }

        notificationManager.notify(
            NOTIFICATION_ID,
            buildNotification(
                title = title,
                contentText = text,
                isRecording = s.isRecording,
                isMuted = s.isMuted
            )
        )
    }

    private fun stopSessionAndService(completedSchedule: Boolean = false) {
        val scheduleToUpdate = currentScheduleId
        currentScheduleId = -1L

        val savedFile = RadioServiceState.state.value.currentFileName
        val savedBytes = RadioServiceState.state.value.bytesWritten

        cancelActiveJobsOnly()
        releaseExoPlayer()
        releaseLocks()

        if (scheduleToUpdate > 0L) {
            serviceScope.launch(Dispatchers.IO) {
                val status = if (completedSchedule || savedBytes > 0L) {
                    ScheduleStatus.COMPLETED
                } else {
                    ScheduleStatus.CANCELLED
                }
                repository.updateScheduleStatus(scheduleToUpdate, status)
            }
        }

        RadioServiceState.update { current ->
            LiveStudioState(
                phase = StudioPhase.IDLE,
                lastSavedFileName = if (!savedFile.isNullOrBlank() && savedBytes > 0L) {
                    savedFile
                } else {
                    current.lastSavedFileName
                },
                errorMessage = current.errorMessage
            )
        }

        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun cancelActiveJobsOnly() {
        autoStopJob?.cancel()
        autoStopJob = null
        tickerJob?.cancel()
        tickerJob = null
        recorderJob?.cancel()
        recorderJob = null
        sessionJob?.cancel()
        sessionJob = null
    }

    private fun releaseExoPlayer() {
        runCatching {
            exoPlayer?.stop()
            exoPlayer?.release()
        }
        exoPlayer = null
    }

    private fun acquireLocks() {
        releaseLocks()
        val powerManager = getSystemService(PowerManager::class.java)
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "RadioGravadorFM::LiveRecordingWakeLock"
        ).apply {
            setReferenceCounted(false)
            acquire(6 * 60 * 60 * 1000L) // Up to 6h continuous safety ceiling
        }

        val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        } else {
            @Suppress("DEPRECATION")
            WifiManager.WIFI_MODE_FULL_HIGH_PERF
        }
        wifiLock = wifiManager?.createWifiLock(lockMode, "RadioGravadorFM::WifiLock")?.apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    private fun releaseLocks() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
        runCatching {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        }
        wifiLock = null
    }

    private fun startForegroundSafe(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(
        title: String,
        contentText: String,
        isRecording: Boolean,
        isMuted: Boolean
    ): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, RadioRecordingService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val muteIntent = Intent(this, RadioRecordingService::class.java).apply {
            action = ACTION_TOGGLE_MUTE
        }
        val mutePendingIntent = PendingIntent.getService(
            this,
            2,
            muteIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val muteLabel = if (isMuted) {
            getString(R.string.notification_action_unmute)
        } else {
            getString(R.string.notification_action_mute)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(title)
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPendingIntent)
            .addAction(
                if (isMuted) android.R.drawable.ic_lock_silent_mode_off else android.R.drawable.ic_lock_silent_mode,
                muteLabel,
                mutePendingIntent
            )
            .addAction(
                android.R.drawable.ic_media_pause,
                if (isRecording) getString(R.string.notification_action_stop) else getString(R.string.notification_action_stop),
                stopPendingIntent
            )
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun formatElapsed(totalSeconds: Long): String {
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    }

    override fun onDestroy() {
        cancelActiveJobsOnly()
        releaseExoPlayer()
        releaseLocks()
        serviceScope.cancel()
        super.onDestroy()
    }
}
