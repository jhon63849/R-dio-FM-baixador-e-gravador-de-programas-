package com.example.scheduler

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.data.local.ScheduledRecordingEntity
import java.util.concurrent.TimeUnit

class RecordingScheduler(private val context: Context) {

    private val alarmManager = context.getSystemService(AlarmManager::class.java)
    private val workManager = WorkManager.getInstance(context)

    fun schedule(recording: ScheduledRecordingEntity) {
        val delayMs = (recording.startTimeMillis - System.currentTimeMillis()).coerceAtLeast(1_000L)

        // 1. Primary trigger via AlarmManager (wakes device cleanly from Doze)
        val pendingIntent = buildAlarmPendingIntent(recording)
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }

        if (canExact) {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                recording.startTimeMillis,
                pendingIntent
            )
        } else {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                recording.startTimeMillis,
                pendingIntent
            )
        }

        // 2. Resilient WorkManager backup (triggers ~10s after scheduled start if AlarmManager didn't already mark RUNNING)
        val inputData = Data.Builder()
            .putLong(ScheduledRecordingWorker.KEY_SCHEDULE_ID, recording.id)
            .build()

        val backupRequest = OneTimeWorkRequestBuilder<ScheduledRecordingWorker>()
            .setInitialDelay(delayMs + 10_000L, TimeUnit.MILLISECONDS)
            .setInputData(inputData)
            .addTag(workName(recording.id))
            .build()

        workManager.enqueueUniqueWork(
            workName(recording.id),
            ExistingWorkPolicy.REPLACE,
            backupRequest
        )
    }

    fun cancel(scheduleId: Long) {
        val intent = Intent(context, ScheduledRecordingReceiver::class.java).apply {
            action = ScheduledRecordingReceiver.ACTION_TRIGGER_SCHEDULED_RECORDING
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            scheduleId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
        workManager.cancelUniqueWork(workName(scheduleId))
    }

    private fun buildAlarmPendingIntent(recording: ScheduledRecordingEntity): PendingIntent {
        val intent = Intent(context, ScheduledRecordingReceiver::class.java).apply {
            action = ScheduledRecordingReceiver.ACTION_TRIGGER_SCHEDULED_RECORDING
            putExtra(ScheduledRecordingReceiver.EXTRA_SCHEDULE_ID, recording.id)
        }
        return PendingIntent.getBroadcast(
            context,
            recording.id.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun workName(scheduleId: Long): String = "scheduled_radio_recording_$scheduleId"
}
