package com.lightwutb.app.playback

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.util.Log
import androidx.core.content.ContextCompat
import com.lightwutb.app.data.AppSettings
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

data class VideoPlaybackState(
    val hasMedia: Boolean = false,
    val isPlaying: Boolean = false,
    val title: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val positionSec: Double = 0.0,
    val isFullscreen: Boolean = false
)

/**
 * Process-wide bridge between the in-page YouTube <video>/<audio> element (MediaJsBridge), the
 * MediaSessionCompat, the mediaPlayback foreground service, and notification / lock-screen
 * transport controls.
 *
 * All mutable state lives on the main thread; JS bridge callbacks hop onto it first.
 */
object PlaybackCoordinator {
    private const val TAG = "LightWutbPlayback"
    private const val PIP_TAG = "LightWutbPip"
    private const val ARTWORK_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    private const val MAX_ARTWORK_BYTES = 2 * 1024 * 1024
    private const val MAX_ARTWORK_DIM_PX = 512

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var appContext: Context? = null

    private var commandOwner: Any? = null
    private var commandHandler: ((String) -> Unit)? = null
    private var permissionRequester: (() -> Unit)? = null
    private var videoStateListener: ((VideoPlaybackState) -> Unit)? = null
    private var permissionAsked = false

    private var hasMedia = false
    private var isPlaying = false
    private var title = ""
    private var artist = ""
    @Volatile
    private var artworkUrl = ""
    private var artworkBitmap: Bitmap? = null
    private var videoWidth = 0
    private var videoHeight = 0
    private var positionSec = 0.0
    private var isFullscreen = false
    private var serviceStarted = false
    private var suppressedUntilNextPlay = false
    private var userExplicitlyPaused = false
    private var mediaSession: MediaSessionCompat? = null

    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus = false
    private var pausedByAudioFocusLoss = false

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { change ->
        mainHandler.post { handleAudioFocusChange(change) }
    }

    private val artworkExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "light-wutb-artwork").apply { isDaemon = true }
    }

    fun init(context: Context) {
        if (appContext == null) appContext = context.applicationContext
    }

    /** The Compose screen registers a lambda that evaluates the media command in its WebView. */
    fun bindWebCommands(owner: Any, handler: (String) -> Unit) {
        commandOwner = owner
        commandHandler = handler
    }

    fun unbindWebCommands(owner: Any) {
        if (commandOwner === owner) {
            commandOwner = null
            commandHandler = null
        }
    }

    /** Bound by MainActivity only while resumed, so notification permission prompts are foreground-safe. */
    fun bindPermissionRequester(requester: (() -> Unit)?) {
        permissionRequester = requester
    }

    /** Bound by MainActivity so PiP params (aspect ratio / auto-enter / actions) stay in sync. */
    fun bindVideoStateListener(listener: ((VideoPlaybackState) -> Unit)?) {
        videoStateListener = listener
        if (listener != null) {
            listener(currentVideoState())
        }
    }

    /** Called from MediaJsBridge on the WebView JavaBridge thread. */
    fun onMediaState(
        rawTitle: String?,
        rawArtist: String?,
        rawArtworkUrl: String?,
        playing: Boolean,
        mediaPresent: Boolean,
        width: Int = 0,
        height: Int = 0,
        positionSeconds: Double = 0.0,
        fullscreen: Boolean = false
    ) {
        val cleanTitle = rawTitle?.replace('\n', ' ')?.trim().orEmpty()
        val cleanArtist = rawArtist?.replace('\n', ' ')?.trim().orEmpty()
        val cleanArtwork = rawArtworkUrl?.trim().orEmpty()
        mainHandler.post {
            handleState(
                cleanTitle,
                cleanArtist,
                cleanArtwork,
                playing,
                mediaPresent,
                width.coerceAtLeast(0),
                height.coerceAtLeast(0),
                positionSeconds.coerceAtLeast(0.0),
                fullscreen
            )
        }
    }

    private fun handleState(
        newTitle: String,
        newArtist: String,
        newArtwork: String,
        playing: Boolean,
        present: Boolean,
        width: Int,
        height: Int,
        positionSeconds: Double,
        fullscreen: Boolean
    ) {
        val ctx = appContext ?: return
        val titleChanged = newTitle.isNotBlank() && newTitle != title
        val artistChanged = present && newArtist != artist
        val artworkChanged = present && newArtwork != artworkUrl
        val wasPlaying = isPlaying
        val wasPresent = hasMedia
        val oldState = currentVideoState()

        if (titleChanged) title = newTitle
        if (artistChanged) artist = newArtist
        hasMedia = present
        isPlaying = present && playing
        videoWidth = if (present) width else 0
        videoHeight = if (present) height else 0
        positionSec = if (present) positionSeconds else 0.0
        isFullscreen = present && fullscreen

        if (wasPlaying != isPlaying) {
            Log.i(
                PIP_TAG,
                "Play state: $wasPlaying -> $isPlaying present=$present fullscreen=$fullscreen " +
                    "userPaused=$userExplicitlyPaused suppressed=$suppressedUntilNextPlay"
            )
        }

        if (isPlaying) {
            suppressedUntilNextPlay = false
            userExplicitlyPaused = false
            if (!wasPlaying) askForNotificationPermissionOnce()
            requestAudioFocusIfNeeded()
        } else if (!pausedByAudioFocusLoss) {
            abandonAudioFocusIfHeld()
        }

        val newState = currentVideoState()
        if (newState != oldState) {
            videoStateListener?.invoke(newState)
        }

        if (!AppSettings.isBackgroundPlayEnabled(ctx)) {
            stopService(ctx)
            return
        }

        val shouldBeActive = hasMedia && (isPlaying || serviceStarted) && !suppressedUntilNextPlay
        if (shouldBeActive) {
            val mediaChanged = !wasPresent || wasPlaying != isPlaying
            if (mediaChanged || titleChanged || artistChanged || !serviceStarted) {
                publishState(ctx)
            }
            if (artworkChanged) loadArtwork(newArtwork)
        } else if (serviceStarted || mediaSession != null) {
            stopService(ctx)
        }
    }

    private fun loadArtwork(url: String) {
        artworkUrl = url
        if (url.isBlank()) {
            artworkBitmap = null
            refreshMetadataIfActive()
            return
        }
        if (!url.startsWith("http", ignoreCase = true)) {
            artworkBitmap = null
            refreshMetadataIfActive()
            return
        }
        artworkExecutor.execute {
            if (artworkUrl != url) return@execute
            val bitmap = fetchArtwork(url)
            mainHandler.post {
                if (artworkUrl == url) {
                    artworkBitmap = bitmap
                    refreshMetadataIfActive()
                }
            }
        }
    }

    private fun fetchArtwork(url: String): Bitmap? {
        if (artworkUrl != url) return null
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 8_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", ARTWORK_USER_AGENT)
                setRequestProperty("Accept", "image/*,*/*;q=0.8")
            }
            if (artworkUrl != url) return null
            if (connection.responseCode !in 200..299) return null
            val bytes = connection.inputStream.use { input ->
                val buffer = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(8 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(chunk)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_ARTWORK_BYTES) return null
                    buffer.write(chunk, 0, read)
                }
                buffer.toByteArray()
            }
            if (artworkUrl != url || bytes.isEmpty()) return null
            decodeArtwork(bytes)
        } catch (t: Throwable) {
            Log.w(TAG, "Artwork fetch failed", t)
            null
        } finally {
            connection?.disconnect()
        }
    }

    private fun decodeArtwork(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val srcW = bounds.outWidth
        val srcH = bounds.outHeight
        if (srcW <= 0 || srcH <= 0) return null

        var sample = 1
        while (srcW / sample > MAX_ARTWORK_DIM_PX * 2 || srcH / sample > MAX_ARTWORK_DIM_PX * 2) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample.coerceAtLeast(1)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    private fun refreshMetadataIfActive() {
        val ctx = appContext ?: return
        if (hasMedia && !suppressedUntilNextPlay && (isPlaying || serviceStarted)) {
            publishState(ctx)
        }
    }

    /** Handles notification actions and MediaSession transport callbacks. */
    fun onCommand(command: String) {
        mainHandler.post {
            val ctx = appContext ?: return@post
            when (command) {
                PlaybackService.CMD_PLAY -> {
                    Log.i(PIP_TAG, "User command=PLAY (userExplicitlyPaused=false)")
                    userExplicitlyPaused = false
                    suppressedUntilNextPlay = false
                    dispatchToWeb("play")
                }
                PlaybackService.CMD_PAUSE -> {
                    Log.i(PIP_TAG, "User command=PAUSE (userExplicitlyPaused=true)")
                    userExplicitlyPaused = true
                    dispatchToWeb("pause")
                }
                PlaybackService.CMD_TOGGLE -> {
                    if (isPlaying) {
                        Log.i(PIP_TAG, "User command=TOGGLE->PAUSE (userExplicitlyPaused=true)")
                        userExplicitlyPaused = true
                    } else {
                        Log.i(PIP_TAG, "User command=TOGGLE->PLAY (userExplicitlyPaused=false)")
                        userExplicitlyPaused = false
                        suppressedUntilNextPlay = false
                    }
                    dispatchToWeb("toggle")
                }
                PlaybackService.CMD_PREVIOUS -> dispatchToWeb("previous")
                PlaybackService.CMD_NEXT -> dispatchToWeb("next")
                PlaybackService.CMD_SEEK_BACK -> dispatchToWeb("seekBack")
                PlaybackService.CMD_SEEK_FORWARD -> dispatchToWeb("seekForward")
                PlaybackService.CMD_CLOSE -> {
                    Log.i(PIP_TAG, "User command=CLOSE")
                    suppressedUntilNextPlay = true
                    isPlaying = false
                    dispatchToWeb("pause")
                    stopService(ctx)
                    videoStateListener?.invoke(currentVideoState())
                }
            }
        }
    }

    /** Asked once per process, the first time media starts (or background play is enabled). */
    fun askForNotificationPermissionOnce() {
        mainHandler.post {
            if (permissionAsked) return@post
            val requester = permissionRequester ?: return@post
            permissionAsked = true
            runCatching { requester() }
                .onFailure { Log.w(TAG, "Notification permission request failed", it) }
        }
    }

    /** User flipped the background-play switch in the stats sheet. */
    fun onBackgroundPlaySettingChanged() {
        mainHandler.post {
            val ctx = appContext ?: return@post
            if (!AppSettings.isBackgroundPlayEnabled(ctx)) {
                stopService(ctx)
            } else if (hasMedia && !suppressedUntilNextPlay) {
                publishState(ctx)
            }
        }
    }

    /** Activity left the foreground: pause only when background playback is switched off. */
    fun onAppBackgrounded() {
        mainHandler.post {
            val ctx = appContext ?: return@post
            if (!AppSettings.isBackgroundPlayEnabled(ctx) && hasMedia) dispatchToWeb("pause")
        }
    }

    /** Activity/task is going away for good: stop audio and tear the notification down. */
    fun shutdown() {
        mainHandler.post {
            hasMedia = false
            isPlaying = false
            suppressedUntilNextPlay = false
            dispatchToWeb("pause")
            appContext?.let { stopService(it) }
            videoStateListener?.invoke(currentVideoState())
        }
    }

    /** Main-thread reads used by PlaybackService when onStartCommand lacks extras. */
    internal fun currentTitle(): String = title.ifBlank { "Light Wutb" }

    internal fun currentArtist(): String = artist.ifBlank { "Light Wutb" }

    internal fun isCurrentlyPlaying(): Boolean = isPlaying

    internal fun isUserExplicitlyPaused(): Boolean = userExplicitlyPaused

    internal fun requestResumeForPip() {
        mainHandler.post {
            if (userExplicitlyPaused || suppressedUntilNextPlay) {
                Log.i(PIP_TAG, "PiP resume skipped (userPaused=$userExplicitlyPaused suppressed=$suppressedUntilNextPlay)")
                return@post
            }
            if (!hasMedia) {
                Log.i(PIP_TAG, "PiP resume skipped (no media)")
                return@post
            }
            if (isPlaying) {
                Log.i(PIP_TAG, "PiP resume skipped (already playing)")
                return@post
            }
            Log.i(PIP_TAG, "PiP resume: dispatching play")
            dispatchToWeb("play")
        }
    }

    internal fun currentVideoState(): VideoPlaybackState = VideoPlaybackState(
        hasMedia = hasMedia,
        isPlaying = isPlaying,
        title = title,
        width = videoWidth,
        height = videoHeight,
        positionSec = positionSec,
        isFullscreen = isFullscreen
    )

    internal fun onServiceDestroyed() {
        serviceStarted = false
    }

    internal fun shouldKeepServiceRunning(ctx: Context): Boolean =
        hasMedia && !suppressedUntilNextPlay && AppSettings.isBackgroundPlayEnabled(ctx)

    /** Lazily creates the process-wide MediaSessionCompat (call on the main thread). */
    internal fun sessionToken(ctx: Context): MediaSessionCompat.Token? {
        val existing = mediaSession
        if (existing != null) return existing.sessionToken
        return runCatching {
            MediaSessionCompat(ctx, "LightWutbPlayback").apply {
                setCallback(object : MediaSessionCompat.Callback() {
                    override fun onPlay() = onCommand(PlaybackService.CMD_PLAY)
                    override fun onPause() = onCommand(PlaybackService.CMD_PAUSE)
                    override fun onStop() = onCommand(PlaybackService.CMD_CLOSE)
                    override fun onSkipToPrevious() = onCommand(PlaybackService.CMD_PREVIOUS)
                    override fun onSkipToNext() = onCommand(PlaybackService.CMD_NEXT)
                    override fun onSeekTo(pos: Long) { /* no-op: YouTube web player owns seek */ }
                })
                isActive = true
            }
        }.onFailure {
            Log.w(TAG, "MediaSession creation failed", it)
        }.getOrNull()?.also { mediaSession = it }
            ?.sessionToken
    }

    private fun dispatchToWeb(command: String) {
        runCatching { commandHandler?.invoke(command) }
            .onFailure { Log.w(TAG, "Failed to dispatch '$command' to WebView", it) }
    }

    private fun requestAudioFocusIfNeeded(): Boolean {
        val ctx = appContext ?: return false
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        if (hasAudioFocus) return true
        val request = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setOnAudioFocusChangeListener(audioFocusChangeListener)
            .build()
            .also { audioFocusRequest = it }
        val result = runCatching { am.requestAudioFocus(request) }
            .getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (hasAudioFocus) pausedByAudioFocusLoss = false
        return hasAudioFocus
    }

    private fun abandonAudioFocusIfHeld() {
        val ctx = appContext ?: return
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val request = audioFocusRequest ?: run {
            hasAudioFocus = false
            pausedByAudioFocusLoss = false
            return
        }
        if (hasAudioFocus || pausedByAudioFocusLoss) {
            runCatching { am.abandonAudioFocusRequest(request) }
        }
        hasAudioFocus = false
        pausedByAudioFocusLoss = false
    }

    private fun handleAudioFocusChange(change: Int) {
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                val shouldResume = pausedByAudioFocusLoss && hasMedia && !userExplicitlyPaused && !suppressedUntilNextPlay
                hasAudioFocus = true
                pausedByAudioFocusLoss = false
                if (shouldResume) {
                    dispatchToWeb("play")
                }
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                hasAudioFocus = false
                pausedByAudioFocusLoss = false
                audioFocusRequest?.let { request ->
                    val ctx = appContext
                    val am = ctx?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    if (am != null) runCatching { am.abandonAudioFocusRequest(request) }
                }
                if (isPlaying || hasMedia) {
                    dispatchToWeb("pause")
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                if (isPlaying) {
                    pausedByAudioFocusLoss = true
                    hasAudioFocus = false
                    dispatchToWeb("pause")
                } else {
                    hasAudioFocus = false
                }
            }
        }
    }

    /**
     * Starts the foreground service on first play, or refreshes the already-posted notification
     * + MediaSession in place. Never calls startService() from the background.
     */
    private fun publishState(ctx: Context) {
        val token = sessionToken(ctx)
        updateSession()
        if (!serviceStarted) {
            val intent = Intent(ctx, PlaybackService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(PlaybackService.EXTRA_TITLE, title)
                putExtra(PlaybackService.EXTRA_ARTIST, artist)
                putExtra(PlaybackService.EXTRA_PLAYING, isPlaying)
            }
            runCatching {
                PlaybackNotification.ensureChannel(ctx)
                ContextCompat.startForegroundService(ctx, intent)
                serviceStarted = true
            }.onFailure {
                Log.w(TAG, "Unable to start playback service", it)
                serviceStarted = false
            }
        } else {
            PlaybackNotification.update(
                ctx,
                title.ifBlank { "Light Wutb" },
                artist.ifBlank { "Light Wutb" },
                isPlaying,
                token
            )
        }
    }

    private fun updateSession() {
        val session = mediaSession ?: return
        runCatching {
            session.setMetadata(
                MediaMetadataCompat.Builder()
                    .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title.ifBlank { "Light Wutb" })
                    .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, artist.ifBlank { "Light Wutb" })
                    .apply {
                        artworkBitmap?.let { putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, it) }
                    }
                    .build()
            )
            session.setPlaybackState(
                PlaybackStateCompat.Builder()
                    .setActions(
                        PlaybackStateCompat.ACTION_PLAY or
                            PlaybackStateCompat.ACTION_PAUSE or
                            PlaybackStateCompat.ACTION_PLAY_PAUSE or
                            PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
                            PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                            PlaybackStateCompat.ACTION_STOP
                    )
                    .setState(
                        if (isPlaying) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED,
                        PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN,
                        if (isPlaying) 1f else 0f
                    )
                    .build()
            )
        }.onFailure { Log.w(TAG, "MediaSession state update failed", it) }
    }

    private fun stopService(ctx: Context) {
        abandonAudioFocusIfHeld()
        mediaSession?.let { session ->
            runCatching {
                session.isActive = false
                session.release()
            }.onFailure { Log.w(TAG, "MediaSession release failed", it) }
        }
        mediaSession = null
        if (!serviceStarted) return
        serviceStarted = false
        runCatching { ctx.stopService(Intent(ctx, PlaybackService::class.java)) }
            .onFailure { Log.w(TAG, "Unable to stop playback service", it) }
    }

    private const val ACTION_UPDATE = "com.lightwutb.app.action.PLAYBACK_UPDATE"
}