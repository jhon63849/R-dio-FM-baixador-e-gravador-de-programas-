package com.example.stream

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

data class RecordingResult(
    val fileName: String,
    val totalBytes: Long,
    val durationMs: Long,
    val savedSuccessfully: Boolean
)

class StreamRecorderEngine(
    private val context: Context,
    private val okHttpClient: OkHttpClient = defaultRecorderClient()
) {
    companion object {
        private const val BUFFER_SIZE = 16 * 1024
        private const val MAX_RECONNECT_ATTEMPTS = 6
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) RadioGravadorFM/1.0 (OkHttp)"

        fun defaultRecorderClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(25, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .retryOnConnectionFailure(true)
                .build()
        }
    }

    suspend fun recordStreamToMp3(
        streamUrl: String,
        filePrefix: String,
        programLabel: String = "",
        isHlsHint: Boolean = false,
        onFileCreated: (fileName: String) -> Unit,
        onProgress: (bytesWritten: Long, elapsedMs: Long) -> Unit
    ): RecordingResult = withContext(Dispatchers.IO) {
        val writer = MediaStoreMp3Writer.create(
            context = context,
            filePrefix = filePrefix,
            programLabel = programLabel
        )
        onFileCreated(writer.fileName)

        val startTime = System.currentTimeMillis()
        var totalBytes = 0L
        val isHls = isHlsHint || streamUrl.lowercase(Locale.ROOT).contains(".m3u8")

        try {
            if (isHls) {
                totalBytes = recordHlsStreamLoop(
                    playlistUrl = streamUrl,
                    writer = writer,
                    startTime = startTime,
                    onProgress = onProgress
                )
            } else {
                totalBytes = recordDirectStreamLoop(
                    streamUrl = streamUrl,
                    writer = writer,
                    startTime = startTime,
                    onProgress = onProgress
                )
            }
        } finally {
            val elapsedMs = (System.currentTimeMillis() - startTime).coerceAtLeast(0L)
            val saved = writer.finish(totalBytes, elapsedMs)
            onProgress(totalBytes, elapsedMs)
            if (!saved && totalBytes == 0L) {
                // Handled by caller
            }
        }

        val finalElapsed = (System.currentTimeMillis() - startTime).coerceAtLeast(0L)
        RecordingResult(
            fileName = writer.fileName,
            totalBytes = totalBytes,
            durationMs = finalElapsed,
            savedSuccessfully = totalBytes > 0L
        )
    }

    private suspend fun recordDirectStreamLoop(
        streamUrl: String,
        writer: MediaStoreMp3Writer,
        startTime: Long,
        onProgress: (bytesWritten: Long, elapsedMs: Long) -> Unit
    ): Long {
        var totalBytes = 0L
        var consecutiveFailures = 0
        val buffer = ByteArray(BUFFER_SIZE)
        var lastReportTime = 0L
        var lastFlushTime = System.currentTimeMillis()

        while (currentCoroutineContext().isActive) {
            val request = Request.Builder()
                .url(streamUrl)
                .header("User-Agent", USER_AGENT)
                .header("Icy-MetaData", "0")
                .header("Accept", "*/*")
                .get()
                .build()

            val call = okHttpClient.newCall(request)
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("HTTP ${response.code} ao conectar no stream.")
                    }
                    val contentType = response.header("Content-Type")?.lowercase(Locale.ROOT).orEmpty()
                    if (contentType.contains("mpegurl")) {
                        // Server redirected to HLS playlist dynamically
                        return totalBytes + recordHlsStreamLoop(
                            playlistUrl = response.request.url.toString(),
                            writer = writer,
                            startTime = startTime,
                            initialBytes = totalBytes,
                            onProgress = onProgress
                        )
                    }

                    val inputStream = response.body?.byteStream()
                        ?: throw IOException("Stream de áudio vazio.")

                    consecutiveFailures = 0

                    while (currentCoroutineContext().isActive) {
                        val read = inputStream.read(buffer)
                        if (read == -1) break
                        if (read > 0) {
                            writer.write(buffer, 0, read)
                            totalBytes += read

                            val now = System.currentTimeMillis()
                            if (now - lastReportTime >= 250L) {
                                onProgress(totalBytes, now - startTime)
                                lastReportTime = now
                            }
                            if (now - lastFlushTime >= 4000L) {
                                writer.flush()
                                lastFlushTime = now
                            }
                        }
                    }
                }
            } catch (e: IOException) {
                if (!currentCoroutineContext().isActive) break
                consecutiveFailures++
                if (consecutiveFailures > MAX_RECONNECT_ATTEMPTS) {
                    if (totalBytes == 0L) throw e
                    break
                }
                delay((consecutiveFailures * 1500L).coerceAtMost(8000L))
            } finally {
                call.cancel()
            }

            if (currentCoroutineContext().isActive) {
                consecutiveFailures++
                if (consecutiveFailures > MAX_RECONNECT_ATTEMPTS) break
                delay(1500L)
            }
        }
        return totalBytes
    }

    private suspend fun recordHlsStreamLoop(
        playlistUrl: String,
        writer: MediaStoreMp3Writer,
        startTime: Long,
        initialBytes: Long = 0L,
        onProgress: (bytesWritten: Long, elapsedMs: Long) -> Unit
    ): Long {
        var totalBytes = initialBytes
        var mediaPlaylistUrl = resolveVariantPlaylistIfNeeded(playlistUrl)
        val downloadedSegments = LinkedHashSet<String>()
        val buffer = ByteArray(BUFFER_SIZE)
        var consecutiveErrors = 0

        while (currentCoroutineContext().isActive) {
            try {
                val playlistBody = fetchText(mediaPlaylistUrl)
                    ?: throw IOException("Falha ao ler playlist HLS.")

                // If master playlist returned again, resolve child
                if (playlistBody.contains("#EXT-X-STREAM-INF", ignoreCase = true)) {
                    mediaPlaylistUrl = extractVariantUrl(mediaPlaylistUrl, playlistBody) ?: mediaPlaylistUrl
                    continue
                }

                val targetDurationSec = Regex("""#EXT-X-TARGETDURATION:(\d+)""")
                    .find(playlistBody)?.groupValues?.get(1)?.toLongOrNull() ?: 4L

                val segments = parseHlsSegmentUrls(mediaPlaylistUrl, playlistBody)
                var downloadedAny = false

                for (segmentUrl in segments) {
                    if (!currentCoroutineContext().isActive) break
                    if (!downloadedSegments.add(segmentUrl)) continue
                    if (downloadedSegments.size > 200) {
                        val oldest = downloadedSegments.firstOrNull()
                        if (oldest != null) downloadedSegments.remove(oldest)
                    }

                    val segRequest = Request.Builder()
                        .url(segmentUrl)
                        .header("User-Agent", USER_AGENT)
                        .get()
                        .build()

                    okHttpClient.newCall(segRequest).execute().use { segResp ->
                        if (segResp.isSuccessful) {
                            segResp.body?.byteStream()?.use { stream ->
                                while (currentCoroutineContext().isActive) {
                                    val count = stream.read(buffer)
                                    if (count == -1) break
                                    if (count > 0) {
                                        writer.write(buffer, 0, count)
                                        totalBytes += count
                                        onProgress(totalBytes, System.currentTimeMillis() - startTime)
                                    }
                                }
                            }
                            downloadedAny = true
                        }
                    }
                    writer.flush()
                }

                consecutiveErrors = 0
                val sleepMs = if (downloadedAny) {
                    (targetDurationSec * 500L).coerceIn(1500L, 4500L)
                } else {
                    (targetDurationSec * 700L).coerceIn(2000L, 6000L)
                }
                delay(sleepMs)
            } catch (e: IOException) {
                if (!currentCoroutineContext().isActive) break
                consecutiveErrors++
                if (consecutiveErrors > MAX_RECONNECT_ATTEMPTS) {
                    if (totalBytes == 0L) throw e
                    break
                }
                delay(2000L)
            }
        }
        return totalBytes
    }

    private fun resolveVariantPlaylistIfNeeded(url: String): String {
        val text = runCatching { fetchText(url) }.getOrNull() ?: return url
        if (!text.contains("#EXT-X-STREAM-INF", ignoreCase = true)) return url
        return extractVariantUrl(url, text) ?: url
    }

    private fun extractVariantUrl(baseUrl: String, masterPlaylist: String): String? {
        val baseHttp = baseUrl.toHttpUrlOrNull() ?: return null
        val lines = masterPlaylist.lines().map { it.trim() }
        for (i in lines.indices) {
            if (lines[i].startsWith("#EXT-X-STREAM-INF", ignoreCase = true)) {
                val next = lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") }
                if (next != null) {
                    return baseHttp.resolve(next)?.toString()
                }
            }
        }
        return null
    }

    private fun parseHlsSegmentUrls(baseUrl: String, playlist: String): List<String> {
        val baseHttp = baseUrl.toHttpUrlOrNull() ?: return emptyList()
        return playlist.lines()
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .mapNotNull { line -> baseHttp.resolve(line)?.toString() }
    }

    private fun fetchText(url: String): String? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        return okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) null else resp.body?.string()
        }
    }
}
