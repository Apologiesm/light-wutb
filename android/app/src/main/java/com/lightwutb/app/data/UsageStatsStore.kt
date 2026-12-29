package com.lightwutb.app.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DailyUsageSnapshot(
    val dateKey: String = "",
    val screenTimeSeconds: Long = 0L,
    val videosWatched: Int = 0,
    val shortsWatched: Int = 0,
    val tracksPlayed: Int = 0,
    val adsBlocked: Int = 0
)

/**
 * Zero-bloat local tracker stored in SharedPreferences, partitioned by calendar day.
 */
class UsageStatsStore(context: Context) {
    private val prefs = context.getSharedPreferences("light_wutb_stats", Context.MODE_PRIVATE)
    private val seenVideos = mutableSetOf<String>()
    private val seenShorts = mutableSetOf<String>()
    private val seenTracks = mutableSetOf<String>()

    private val _stats = MutableStateFlow(loadToday())
    val stats: StateFlow<DailyUsageSnapshot> = _stats.asStateFlow()

    private fun todayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun ensureToday() {
        val today = todayKey()
        val stored = prefs.getString(KEY_DATE, "")
        if (stored != today) {
            seenVideos.clear()
            seenShorts.clear()
            seenTracks.clear()
            prefs.edit()
                .putString(KEY_DATE, today)
                .putLong(KEY_SCREEN_SECONDS, 0L)
                .putInt(KEY_VIDEOS, 0)
                .putInt(KEY_SHORTS, 0)
                .putInt(KEY_TRACKS, 0)
                .putInt(KEY_ADS_BLOCKED, 0)
                .apply()
            _stats.value = DailyUsageSnapshot(dateKey = today)
        }
    }

    private fun loadToday(): DailyUsageSnapshot {
        val today = todayKey()
        val stored = prefs.getString(KEY_DATE, "")
        if (stored != today) {
            return DailyUsageSnapshot(dateKey = today)
        }
        return DailyUsageSnapshot(
            dateKey = today,
            screenTimeSeconds = prefs.getLong(KEY_SCREEN_SECONDS, 0L),
            videosWatched = prefs.getInt(KEY_VIDEOS, 0),
            shortsWatched = prefs.getInt(KEY_SHORTS, 0),
            tracksPlayed = prefs.getInt(KEY_TRACKS, 0),
            adsBlocked = prefs.getInt(KEY_ADS_BLOCKED, 0)
        )
    }

    @Synchronized
    fun addScreenTimeSecond() {
        ensureToday()
        val next = _stats.value.screenTimeSeconds + 1L
        prefs.edit().putLong(KEY_SCREEN_SECONDS, next).apply()
        _stats.value = _stats.value.copy(screenTimeSeconds = next)
        if (next == 1L || next % 15L == 0L) {
            Log.i(TAG, "Screen time tracked: ${next}s")
        }
    }

    @Synchronized
    fun recordVideo(videoId: String) {
        if (videoId.isBlank()) return
        ensureToday()
        if (!seenVideos.add(videoId)) return
        val next = _stats.value.videosWatched + 1
        prefs.edit().putInt(KEY_VIDEOS, next).apply()
        _stats.value = _stats.value.copy(videosWatched = next)
    }

    @Synchronized
    fun recordShort(shortId: String) {
        if (shortId.isBlank()) return
        ensureToday()
        if (!seenShorts.add(shortId)) return
        val next = _stats.value.shortsWatched + 1
        prefs.edit().putInt(KEY_SHORTS, next).apply()
        _stats.value = _stats.value.copy(shortsWatched = next)
    }

    /** A track is a YouTube Music /watch?v= page; one count per unique track per day. */
    @Synchronized
    fun recordTrack(trackId: String) {
        if (trackId.isBlank()) return
        ensureToday()
        if (!seenTracks.add(trackId)) return
        val next = _stats.value.tracksPlayed + 1
        prefs.edit().putInt(KEY_TRACKS, next).apply()
        _stats.value = _stats.value.copy(tracksPlayed = next)
    }

    @Synchronized
    fun recordAdBlocked() {
        ensureToday()
        val next = _stats.value.adsBlocked + 1
        prefs.edit().putInt(KEY_ADS_BLOCKED, next).apply()
        _stats.value = _stats.value.copy(adsBlocked = next)
    }

    @Synchronized
    fun resetToday() {
        val today = todayKey()
        seenVideos.clear()
        seenShorts.clear()
        seenTracks.clear()
        prefs.edit()
            .putString(KEY_DATE, today)
            .putLong(KEY_SCREEN_SECONDS, 0L)
            .putInt(KEY_VIDEOS, 0)
            .putInt(KEY_SHORTS, 0)
            .putInt(KEY_TRACKS, 0)
            .putInt(KEY_ADS_BLOCKED, 0)
            .apply()
        _stats.value = DailyUsageSnapshot(dateKey = today)
    }

    companion object {
        private const val TAG = "LightWutbStats"
        private const val KEY_DATE = "date_key"
        private const val KEY_SCREEN_SECONDS = "screen_seconds"
        private const val KEY_VIDEOS = "videos_watched"
        private const val KEY_SHORTS = "shorts_watched"
        private const val KEY_TRACKS = "tracks_played"
        private const val KEY_ADS_BLOCKED = "ads_blocked"

        fun formatDuration(totalSeconds: Long): String {
            val hours = totalSeconds / 3600
            val minutes = (totalSeconds % 3600) / 60
            val seconds = totalSeconds % 60
            return when {
                hours > 0 -> "${hours}h ${minutes}m"
                minutes > 0 -> "${minutes}m ${seconds}s"
                else -> "${seconds}s"
            }
        }

        /** Compact hero duration: "1h 07m", "7m 04s", "12s" — seconds only when useful. */
        fun formatHeroDuration(totalSeconds: Long): String {
            val hours = totalSeconds / 3600
            val minutes = (totalSeconds % 3600) / 60
            val seconds = totalSeconds % 60
            return when {
                hours > 0 -> "%dh %02dm".format(Locale.US, hours, minutes)
                minutes > 0 -> "%dm %02ds".format(Locale.US, minutes, seconds)
                else -> "%ds".format(Locale.US, seconds)
            }
        }
    }
}
