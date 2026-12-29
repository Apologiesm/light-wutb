package com.lightwutb.app

import android.app.ForegroundService
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaMetadata
import android.media.session.MediaSessionCompat
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.media.session.MediaMetadataCompat

/**
 * Lightweight foreground service that keeps audio alive when the user
 * presses Home or locks the screen. Uses FOREGROUND_SERVICE_MEDIA_PLAYBACK
 * so the system treats it as a media-playback service and surfaces
 * lock-screen controls automatically.
 */
class ForegroundService : Service() {

    companion object {
        const val CHANNEL_ID = "light_wutb_media_playback"
        const val NOTIFICATION_ID = 1024
        const val ACTION_PLAY = "com.lightwutb.app.PLAY"
        const val ACTION_PAUSE = "com.lightwutb.app.PAUSE"
        const val ACTION_PREV = "com.lightwutb.app.PREV"
        const val ACTION_NEXT = "com.lightwutb.app.NEXT"
        const val ACTION_CLOSE = "com.lightwutb.app.CLOSE"
    }

    private var mediaSession: MediaSessionCompat? = null
    private var isPlaying = true

    /** Start the foreground service without needing a WebView reference. */
    fun startForeground(context: Context) {
        // Build MediaSession
        mediaSession = MediaSessionCompat(context, "LightWutbPlayer").apply {
            setFlags(MediaSessionCompat.FLAG_HANDLES_MEDIA_BUTTONS or MediaSessionCompat.FLAG_HANDLES_TRANSPORT_CONTROLS)
            setActive(true)
        }

        // Register media button callbacks
        val intentPlay = Intent(context, javaClass).apply { action = ACTION_PLAY }
        val intentPause = Intent(context, javaClass).apply { action = ACTION_PAUSE }
        val intentPrev = Intent(context, javaClass).apply { action = ACTION_PREV }
        val intentNext = Intent(context, javaClass).apply { action = ACTION_NEXT }
        val intentClose = Intent(context, javaClass).apply { action = ACTION_CLOSE }

        val pendingPlay = PendingIntent.getService(context, 0, intentPlay, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val pendingPause = PendingIntent.getService(context, 1, intentPause, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val pendingPrev = PendingIntent.getService(context, 2, intentPrev, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val pendingNext = PendingIntent.getService(context, 3, intentNext, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val pendingClose = PendingIntent.getService(context, 4, intentClose, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        // Build notification
        val metadataBuilder = MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, "Light Wutb")
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, "YouTube")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            metadataBuilder.putString(MediaMetadataCompat.METADATA_KEY_ALBUM, "Streaming")
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setColor(androidx.graphics.Color.parseColor("#2563EB"))
            .setStyle(androidx.media.app.NotificationCompat.MediaStyle()
                .setMediaSession(mediaSession!!.getSessionToken())
                .setShowActionsForPausePlaySkipPause(true)
                .setActions(
                    androidx.media.app.NotificationCompat.MediaStyle
                        .ACTIVITY_PLAY_ACTION,
                    androidx.media.app.NotificationCompat.MediaStyle.ACTION_PLAY_PAUSE,
                    androidx.media.app.NotificationCompat.MediaStyle.ACTION_SKIP_TO_PREV,
                    androidx.media.app.NotificationCompat.MediaStyle.ACTION_SKIP_NEXT,
                    androidx.media.app.NotificationCompat.MediaStyle.ACTION_STOP_SELF
                ))
            .setContentTitle("Light Wutb")
            .setContentText(if (isPlaying) "Playing" else "Paused")
            .setMediaSession(mediaSession!!.getSessionToken())
            .setShowWhen(false)
            .setOngoing(true)
            .build()

        // Ensure notification channel exists (Android O+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = Notification.Builder(context, CHANNEL_ID)
                .setChannelId(CHANNEL_ID)
                .setDescription("Light Wutb media playback")
                .build()
            context.getSystemService(android.content.Context.NOTIFICATION_SERVICE).apply {
                createNotificationChannel(channel)
            }
        }

        // Start foreground service
        val notificationIntent = Intent(context, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(context, 0, notificationIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        notification.contentIntent = pendingIntent

        context.startForeground(
            ForegroundService.START_FOREGROUND_SERVICE,
            notification
        )
    }

    fun setPlaying(playing: Boolean) {
        isPlaying = playing
        mediaSession?.setParameter("isPlaying", playing)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        when (action) {
            ACTION_PLAY -> {
                isPlaying = true
            }
            ACTION_PAUSE -> {
                isPlaying = false
            }
            ACTION_PREV -> {
                // TODO: previous track
            }
            ACTION_NEXT -> {
                // TODO: next track / next video
            }
            ACTION_CLOSE -> {
                stopSelf()
            }
        }
        super.onStartCommand(intent, flags, startId)
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
