package com.example.data.repository

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.data.local.PresetStations
import com.example.data.local.RadioDao
import com.example.data.local.RadioStationEntity
import com.example.data.local.ScheduleStatus
import com.example.data.local.ScheduledRecordingEntity
import com.example.data.model.RecordedProgram
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class RadioRepository(
    private val context: Context,
    private val radioDao: RadioDao
) {
    companion object {
        const val RECORDINGS_SUBFOLDER = "GravacoesRadios"
    }

    val stations: Flow<List<RadioStationEntity>> = radioDao.observeAllStations()
    val schedules: Flow<List<ScheduledRecordingEntity>> = radioDao.observeAllSchedules()

    suspend fun ensurePresetsSeeded() = withContext(Dispatchers.IO) {
        radioDao.insertStationsIgnore(PresetStations.defaults)
    }

    suspend fun addCustomStation(
        name: String,
        subtitle: String,
        url: String
    ): Long = withContext(Dispatchers.IO) {
        val cleanName = name.trim()
        val cleanSubtitle = subtitle.trim().ifBlank { "Estação Personalizada" }
        val cleanUrl = normalizeUrl(url)
        val prefix = sanitizeFilePrefix(cleanName)
        val badge = extractFrequencyBadge(cleanName, cleanSubtitle)
        radioDao.insertStation(
            RadioStationEntity(
                name = cleanName,
                subtitle = cleanSubtitle,
                frequencyBadge = badge,
                sourceUrl = cleanUrl,
                cachedStreamUrl = null,
                filePrefix = prefix,
                accentKey = "emerald",
                isPreset = false,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun updateCachedStreamUrl(stationId: Long, streamUrl: String?) =
        withContext(Dispatchers.IO) {
            if (stationId > 0L) {
                radioDao.updateCachedStreamUrl(stationId, streamUrl)
            }
        }

    suspend fun deleteCustomStation(stationId: Long) = withContext(Dispatchers.IO) {
        radioDao.deleteCustomStation(stationId)
    }

    suspend fun getStationById(stationId: Long): RadioStationEntity? =
        withContext(Dispatchers.IO) {
            radioDao.getStationById(stationId)
        }

    suspend fun insertSchedule(schedule: ScheduledRecordingEntity): Long =
        withContext(Dispatchers.IO) {
            radioDao.insertSchedule(schedule)
        }

    suspend fun getScheduleById(scheduleId: Long): ScheduledRecordingEntity? =
        withContext(Dispatchers.IO) {
            radioDao.getScheduleById(scheduleId)
        }

    suspend fun getPendingSchedulesAfter(nowMillis: Long): List<ScheduledRecordingEntity> =
        withContext(Dispatchers.IO) {
            radioDao.getPendingSchedulesAfter(nowMillis)
        }

    suspend fun updateScheduleStatus(scheduleId: Long, status: String) =
        withContext(Dispatchers.IO) {
            radioDao.updateScheduleStatus(scheduleId, status)
        }

    suspend fun deleteSchedule(scheduleId: Long) = withContext(Dispatchers.IO) {
        radioDao.deleteSchedule(scheduleId)
    }

    suspend fun loadRecordedPrograms(): List<RecordedProgram> = withContext(Dispatchers.IO) {
        val results = mutableListOf<RecordedProgram>()
        val seenNames = mutableSetOf<String>()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            val projection = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.DISPLAY_NAME,
                MediaStore.Audio.Media.SIZE,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.DATE_ADDED,
                MediaStore.Audio.Media.RELATIVE_PATH,
                MediaStore.Audio.Media.IS_PENDING
            )
            val selection = "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ? AND ${MediaStore.Audio.Media.IS_PENDING} = 0"
            val selectionArgs = arrayOf("%$RECORDINGS_SUBFOLDER%")
            val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"

            context.contentResolver.query(
                collection,
                projection,
                selection,
                selectionArgs,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val displayName = cursor.getString(nameCol) ?: continue
                    if (!displayName.lowercase(Locale.ROOT).endsWith(".mp3")) continue
                    val size = cursor.getLong(sizeCol)
                    if (size <= 0L) continue
                    val duration = cursor.getLong(durCol)
                    val dateAdded = cursor.getLong(dateCol)
                    val contentUri = ContentUris.withAppendedId(collection, id)
                    seenNames.add(displayName)
                    results.add(
                        RecordedProgram(
                            id = id,
                            displayName = displayName,
                            contentUri = contentUri,
                            sizeBytes = size,
                            durationMs = duration,
                            dateAddedSeconds = dateAdded
                        )
                    )
                }
            }
        }

        // Fallback & Android 7-9 file directory scan
        val candidateDirs = listOfNotNull(
            runCatching {
                @Suppress("DEPRECATION")
                File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
                    RECORDINGS_SUBFOLDER
                )
            }.getOrNull(),
            context.getExternalFilesDir(Environment.DIRECTORY_MUSIC)?.let {
                File(it, RECORDINGS_SUBFOLDER)
            }
        )

        candidateDirs.forEach { dir ->
            if (dir.exists() && dir.isDirectory) {
                dir.listFiles()
                    ?.filter { it.isFile && it.name.lowercase(Locale.ROOT).endsWith(".mp3") && it.length() > 0L }
                    ?.sortedByDescending { it.lastModified() }
                    ?.forEach { file ->
                        if (seenNames.add(file.name)) {
                            val shareUri = runCatching {
                                FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    file
                                )
                            }.getOrElse { Uri.fromFile(file) }
                            results.add(
                                RecordedProgram(
                                    id = file.absolutePath.hashCode().toLong(),
                                    displayName = file.name,
                                    contentUri = shareUri,
                                    sizeBytes = file.length(),
                                    durationMs = 0L,
                                    dateAddedSeconds = file.lastModified() / 1000L,
                                    filePath = file.absolutePath
                                )
                            )
                        }
                    }
            }
        }

        results.sortedByDescending { it.dateAddedSeconds }
    }

    suspend fun deleteRecordedProgram(program: RecordedProgram): Boolean =
        withContext(Dispatchers.IO) {
            if (program.filePath != null) {
                val file = File(program.filePath)
                if (file.exists()) {
                    return@withContext file.delete()
                }
            }
            runCatching {
                context.contentResolver.delete(program.contentUri, null, null) > 0
            }.getOrDefault(false)
        }

    fun normalizeUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    fun sanitizeFilePrefix(name: String): String {
        val cleaned = name
            .replace(Regex("[^A-Za-z0-9]"), "")
            .take(16)
        return cleaned.ifBlank { "RadioFM" }
    }

    private fun extractFrequencyBadge(name: String, subtitle: String): String {
        val combined = "$name $subtitle"
        val match = Regex("""\b(\d{2,3}[.,]\d)\s*(FM|AM)?\b""", RegexOption.IGNORE_CASE)
            .find(combined)
        return if (match != null) {
            val freq = match.groupValues[1].replace(',', '.')
            val band = match.groupValues[2].uppercase(Locale.ROOT).ifBlank { "FM" }
            "$freq $band"
        } else {
            "WEB FM"
        }
    }
}
