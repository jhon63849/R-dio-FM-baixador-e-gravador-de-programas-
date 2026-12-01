package com.example.stream

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.data.repository.RadioRepository
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MediaStoreMp3Writer private constructor(
    private val context: Context,
    val fileName: String,
    val contentUri: Uri?,
    private val legacyFile: File?,
    private val outputStream: BufferedOutputStream
) {
    private var closed = false

    fun write(buffer: ByteArray, offset: Int, length: Int) {
        outputStream.write(buffer, offset, length)
    }

    fun flush() {
        runCatching { outputStream.flush() }
    }

    fun finish(totalBytes: Long, durationMs: Long): Boolean {
        if (closed) return totalBytes > 0L
        closed = true

        runCatching {
            outputStream.flush()
            outputStream.close()
        }

        val uri = contentUri
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && uri != null) {
            if (totalBytes <= 0L) {
                runCatching { context.contentResolver.delete(uri, null, null) }
                return false
            }
            val finalizeValues = ContentValues().apply {
                put(MediaStore.Audio.Media.IS_PENDING, 0)
                if (durationMs > 0L) {
                    put(MediaStore.Audio.Media.DURATION, durationMs)
                }
            }
            runCatching {
                context.contentResolver.update(uri, finalizeValues, null, null)
            }
            return true
        }

        val file = legacyFile ?: return totalBytes > 0L
        if (totalBytes <= 0L) {
            runCatching { file.delete() }
            return false
        }
        runCatching {
            MediaScannerConnection.scanFile(
                context,
                arrayOf(file.absolutePath),
                arrayOf("audio/mpeg"),
                null
            )
        }
        return true
    }

    companion object {
        fun buildFileName(filePrefix: String, programLabel: String = ""): String {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val safePrefix = filePrefix.replace(Regex("[^A-Za-z0-9_-]"), "").ifBlank { "RadioFM" }
            val safeProgram = programLabel
                .trim()
                .replace(Regex("[^A-Za-z0-9_-]"), "_")
                .replace(Regex("_+"), "_")
                .trim('_')
                .take(20)
            return if (safeProgram.isNotBlank()) {
                "${safePrefix}_${safeProgram}_${timestamp}.mp3"
            } else {
                "${safePrefix}_${timestamp}.mp3"
            }
        }

        fun create(
            context: Context,
            filePrefix: String,
            programLabel: String = ""
        ): MediaStoreMp3Writer {
            val fileName = buildFileName(filePrefix, programLabel)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val relativePath = "${Environment.DIRECTORY_MUSIC}/${RadioRepository.RECORDINGS_SUBFOLDER}"
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Audio.Media.TITLE, fileName.removeSuffix(".mp3"))
                    put(MediaStore.Audio.Media.MIME_TYPE, "audio/mpeg")
                    put(MediaStore.Audio.Media.RELATIVE_PATH, relativePath)
                    put(MediaStore.Audio.Media.IS_MUSIC, 1)
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }
                val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val uri = context.contentResolver.insert(collection, values)
                    ?: throw IllegalStateException("Não foi possível criar o arquivo MP3 no MediaStore.")
                val rawOut: OutputStream = context.contentResolver.openOutputStream(uri, "w")
                    ?: throw IllegalStateException("Não foi possível abrir o arquivo MP3 para gravação.")

                return MediaStoreMp3Writer(
                    context = context.applicationContext,
                    fileName = fileName,
                    contentUri = uri,
                    legacyFile = null,
                    outputStream = BufferedOutputStream(rawOut, 32 * 1024)
                )
            }

            // Android 7 - 9 (API 24-28)
            val publicDir = runCatching {
                @Suppress("DEPRECATION")
                File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
                    RadioRepository.RECORDINGS_SUBFOLDER
                ).apply { mkdirs() }
            }.getOrNull()

            val targetDir = if (publicDir != null && publicDir.exists() && publicDir.canWrite()) {
                publicDir
            } else {
                File(
                    context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir,
                    RadioRepository.RECORDINGS_SUBFOLDER
                ).apply { mkdirs() }
            }

            val outputFile = File(targetDir, fileName)
            val rawOut = FileOutputStream(outputFile)
            return MediaStoreMp3Writer(
                context = context.applicationContext,
                fileName = fileName,
                contentUri = null,
                legacyFile = outputFile,
                outputStream = BufferedOutputStream(rawOut, 32 * 1024)
            )
        }
    }
}
