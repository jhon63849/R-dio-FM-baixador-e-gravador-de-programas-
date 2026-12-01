package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "scheduled_recordings")
data class ScheduledRecordingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val stationId: Long,
    val stationName: String,
    val stationUrl: String,
    val cachedStreamUrl: String?,
    val filePrefix: String,
    val programLabel: String,
    val startTimeMillis: Long,
    val durationMinutes: Int,
    val status: String = ScheduleStatus.PENDING,
    val createdAt: Long = System.currentTimeMillis()
)

object ScheduleStatus {
    const val PENDING = "PENDING"
    const val RUNNING = "RUNNING"
    const val COMPLETED = "COMPLETED"
    const val FAILED = "FAILED"
    const val CANCELLED = "CANCELLED"
}
