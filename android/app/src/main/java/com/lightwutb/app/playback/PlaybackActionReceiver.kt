package com.lightwutb.app.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Receives the notification's Play/Pause/Close actions and forwards them to the coordinator,
 * which owns WebView command dispatch and service lifecycle.
 */
class PlaybackActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        PlaybackCoordinator.init(context)
        PlaybackCoordinator.onCommand(action)
    }
}
