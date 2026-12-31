package com.lightwutb.app.data

import android.os.Build
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

sealed class UpdateCheckState {
    data object Idle : UpdateCheckState()
    data object Checking : UpdateCheckState()
    data class UpToDate(val currentVersion: String) : UpdateCheckState()
    data class UpdateAvailable(
        val currentVersion: String,
        val latestVersion: String,
        val releaseUrl: String,
        val downloadUrl: String?
    ) : UpdateCheckState()
    data class Error(val message: String) : UpdateCheckState()
}

data class UpdateCheckResult(
    val latestVersion: String,
    val releaseUrl: String,
    val downloadUrl: String?,
    val isUpdateAvailable: Boolean
)

object UpdateChecker {
    private const val LATEST_RELEASE_URL =
        "https://api.github.com/repos/Apologiesm/light-wutb/releases/latest"

    fun check(currentVersionName: String): UpdateCheckResult {
        val connection = (URL(LATEST_RELEASE_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "LightWutb-UpdateCheck")
        }
        try {
            val code = connection.responseCode
            val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()
                ?.use { it.readText() }
                .orEmpty()
            if (code == 403 || code == 429) {
                throw IllegalStateException("GitHub rate limit reached. Try again later.")
            }
            if (code !in 200..299) {
                throw IllegalStateException("Could not check for updates right now.")
            }
            val json = JSONObject(body)
            val tag = json.optString("tag_name").trim()
            val latestVersion = tag.removePrefix("v").removePrefix("V").trim()
            val releaseUrl = json.optString("html_url").ifBlank {
                "https://github.com/Apologiesm/light-wutb/releases/latest"
            }
            val downloadUrl = pickDownloadUrl(json)
            val updateAvailable = latestVersion.isNotBlank() && isNewerVersion(latestVersion, currentVersionName)
            return UpdateCheckResult(
                latestVersion = latestVersion.ifBlank { tag.ifBlank { "unknown" } },
                releaseUrl = releaseUrl,
                downloadUrl = downloadUrl,
                isUpdateAvailable = updateAvailable
            )
        } finally {
            connection.disconnect()
        }
    }

    fun installedVersionName(context: android.content.Context): String {
        return try {
            val pkg = context.packageManager.getPackageInfo(context.packageName, 0)
            pkg.versionName?.trim().orEmpty().ifBlank { "unknown" }
        } catch (_: Throwable) {
            "unknown"
        }
    }

    fun friendlyError(t: Throwable): String {
        val msg = (t.message ?: "").lowercase(Locale.US)
        return when {
            t is java.net.UnknownHostException ||
                t is java.net.NoRouteToHostException ||
                t is java.net.ConnectException ||
                msg.contains("unable to resolve host") ||
                msg.contains("no address associated with hostname") ->
                "No internet connection. Try again."

            t is java.net.SocketTimeoutException || msg.contains("timed out") ->
                "The connection took too long. Try again."

            msg.contains("rate limit") ->
                "GitHub rate limit reached. Try again later."

            else -> "Could not check for updates right now."
        }
    }

    private fun pickDownloadUrl(json: JSONObject): String? {
        val assets = json.optJSONArray("assets") ?: return null
        val preferredNames = preferredAssetNames()
        for (name in preferredNames) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val assetName = asset.optString("name")
                if (assetName == name) {
                    return asset.optString("browser_download_url").ifBlank { null }
                }
            }
        }
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val assetName = asset.optString("name").lowercase(Locale.US)
            if (assetName.endsWith(".apk")) {
                return asset.optString("browser_download_url").ifBlank { null }
            }
        }
        return null
    }

    private fun preferredAssetNames(): List<String> {
        val abis = Build.SUPPORTED_ABIS?.toList().orEmpty()
        val names = mutableListOf<String>()
        for (abi in abis) {
            when (abi.lowercase(Locale.US)) {
                "arm64-v8a" -> names += "app-arm64-v8a-release.apk"
                "armeabi-v7a" -> names += "app-armeabi-v7a-release.apk"
                "x86_64" -> names += "app-x86_64-release.apk"
                "x86" -> names += "app-x86-release.apk"
            }
        }
        names += "app-universal-release.apk"
        return names.distinct()
    }

    private fun isNewerVersion(latest: String, current: String): Boolean {
        val latestParts = parseVersion(latest)
        val currentParts = parseVersion(current)
        val max = maxOf(latestParts.size, currentParts.size)
        for (i in 0 until max) {
            val l = latestParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (l != c) return l > c
        }
        return false
    }

    private fun parseVersion(value: String): List<Int> {
        val clean = value.trim().removePrefix("v").removePrefix("V")
        val core = clean.substringBefore('-').substringBefore('+')
        if (core.isBlank()) return emptyList()
        return core.split('.').mapNotNull { part ->
            val digits = part.takeWhile { it.isDigit() }
            digits.toIntOrNull()
        }
    }
}
