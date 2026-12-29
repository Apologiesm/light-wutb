package com.lightwutb.app.playback

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat

/**
 * Lightweight mediaPlayback foreground service. It owns the foreground notification while audio
 * plays (or stays paused for lock-screen resume); the MediaSessionCompat itself lives in
 * PlaybackCoordinator so notification updates never require starting the service from background.
 */
class PlaybackService : Service() {

    override fun onCreate() {
        super.onCreate()
        PlaybackCoordinator.init(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val title = intent?.getStringExtra(EXTRA_TITLE)
            ?.replace('\n', ' ')
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: PlaybackCoordinator.currentTitle()
        val artist = intent?.getStringExtra(EXTRA_ARTIST)
            ?.replace('\n', ' ')
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: PlaybackCoordinator.currentArtist()
        val playing = intent?.getBooleanExtra(EXTRA_PLAYING, PlaybackCoordinator.isCurrentlyPlaying())
            ?: PlaybackCoordinator.isCurrentlyPlaying()

        // Always post the foreground notification promptly: a startForegroundService() call must
        // never time out with a RemoteServiceException.
        PlaybackNotification.ensureChannel(this)
        runCatching {
            ServiceCompat.startForeground(
                this,
                PlaybackNotification.NOTIFICATION_ID,
                PlaybackNotification.build(
                    this,
                    title,
                    artist,
                    playing,
                    PlaybackCoordinator.sessionToken(applicationContext)
                ),
                foregroundServiceType()
            )
        }.onFailure {
            Log.w(TAG, "startForeground failed", it)
            stopSelf()
            return START_NOT_STICKY
        }

        if (PlaybackCoordinator.shouldKeepServiceRunning(applicationContext)) {
            Log.i(TAG, "Playback service active (playing=$playing, title=$title)")
        } else {
            // A stop raced ahead of this start request; never linger as an empty foreground service.
            Log.i(TAG, "Playback service stopping immediately (no active media)")
            stopPlaybackForeground()
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        PlaybackCoordinator.shutdown()
        stopPlaybackForeground()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        PlaybackCoordinator.onServiceDestroyed()
        Log.i(TAG, "Playback service stopped")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun stopPlaybackForeground() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun foregroundServiceType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }

    companion object {
        private const val TAG = "LightWutbPlayback"

        const val EXTRA_TITLE = "title"
        const val EXTRA_ARTIST = "artist"
        const val EXTRA_PLAYING = "playing"

        const val CMD_PLAY = "com.lightwutb.app.action.PLAY"
        const val CMD_PAUSE = "com.lightwutb.app.action.PAUSE"
        const val CMD_TOGGLE = "com.lightwutb.app.action.TOGGLE"
        const val CMD_PREVIOUS = "com.lightwutb.app.action.PREVIOUS"
        const val CMD_NEXT = "com.lightwutb.app.action.NEXT"
        const val CMD_SEEK_BACK = "com.lightwutb.app.action.SEEK_BACK"
        const val CMD_SEEK_FORWARD = "com.lightwutb.app.action.SEEK_FORWARD"
        const val CMD_CLOSE = "com.lightwutb.app.action.CLOSE"
    }
}