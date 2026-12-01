package com.example.stream

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class ExtractedStreamResult(
    val streamUrl: String,
    val contentType: String? = null,
    val isHls: Boolean = false
)

class StreamUrlExtractor(
    private val context: Context,
    private val okHttpClient: OkHttpClient = defaultExtractorClient()
) {
    companion object {
        private const val EXTRACTION_TIMEOUT_MS = 28_000L
        private const val MOBILE_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

        fun defaultExtractorClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(12, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
        }

        private val IGNORED_EXTENSIONS = listOf(
            ".css", ".js", ".png", ".jpg", ".jpeg", ".gif", ".webp", ".svg",
            ".ico", ".woff", ".woff2", ".ttf", ".eot", ".map", ".json", ".xml"
        )

        private val IGNORED_HOSTS = listOf(
            "google-analytics.com",
            "googletagmanager.com",
            "doubleclick.net",
            "facebook.net",
            "facebook.com",
            "fonts.googleapis.com",
            "fonts.gstatic.com",
            "gravatar.com"
        )

        private val DIRECT_AUDIO_EXTENSIONS = listOf(
            ".mp3", ".aac", ".aacp", ".m3u8", ".ogg", ".opus", ".m4a", ".pls", ".m3u"
        )

        private val STREAM_KEYWORDS = listOf(
            ";stream.mp3",
            "/stream",
            "/live",
            "/listen",
            "/radio",
            "/aovivo",
            "icecast",
            "shoutcast",
            "azuracast",
            "zeno.fm",
            "maxcast",
            "brlogic",
            "jmvstream",
            "crossradio",
            "voxstream",
            "sonicpanel",
            "centova",
            "radioca.st",
            "streaming",
            "stm-ip",
            "play.mp3",
            "stream.aac",
            "stream.mp3"
        )
    }

    suspend fun resolveStreamUrl(rawUrl: String): Result<ExtractedStreamResult> {
        val cleanUrl = rawUrl.trim()
        if (!isValidHttpUrl(cleanUrl)) {
            return Result.failure(IllegalArgumentException("URL inválida. Use um endereço http:// ou https://"))
        }

        // 1. Check if URL already responds directly with an audio stream or playlist (.pls/.m3u/.m3u8)
        val directProbe = probeDirectAudioUrl(cleanUrl)
        if (directProbe != null) {
            return Result.success(directProbe)
        }

        // 2. Use hidden WebView with WebViewClient.shouldInterceptRequest to capture live audio stream from web page
        val webViewResult = extractViaHiddenWebView(cleanUrl)
        if (webViewResult != null) {
            return Result.success(webViewResult)
        }

        // 3. Fallback: direct HTML source scan for embedded audio/iframe stream links
        val htmlFallback = scanHtmlForStreamFallback(cleanUrl)
        if (htmlFallback != null) {
            return Result.success(htmlFallback)
        }

        return Result.failure(
            IllegalStateException(
                "Não foi possível detectar automaticamente o fluxo de áudio nesta página. " +
                    "Verifique a conexão ou informe o link direto do stream (.mp3, .aac ou .m3u8)."
            )
        )
    }

    fun isValidHttpUrl(url: String): Boolean {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        return (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
    }

    private suspend fun probeDirectAudioUrl(url: String): ExtractedStreamResult? =
        withContext(Dispatchers.IO) {
            val lower = url.lowercase(Locale.ROOT)
            if (isIgnoredStaticAsset(lower)) return@withContext null

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", MOBILE_USER_AGENT)
                .header("Icy-MetaData", "0")
                .header("Accept", "*/*")
                .get()
                .build()

            runCatching {
                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful && response.code != 206) return@use null
                    val finalUrl = response.request.url.toString()
                    val contentType = response.header("Content-Type")?.lowercase(Locale.ROOT).orEmpty()
                    val hasIcyHeader = response.headers.names().any {
                        it.startsWith("icy-", ignoreCase = true)
                    }

                    // Handle .pls / .m3u playlist pointers
                    if (contentType.contains("scpls") ||
                        contentType.contains("audio/x-mpegurl") ||
                        finalUrl.lowercase(Locale.ROOT).endsWith(".pls") ||
                        finalUrl.lowercase(Locale.ROOT).endsWith(".m3u")
                    ) {
                        val bodyText = response.body?.string()?.take(8192).orEmpty()
                        if (bodyText.contains("#EXT-X-", ignoreCase = true)) {
                            return@use ExtractedStreamResult(
                                streamUrl = finalUrl,
                                contentType = contentType,
                                isHls = true
                            )
                        }
                        val extracted = parsePlaylistForStreamUrl(bodyText)
                        if (extracted != null) {
                            return@use ExtractedStreamResult(
                                streamUrl = extracted,
                                contentType = "audio/mpeg",
                                isHls = extracted.lowercase(Locale.ROOT).contains(".m3u8")
                            )
                        }
                    }

                    // HLS manifest
                    if (contentType.contains("mpegurl") ||
                        finalUrl.lowercase(Locale.ROOT).contains(".m3u8")
                    ) {
                        return@use ExtractedStreamResult(
                            streamUrl = finalUrl,
                            contentType = contentType.ifBlank { "application/vnd.apple.mpegurl" },
                            isHls = true
                        )
                    }

                    // Direct audio / Icecast / Shoutcast
                    if (contentType.startsWith("audio/") ||
                        contentType.contains("application/ogg") ||
                        contentType.contains("application/octet-stream") && (hasIcyHeader || looksLikeAudioUrl(finalUrl)) ||
                        hasIcyHeader
                    ) {
                        return@use ExtractedStreamResult(
                            streamUrl = finalUrl,
                            contentType = contentType.ifBlank { "audio/mpeg" },
                            isHls = false
                        )
                    }
                    null
                }
            }.getOrNull()
        }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun extractViaHiddenWebView(pageUrl: String): ExtractedStreamResult? {
        val deferred = CompletableDeferred<ExtractedStreamResult?>()
        val probeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val probedCandidates = ConcurrentHashMap.newKeySet<String>()
        var webView: WebView? = null

        try {
            withContext(Dispatchers.Main) {
                val hiddenWebView = WebView(context.applicationContext).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    settings.loadsImagesAutomatically = false
                    settings.blockNetworkImage = true
                    settings.userAgentString = MOBILE_USER_AGENT
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                }
                webView = hiddenWebView

                hiddenWebView.webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): WebResourceResponse? {
                        val reqUrl = request?.url?.toString() ?: return null
                        if (deferred.isCompleted) return null

                        val lower = reqUrl.lowercase(Locale.ROOT)
                        if (isIgnoredStaticAsset(lower)) return null

                        if (isStrongDirectAudioUrl(lower)) {
                            val isHls = lower.contains(".m3u8")
                            deferred.complete(
                                ExtractedStreamResult(
                                    streamUrl = reqUrl,
                                    contentType = if (isHls) "application/vnd.apple.mpegurl" else "audio/mpeg",
                                    isHls = isHls
                                )
                            )
                            return null
                        }

                        if (looksLikeCandidateStream(lower) && probedCandidates.add(reqUrl)) {
                            probeScope.launch {
                                val verified = probeDirectAudioUrl(reqUrl)
                                if (verified != null && !deferred.isCompleted) {
                                    deferred.complete(verified)
                                }
                            }
                        }

                        return super.shouldInterceptRequest(view, request)
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        if (deferred.isCompleted) return
                        triggerAutoPlayAndInspectDom(view) { foundUrl ->
                            if (!deferred.isCompleted && isValidHttpUrl(foundUrl) && probedCandidates.add(foundUrl)) {
                                probeScope.launch {
                                    val verified = probeDirectAudioUrl(foundUrl)
                                    if (verified != null && !deferred.isCompleted) {
                                        deferred.complete(verified)
                                    } else if (isStrongDirectAudioUrl(foundUrl.lowercase(Locale.ROOT)) && !deferred.isCompleted) {
                                        deferred.complete(
                                            ExtractedStreamResult(
                                                streamUrl = foundUrl,
                                                isHls = foundUrl.lowercase(Locale.ROOT).contains(".m3u8")
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                hiddenWebView.loadUrl(pageUrl)
            }

            // Re-trigger DOM play click once after scripts finish hydrating
            val retryTriggerJob = probeScope.launch(Dispatchers.Main) {
                delay(4500L)
                if (!deferred.isCompleted && isActive) {
                    triggerAutoPlayAndInspectDom(webView) { foundUrl ->
                        if (!deferred.isCompleted && isValidHttpUrl(foundUrl) && probedCandidates.add(foundUrl)) {
                            probeScope.launch {
                                val verified = probeDirectAudioUrl(foundUrl)
                                if (verified != null && !deferred.isCompleted) {
                                    deferred.complete(verified)
                                }
                            }
                        }
                    }
                }
            }

            val result = withTimeoutOrNull(EXTRACTION_TIMEOUT_MS) {
                deferred.await()
            }
            retryTriggerJob.cancel()
            return result
        } finally {
            probeScope.cancel()
            withContext(Dispatchers.Main) {
                runCatching {
                    webView?.stopLoading()
                    webView?.webViewClient = WebViewClient()
                    webView?.loadUrl("about:blank")
                    webView?.clearHistory()
                    webView?.removeAllViews()
                    webView?.destroy()
                }
                webView = null
            }
        }
    }

    private fun triggerAutoPlayAndInspectDom(
        webView: WebView?,
        onCandidateFound: (String) -> Unit
    ) {
        if (webView == null) return
        val js = """
            (function() {
                var found = [];
                var audios = document.querySelectorAll('audio, video, source');
                for (var i = 0; i < audios.length; i++) {
                    var src = audios[i].currentSrc || audios[i].src || audios[i].getAttribute('src');
                    if (src && src.indexOf('http') === 0) { found.push(src); }
                    if (typeof audios[i].play === 'function') {
                        try { audios[i].muted = true; audios[i].play(); } catch(e) {}
                    }
                }
                var btns = document.querySelectorAll(
                    'button, a, div, span, i'
                );
                var clicked = 0;
                for (var j = 0; j < btns.length && clicked < 4; j++) {
                    var el = btns[j];
                    var label = ((el.className || '') + ' ' + (el.id || '') + ' ' + (el.getAttribute('aria-label') || '') + ' ' + (el.getAttribute('title') || '')).toLowerCase();
                    if (label.indexOf('play') !== -1 || label.indexOf('ouvir') !== -1 || label.indexOf('ao-vivo') !== -1 || label.indexOf('player') !== -1) {
                        try { el.click(); clicked++; } catch(e) {}
                    }
                }
                var html = document.documentElement ? document.documentElement.innerHTML : '';
                var matches = html.match(/https?:\/\/[^\s"'<>]+(\.mp3|\.aac|\.m3u8|;stream\.mp3|\/stream|\/live|icecast|shoutcast|zeno\.fm|azuracast|brlogic|maxcast|jmvstream|voxstream|crossradio)[^\s"'<>]*/gi);
                if (matches) {
                    for (var k = 0; k < matches.length && k < 6; k++) { found.push(matches[k]); }
                }
                return found.join('||');
            })();
        """.trimIndent()

        runCatching {
            webView.evaluateJavascript(js) { raw ->
                if (raw.isNullOrBlank() || raw == "null" || raw == "\"\"") return@evaluateJavascript
                val cleaned = raw.trim('"').replace("\\/", "/")
                cleaned.split("||")
                    .map { it.trim() }
                    .filter { it.startsWith("http://") || it.startsWith("https://") }
                    .forEach(onCandidateFound)
            }
        }
    }

    private suspend fun scanHtmlForStreamFallback(pageUrl: String): ExtractedStreamResult? =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(pageUrl)
                .header("User-Agent", MOBILE_USER_AGENT)
                .get()
                .build()

            val html = runCatching {
                okHttpClient.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    resp.body?.string()?.take(250_000)
                }
            }.getOrNull() ?: return@withContext null

            val regex = Regex(
                """https?://[^\s"'<>\\]+(?:\.mp3|\.aac|\.m3u8|;stream\.mp3|/stream|/live|icecast|shoutcast|zeno\.fm|azuracast|brlogic|maxcast|jmvstream|voxstream|crossradio|sonicpanel|centova)[^\s"'<>\\]*""",
                RegexOption.IGNORE_CASE
            )

            val candidates = regex.findAll(html)
                .map { it.value.replace("\\/", "/").trimEnd('"', '\'', ',', ';') }
                .distinct()
                .take(8)
                .toList()

            for (candidate in candidates) {
                val verified = probeDirectAudioUrl(candidate)
                if (verified != null) return@withContext verified
            }
            null
        }

    private fun parsePlaylistForStreamUrl(content: String): String? {
        val lines = content.lines().map { it.trim() }
        // PLS format: File1=http://...
        lines.firstOrNull { it.startsWith("File", ignoreCase = true) && it.contains("=") }
            ?.substringAfter("=")
            ?.trim()
            ?.takeIf { isValidHttpUrl(it) }
            ?.let { return it }

        // M3U format: first non-comment HTTP URL
        return lines.firstOrNull { !it.startsWith("#") && isValidHttpUrl(it) }
    }

    private fun isIgnoredStaticAsset(lowerUrl: String): Boolean {
        val pathPart = lowerUrl.substringBefore("?").substringBefore("#")
        if (IGNORED_EXTENSIONS.any { pathPart.endsWith(it) }) return true
        if (IGNORED_HOSTS.any { lowerUrl.contains(it) }) return true
        return false
    }

    private fun isStrongDirectAudioUrl(lowerUrl: String): Boolean {
        val pathPart = lowerUrl.substringBefore("?").substringBefore("#")
        if (pathPart.endsWith(".mp3") ||
            pathPart.endsWith(".aac") ||
            pathPart.endsWith(".aacp") ||
            pathPart.endsWith(".m3u8") ||
            pathPart.endsWith(".ogg") ||
            pathPart.endsWith(".opus") ||
            lowerUrl.contains(";stream.mp3")
        ) {
            return true
        }
        return false
    }

    private fun looksLikeAudioUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.ROOT)
        return DIRECT_AUDIO_EXTENSIONS.any { lower.contains(it) } ||
            STREAM_KEYWORDS.any { lower.contains(it) }
    }

    private fun looksLikeCandidateStream(lowerUrl: String): Boolean {
        if (looksLikeAudioUrl(lowerUrl)) return true
        // Common Shoutcast / Icecast non-standard streaming ports
        val portMatch = Regex(""":(7\d{3}|8\d{3}|9\d{3}|1\d{4})(/|$)""").containsMatchIn(lowerUrl)
        return portMatch && !lowerUrl.endsWith(".html") && !lowerUrl.endsWith(".php")
    }
}
