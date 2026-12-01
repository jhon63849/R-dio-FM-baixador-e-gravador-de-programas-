package com.example.scheduler

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import com.example.data.local.RadioDatabase
import com.example.data.local.ScheduleStatus
import com.example.service.RadioRecordingService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ScheduledRecordingReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_TRIGGER_SCHEDULED_RECORDING =
            "com.example.action.TRIGGER_SCHEDULED_RECORDING"
        const val EXTRA_SCHEDULE_ID = "extra_schedule_id"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_TRIGGER_SCHEDULED_RECORDING) return
        val scheduleId = intent.getLongExtra(EXTRA_SCHEDULE_ID, -1L)
        if (scheduleId <= 0L) return

        val pendingResult = goAsync()
        val powerManager = context.getSystemService(PowerManager::class.java)
        val transitionLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "RadioGravadorFM::AlarmTransitionWakeLock"
        ).apply {
            setReferenceCounted(false)
            acquire(15_000L)
        }

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = RadioDatabase.getInstance(context.applicationContext).radioDao()
                val schedule = dao.getScheduleById(scheduleId)
                if (schedule != null && schedule.status == ScheduleStatus.PENDING) {
                    RadioRecordingService.startListenAndRecord(
                        context = context.applicationContext,
                        stationId = schedule.stationId,
                        stationName = schedule.stationName,
                        stationSubtitle = "Gravação Agendada",
                        sourceUrl = schedule.stationUrl,
                        cachedStreamUrl = schedule.cachedStreamUrl,
                        filePrefix = schedule.filePrefix,
                        programLabel = schedule.programLabel,
                        durationMinutes = schedule.durationMinutes,
                        scheduleId = schedule.id,
                        startMuted = true
                    )
                }
            } finally {
                runCatching {
                    if (transitionLock.isHeld) transitionLock.release()
                }
                pendingResult.finish()
            }
        }
    }
}
