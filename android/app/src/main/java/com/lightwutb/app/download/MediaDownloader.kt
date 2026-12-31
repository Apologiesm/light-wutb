package com.lightwutb.app.download

import android.app.DownloadManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.util.Log
import kotlinx.coroutines.CancellationException
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

private const val TAG = "LightWutbDownload"
private const val EXTRACTOR_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
private const val MAX_PLAYLIST_ITEMS = 50
private const val MAX_EXTRACTOR_RESPONSE_BYTES = 8 * 1024 * 1024

enum class DownloadKind { VIDEO, AUDIO }

enum class DownloadTargetKind { SINGLE, PLAYLIST }

data class DownloadOption(
    val kind: DownloadKind,
    val label: String,
    val detail: String,
    val url: String,
    val fileName: String,
    val mimeType: String,
    val targetKind: DownloadTargetKind = DownloadTargetKind.SINGLE
)

data class ResolvedDownload(
    val title: String,
    val targetKind: DownloadTargetKind,
    val videoOptions: List<DownloadOption> = emptyList(),
    val audioOption: DownloadOption? = null,
    val playlistItems: Int = 0
)

sealed interface DownloadUiState {
    data object Idle : DownloadUiState
    data object Resolving : DownloadUiState
    data class Ready(val media: ResolvedDownload) : DownloadUiState
    data class Enqueuing(val media: ResolvedDownload, val kind: DownloadKind, val done: Int, val total: Int) : DownloadUiState
    data class Error(val message: String) : DownloadUiState
}

/**
 * Resolves YouTube video/audio stream URLs with NewPipeExtractor and hands the actual transfer
 * to the system DownloadManager, which writes to Downloads/LightWutb/ and shows progress in the
 * notification shade. No download is ever proxied through the app process.
 */
object MediaDownloader {

    @Volatile
    private var extractorInitialized = false

    @Synchronized
    private fun ensureExtractorInitialized() {
        if (extractorInitialized) return
        NewPipe.init(ExtractorDownloader())
        extractorInitialized = true
    }

    /** Returns the URL when it is a downloadable YouTube / YT Music page, otherwise null. */
    fun downloadableUrl(rawUrl: String?): String? {
        val url = rawUrl?.trim().orEmpty()
        if (url.isEmpty()) return null
        return try {
            val uri = Uri.parse(url)
            val scheme = uri.scheme?.lowercase(Locale.US)
            if (scheme != "https" && scheme != "http") return null
            val host = uri.host?.lowercase(Locale.US) ?: return null
            if (host !in DOWNLOAD_HOSTS) return null
            val path = uri.path ?: ""
            when {
                path == "/watch" && !uri.getQueryParameter("v").isNullOrBlank() -> url
                path.startsWith("/shorts/") &&
                    path.removePrefix("/shorts/").substringBefore("/").isNotBlank() -> url
                path == "/playlist" && !uri.getQueryParameter("list").isNullOrBlank() -> url
                else -> null
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun isPlaylistUrl(rawUrl: String?): Boolean {
        val url = rawUrl?.trim().orEmpty()
        if (url.isEmpty()) return false
        return try {
            val uri = Uri.parse(url)
            val path = uri.path ?: ""
            path == "/playlist" && !uri.getQueryParameter("list").isNullOrBlank()
        } catch (_: Throwable) {
            false
        }
    }

    /** Blocking network + JS-player work: always call from Dispatchers.IO. */
    fun resolve(rawUrl: String): ResolvedDownload {
        val url = downloadableUrl(rawUrl)
            ?: throw IllegalArgumentException("Open a YouTube video, short, or playlist before downloading")
        ensureExtractorInitialized()
        return if (isPlaylistUrl(url)) resolvePlaylist(url) else resolveSingle(url)
    }

    private fun resolveSingle(url: String): ResolvedDownload {
        val service = NewPipe.getServiceByUrl(url)
        val info = StreamInfo.getInfo(service, url)
        if (info.streamType != StreamType.VIDEO_STREAM) {
            throw IllegalStateException("Only regular videos and Shorts can be downloaded")
        }
        val title = info.name?.trim().orEmpty().ifBlank { "Light Wutb video" }
        val mediaId = extractMediaId(url).ifBlank { "video" }
        val safeBase = sanitizeFileName(title).take(50).trim().ifBlank { "Light Wutb video" }
        val durationSeconds = info.duration.coerceAtLeast(0L)

        val videoOptions = pickVideoOptions(info, safeBase, mediaId, durationSeconds)
        val audioOption = pickBestAudioOption(info, safeBase, mediaId, durationSeconds)

        if (videoOptions.isEmpty() && audioOption == null) {
            throw IllegalStateException("This video has no downloadable streams")
        }
        Log.i(TAG, "Resolved streams for $mediaId: video=${videoOptions.size} audio=${audioOption?.label ?: "none"}")
        return ResolvedDownload(
            title = title,
            targetKind = DownloadTargetKind.SINGLE,
            videoOptions = videoOptions,
            audioOption = audioOption
        )
    }

    private fun resolvePlaylist(url: String): ResolvedDownload {
        val service = NewPipe.getServiceByUrl(url)
        val info = PlaylistInfo.getInfo(service, url)
        val title = info.name?.trim().orEmpty().ifBlank { "Light Wutb playlist" }
        val safeBase = sanitizeFileName(title).take(50).trim().ifBlank { "Light Wutb playlist" }
        val items = info.relatedItems ?: emptyList()
        val count = items.size.coerceAtMost(MAX_PLAYLIST_ITEMS)
        if (count <= 0) {
            throw IllegalStateException("This playlist has no downloadable items")
        }
        val suffix = if (items.size > MAX_PLAYLIST_ITEMS) " (first $MAX_PLAYLIST_ITEMS)" else ""
        val audio = DownloadOption(
            kind = DownloadKind.AUDIO,
            label = "Audio album",
            detail = "$count tracks$suffix · saved as M4A when available",
            url = url,
            fileName = "$safeBase.m4a",
            mimeType = "audio/mp4",
            targetKind = DownloadTargetKind.PLAYLIST
        )
        val video = DownloadOption(
            kind = DownloadKind.VIDEO,
            label = "Video playlist",
            detail = "$count items$suffix · MP4 when available; items without a muxed MP4 may save as video-only or be skipped",
            url = url,
            fileName = "$safeBase.mp4",
            mimeType = "video/mp4",
            targetKind = DownloadTargetKind.PLAYLIST
        )
        Log.i(TAG, "Resolved playlist $title with $count items")
        return ResolvedDownload(
            title = title,
            targetKind = DownloadTargetKind.PLAYLIST,
            videoOptions = listOf(video),
            audioOption = audio,
            playlistItems = count
        )
    }

    private fun pickVideoOptions(
        info: StreamInfo,
        safeBase: String,
        mediaId: String,
        durationSeconds: Long
    ): List<DownloadOption> {
        // Muxed progressive MP4 video already contains audio, so no muxing step is needed.
        val muxedVideos = info.videoStreams
            .filter {
                !it.isVideoOnly &&
                    it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP &&
                    !it.content.isNullOrBlank() &&
                    it.format == MediaFormat.MPEG_4
            }
            .sortedWith(compareByDescending<VideoStream> { it.height }.thenByDescending { it.bitrate })

        val seenHeights = linkedSetOf<Int>()
        val options = mutableListOf<DownloadOption>()
        for (stream in muxedVideos) {
            val h = stream.height.coerceAtLeast(0)
            val key = if (h > 0) h else -options.size
            if (!seenHeights.add(key)) continue
            val resolution = stream.resolution.ifBlank { if (h > 0) "${h}p" else "MP4" }
            val size = estimateSize(stream.itagItem?.contentLength ?: 0L, stream.bitrate, durationSeconds)
            options += DownloadOption(
                kind = DownloadKind.VIDEO,
                label = "Video · MP4 $resolution",
                detail = buildString {
                    append("With audio")
                    if (size > 0L) append(" · ").append(formatBytes(size))
                },
                url = stream.content.orEmpty(),
                fileName = "$safeBase [$mediaId] $resolution.mp4".replace(Regex("\\s+"), " "),
                mimeType = "video/mp4"
            )
        }

        // Fallback when no muxed format is offered: best 1080p-or-lower video-only MP4.
        if (options.isEmpty()) {
            val videoOnly = info.videoOnlyStreams
                .filter {
                    it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP &&
                        !it.content.isNullOrBlank() &&
                        it.format == MediaFormat.MPEG_4
                }
                .sortedWith(compareByDescending<VideoStream> { it.height }.thenByDescending { it.bitrate })
            val seenVideoOnly = linkedSetOf<Int>()
            for (stream in videoOnly) {
                val h = stream.height.coerceAtLeast(0)
                val key = if (h > 0) h else -options.size
                if (!seenVideoOnly.add(key)) continue
                val resolution = stream.resolution.ifBlank { if (h > 0) "${h}p" else "MP4" }
                val size = estimateSize(stream.itagItem?.contentLength ?: 0L, stream.bitrate, durationSeconds)
                options += DownloadOption(
                    kind = DownloadKind.VIDEO,
                    label = "Video · MP4 $resolution",
                    detail = buildString {
                        append("Video only")
                        if (size > 0L) append(" · ").append(formatBytes(size))
                    },
                    url = stream.content.orEmpty(),
                    fileName = "$safeBase [$mediaId] $resolution video-only.mp4".replace(Regex("\\s+"), " "),
                    mimeType = "video/mp4"
                )
            }
        }

        return options
    }

    private fun pickBestAudioOption(
        info: StreamInfo,
        safeBase: String,
        mediaId: String,
        durationSeconds: Long
    ): DownloadOption? {
        // Prefer M4A (AAC) audio and the highest average bitrate available.
        val chosenAudio = info.audioStreams
            .filter { !it.content.isNullOrBlank() }
            .sortedWith(
                compareByDescending<AudioStream> { if (it.format == MediaFormat.M4A) 1 else 0 }
                    .thenByDescending { it.averageBitrate }
            )
            .firstOrNull()
        return chosenAudio?.let { stream ->
            val format = stream.format ?: MediaFormat.M4A
            val suffix = format.suffix.ifBlank { "m4a" }
            val kbps = stream.averageBitrate / 1000
            val size = estimateSize(stream.itagItem?.contentLength ?: 0L, stream.averageBitrate, durationSeconds)
            DownloadOption(
                kind = DownloadKind.AUDIO,
                label = "Audio only · ${format.name.uppercase(Locale.US)}" + if (kbps > 0) " $kbps kbps" else "",
                detail = buildString {
                    append("Audio only, no video")
                    if (size > 0L) append(" · ").append(formatBytes(size))
                },
                url = stream.content.orEmpty(),
                fileName = "$safeBase [$mediaId].$suffix".replace(Regex("\\s+"), " "),
                mimeType = format.mimeType.ifBlank { "audio/mp4" }
            )
        }
    }

    /** Enqueues a single resolved stream in DownloadManager. */
    fun enqueue(context: Context, option: DownloadOption, title: String): Long {
        requireStoragePermission(context)
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
            ?: throw IllegalStateException("Download manager is unavailable on this device")
        val subDir = if (option.kind == DownloadKind.AUDIO) "Music" else "Videos"
        val request = DownloadManager.Request(Uri.parse(option.url))
            .setTitle(title.replace('\n', ' ').trim().take(120).ifBlank { option.fileName })
            .setDescription("Light Wutb · " + if (option.kind == DownloadKind.AUDIO) "Audio" else "Video")
            .setMimeType(option.mimeType)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "LightWutb/$subDir/" + option.fileName)
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(true)
            .addRequestHeader("User-Agent", EXTRACTOR_USER_AGENT)
        return manager.enqueue(request)
    }

    /**
     * Resolves and enqueues every item in a playlist (up to [MAX_PLAYLIST_ITEMS]).
     * Blocking: call from Dispatchers.IO. Reports progress via [onProgress].
     */
    fun enqueuePlaylist(
        context: Context,
        playlistUrl: String,
        kind: DownloadKind,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Int {
        requireStoragePermission(context)
        ensureExtractorInitialized()
        val service = NewPipe.getServiceByUrl(playlistUrl)
        val info = PlaylistInfo.getInfo(service, playlistUrl)
        val items = (info.relatedItems ?: emptyList()).take(MAX_PLAYLIST_ITEMS)
        if (items.isEmpty()) throw IllegalStateException("This playlist has no downloadable items")
        val total = items.size
        var enqueued = 0
        for ((index, item) in items.withIndex()) {
            onProgress(index, total)
            val itemUrl = item.url ?: continue
            try {
                val resolved = resolveSingle(itemUrl)
                val option = when (kind) {
                    DownloadKind.AUDIO -> resolved.audioOption ?: resolved.videoOptions.firstOrNull()
                    DownloadKind.VIDEO -> resolved.videoOptions.firstOrNull() ?: resolved.audioOption
                } ?: continue
                enqueue(context, option, resolved.title)
                enqueued++
            } catch (t: Throwable) {
                Log.w(TAG, "Skipping playlist item ${item.name}: ${t.message}")
            }
        }
        onProgress(total, total)
        if (enqueued == 0) throw IllegalStateException("No downloadable streams were found in this playlist")
        return enqueued
    }

    private fun requireStoragePermission(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            throw IllegalStateException("Storage permission is required to save into Downloads on Android 8-9")
        }
    }

    /** Debug-only linkage check used by the emulator smoke test. */
    fun runSelfTest(url: String) {
        Log.i(TAG, "Self-test starting")
        try {
            val resolved = resolve(url)
            Log.i(
                TAG,
                "Self-test result video=${resolved.videoOptions.firstOrNull()?.label ?: "none"} audio=${resolved.audioOption?.label ?: "none"}"
            )
        } catch (t: Throwable) {
            val message = t.message.orEmpty().replace('\n', ' ').take(180)
            Log.w(TAG, "Self-test error ${t.javaClass.name}: $message", t)
        }
    }

    fun friendlyError(t: Throwable): String {
        if (t is CancellationException) throw t
        val root = generateSequence(t) { it.cause }.lastOrNull() ?: t
        val raw = generateSequence(t) { it.cause }
            .joinToString(" ") { it.message.orEmpty() }
            .replace('\n', ' ')
            .trim()
        val lower = raw.lowercase(Locale.US)
        val type = root::class.java.simpleName.lowercase(Locale.US)

        return when {
            root is java.net.UnknownHostException ||
                root is java.net.NoRouteToHostException ||
                root is java.net.ConnectException ||
                lower.contains("unable to resolve host") ||
                lower.contains("no address associated with hostname") ->
                "No internet connection. Check your connection and try again."

            root is java.net.SocketTimeoutException || lower.contains("timed out") ->
                "The connection took too long. Check your connection and try again."

            root is ReCaptchaException ||
                lower.contains("recaptcha") ||
                lower.contains("not a bot") ||
                lower.contains("sign in to confirm") ->
                "YouTube asked for a quick check. Play the video for a moment, then try again."

            lower.contains("age") && (lower.contains("confirm") || lower.contains("restricted") || lower.contains("verification")) ||
                (type.contains("age") && type.contains("restrict")) ->
                "This video needs age confirmation and can't be downloaded here."

            type.contains("georestriction") || lower.contains("not available in your country") || lower.contains("geo restricted") ->
                "This video is not available in your region."

            type.contains("paid") || type.contains("premium") || lower.contains("paid content") ->
                "This video needs a paid membership and can't be downloaded."

            type.contains("private") || lower.contains("private video") ->
                "This video is private and can't be downloaded."

            type.contains("sign") && type.contains("in") ->
                "This video needs sign-in confirmation and can't be downloaded."

            lower.contains("copyright") ->
                "This video is blocked by copyright and can't be downloaded."

            lower.contains("drm") || type.contains("drm") ->
                "This video is protected and can't be downloaded."

            root is java.io.IOException && (lower.contains("403") || lower.contains("forbidden")) ->
                "The media link was blocked. Try again, or try a different format."

            lower.contains("429") || lower.contains("too many requests") ->
                "YouTube is rate limiting requests right now. Try again later."

            type.contains("playlist") ->
                "This playlist could not be loaded. Try again."

            type.contains("extract") || type.contains("parsing") || lower.contains("could not extract") || lower.contains("parser") ->
                "This video could not be read right now. Try again later."

            lower.contains("unsupported") || type.contains("unsupported") ->
                "This format is not supported for download."

            type.contains("unavailable") || lower.contains("unavailable") || lower.contains("not available") ->
                "This video is not available for download."

            else ->
                "This media could not be downloaded right now. Try again later."
        }
    }

    private val DOWNLOAD_HOSTS = setOf(
        "youtube.com",
        "www.youtube.com",
        "m.youtube.com",
        "music.youtube.com"
    )
}

/** Minimal HttpURLConnection downloader for NewPipeExtractor; no OkHttp dependency needed. */
private class ExtractorDownloader : Downloader() {
    override fun execute(request: Request): Response {
        val targetUrl = request.url()
        val connection = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = request.httpMethod()
            connectTimeout = 15_000
            readTimeout = 25_000
            instanceFollowRedirects = true
            useCaches = false
            // Browser-like defaults; headers explicitly requested by the extractor override these.
            setRequestProperty("User-Agent", EXTRACTOR_USER_AGENT)
            setRequestProperty("Accept-Language", "en-US,en;q=0.9")
        }
        try {
            request.headers()?.forEach { (name, values) ->
                if (values.isNotEmpty()) {
                    connection.setRequestProperty(name, values.joinToString(", "))
                }
            }
            val bodyBytes = request.dataToSend()
            if (bodyBytes != null && bodyBytes.isNotEmpty()) {
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(bodyBytes.size)
                connection.outputStream.use { it.write(bodyBytes) }
            }
            val responseCode = connection.responseCode
            val responseMessage = connection.responseMessage ?: ""
            val latestUrl = connection.url?.toString() ?: targetUrl
            val headers = HashMap<String, List<String>>()
            val headerFields = connection.headerFields
            if (headerFields != null) {
                for ((key, value) in headerFields) {
                    if (key != null && value != null) headers[key] = ArrayList(value)
                }
            }
            val stream = if (responseCode in 200..299) {
                runCatching { connection.inputStream }.getOrNull()
            } else {
                connection.errorStream
            }
            val body = stream?.use { input ->
                val buffer = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(8 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(chunk)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_EXTRACTOR_RESPONSE_BYTES) {
                        throw java.io.IOException("Response too large")
                    }
                    buffer.write(chunk, 0, read)
                }
                buffer.toString(Charsets.UTF_8.name())
            }.orEmpty()
            if (responseCode == 429) {
                throw ReCaptchaException("ReCaptcha challenge requested", targetUrl)
            }
            return Response(responseCode, responseMessage, headers, body, latestUrl)
        } finally {
            connection.disconnect()
        }
    }
}

private fun extractMediaId(url: String): String {
    val uri = Uri.parse(url)
    val path = uri.path ?: ""
    return when {
        path == "/watch" -> uri.getQueryParameter("v").orEmpty()
        path.startsWith("/shorts/") -> path.removePrefix("/shorts/").substringBefore("/")
        else -> ""
    }
}

fun sanitizeFileName(input: String): String {
    val cleaned = input
        .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .trim('.')
    return cleaned.ifBlank { "Light Wutb video" }
}

private fun estimateSize(contentLength: Long, bitrate: Int, durationSeconds: Long): Long {
    if (contentLength > 0L) return contentLength
    if (bitrate > 0 && durationSeconds > 0L) return bitrate.toLong() * durationSeconds / 8L
    return 0L
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return ""
    val kb = bytes / 1024.0
    return when {
        kb >= 1024.0 * 1024.0 -> String.format(Locale.US, "%.2f GB", kb / (1024.0 * 1024.0))
        kb >= 1024.0 -> String.format(Locale.US, "%.1f MB", kb / 1024.0)
        else -> String.format(Locale.US, "%.0f KB", kb)
    }
}