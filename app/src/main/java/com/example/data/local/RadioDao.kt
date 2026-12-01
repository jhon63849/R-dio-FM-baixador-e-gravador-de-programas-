package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface RadioDao {

    @Query("SELECT * FROM radio_stations ORDER BY isPreset DESC, createdAt ASC")
    fun observeAllStations(): Flow<List<RadioStationEntity>>

    @Query("SELECT * FROM radio_stations WHERE id = :id LIMIT 1")
    suspend fun getStationById(id: Long): RadioStationEntity?

    @Query("SELECT COUNT(*) FROM radio_stations")
    suspend fun getStationCount(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertStationsIgnore(stations: List<RadioStationEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStation(station: RadioStationEntity): Long

    @Query("UPDATE radio_stations SET cachedStreamUrl = :streamUrl WHERE id = :stationId")
    suspend fun updateCachedStreamUrl(stationId: Long, streamUrl: String?)

    @Query("DELETE FROM radio_stations WHERE id = :stationId AND isPreset = 0")
    suspend fun deleteCustomStation(stationId: Long)

    @Query("SELECT * FROM scheduled_recordings ORDER BY startTimeMillis ASC")
    fun observeAllSchedules(): Flow<List<ScheduledRecordingEntity>>

    @Query("SELECT * FROM scheduled_recordings WHERE status = 'PENDING' AND startTimeMillis > :nowMillis ORDER BY startTimeMillis ASC")
    suspend fun getPendingSchedulesAfter(nowMillis: Long): List<ScheduledRecordingEntity>

    @Query("SELECT * FROM scheduled_recordings WHERE id = :id LIMIT 1")
    suspend fun getScheduleById(id: Long): ScheduledRecordingEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSchedule(schedule: ScheduledRecordingEntity): Long

    @Query("UPDATE scheduled_recordings SET status = :status WHERE id = :id")
    suspend fun updateScheduleStatus(id: Long, status: String)

    @Query("DELETE FROM scheduled_recordings WHERE id = :id")
    suspend fun deleteSchedule(id: Long)
}
