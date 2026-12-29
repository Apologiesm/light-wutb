package com.lightwutb.app.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.support.v4.media.session.MediaSessionCompat
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.media.app.NotificationCompat as MediaNotificationCompat
import com.lightwutb.app.MainActivity
import com.lightwutb.app.R

/**
 * Builds and posts the mediaPlayback foreground-service notification. Kept separate from the
 * service so the coordinator can refresh title / play-pause state in place via
 * NotificationManager.notify() while the app is in the background (no startService() needed).
 */
internal object PlaybackNotification {
    private const val TAG = "LightWutbPlayback"
    const val CHANNEL_ID = "light_wutb_playback"
    const val NOTIFICATION_ID = 4201

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching {
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Background playback",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Play, pause and close videos playing in the background"
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            manager.createNotificationChannel(channel)
        }.onFailure { Log.w(TAG, "Notification channel setup failed", it) }
    }

    fun build(
        context: Context,
        title: String,
        artist: String,
        playing: Boolean,
        sessionToken: MediaSessionCompat.Token?
    ): Notification {
        val safeTitle = title.replace('\n', ' ').trim().ifBlank { "Light Wutb" }
        val safeArtist = artist.replace('\n', ' ').trim().ifBlank { "Playing in Light Wutb" }
        val contentIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val prevIntent = actionPendingIntent(context, PlaybackService.CMD_PREVIOUS, 10)
        val toggleIntent = actionPendingIntent(
            context,
            if (playing) PlaybackService.CMD_PAUSE else PlaybackService.CMD_PLAY,
            11
        )
        val nextIntent = actionPendingIntent(context, PlaybackService.CMD_NEXT, 12)
        val closeIntent = actionPendingIntent(context, PlaybackService.CMD_CLOSE, 13)

        val previousAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_media_previous,
            "Previous",
            prevIntent
        ).build()
        val toggleAction = NotificationCompat.Action.Builder(
            if (playing) R.drawable.ic_notif_pause else R.drawable.ic_notif_play,
            if (playing) "Pause" else "Play",
            toggleIntent
        ).build()
        val nextAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_media_next,
            "Next",
            nextIntent
        ).build()
        val closeAction = NotificationCompat.Action.Builder(
            R.drawable.ic_notif_close,
            "Close",
            closeIntent
        ).build()

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_wutb)
            .setContentTitle(safeTitle)
            .setContentText(safeArtist)
            .setSubText(if (playing) "Playing" else "Paused")
            .setContentIntent(contentIntent)
            .setDeleteIntent(closeIntent)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(previousAction)
            .addAction(toggleAction)
            .addAction(nextAction)
            .addAction(closeAction)

        val style = MediaNotificationCompat.MediaStyle()
            .setShowActionsInCompactView(0, 1, 3)
        if (sessionToken != null) {
            style.setMediaSession(sessionToken)
        }
        builder.setStyle(style)
        return builder.build()
    }

    /** Refreshes an already-posted foreground notification in place. */
    fun update(
        context: Context,
        title: String,
        artist: String,
        playing: Boolean,
        sessionToken: MediaSessionCompat.Token?
    ) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching {
            manager.notify(NOTIFICATION_ID, build(context, title, artist, playing, sessionToken))
        }.onFailure { Log.w(TAG, "Notification update failed", it) }
    }

    private fun actionPendingIntent(context: Context, action: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, PlaybackActionReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
