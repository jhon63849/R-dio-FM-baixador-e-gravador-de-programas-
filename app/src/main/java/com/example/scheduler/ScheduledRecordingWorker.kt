package com.example.scheduler

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.data.local.RadioDatabase
import com.example.data.local.ScheduleStatus
import com.example.service.RadioRecordingService

class ScheduledRecordingWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val KEY_SCHEDULE_ID = "schedule_id"
    }

    override suspend fun doWork(): Result {
        val scheduleId = inputData.getLong(KEY_SCHEDULE_ID, -1L)
        if (scheduleId <= 0L) return Result.success()

        val dao = RadioDatabase.getInstance(applicationContext).radioDao()
        val schedule = dao.getScheduleById(scheduleId) ?: return Result.success()

        if (schedule.status == ScheduleStatus.PENDING) {
            RadioRecordingService.startListenAndRecord(
                context = applicationContext,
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
        return Result.success()
    }
}
