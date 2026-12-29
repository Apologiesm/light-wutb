package com.lightwutb.app.data

import android.content.Context

/**
 * The two shells Light Wutb drives: mobile YouTube and YouTube Music. The chosen mode is
 * remembered locally so the next launch opens where the listener left off.
 */
enum class WatchMode(val homeUrl: String) {
    VIDEO("https://m.youtube.com/"),
    MUSIC("https://music.youtube.com/");

    companion object {
        fun fromStored(value: String?): WatchMode =
            entries.firstOrNull { it.name == value } ?: VIDEO
    }
}

/**
 * Tiny SharedPreferences wrapper for the mode and background-playback switches.
 */
class AppSettings(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var backgroundPlayEnabled: Boolean
        get() = prefs.getBoolean(KEY_BACKGROUND_PLAY, true)
        set(value) {
            prefs.edit().putBoolean(KEY_BACKGROUND_PLAY, value).apply()
        }

    var lastMode: WatchMode
        get() = WatchMode.fromStored(prefs.getString(KEY_MODE, null))
        set(value) {
            prefs.edit().putString(KEY_MODE, value.name).apply()
        }

    companion object {
        private const val PREFS_NAME = "light_wutb_settings"
        private const val KEY_BACKGROUND_PLAY = "background_play_enabled"
        private const val KEY_MODE = "watch_mode"

        /** Background playback stays on by default so audio keeps playing with the screen off. */
        fun isBackgroundPlayEnabled(context: Context): Boolean =
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_BACKGROUND_PLAY, true)
    }
}
