package com.sylauncher.tv.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL

/** Latest release published on GitHub. */
data class LatestRelease(val tag: String, val url: String, val notes: String)

/**
 * "Tell me when there is a new version" — checks the GitHub Releases page of the
 * project once a week. It only INFORMS: nothing is ever downloaded or installed
 * without the user doing it themselves.
 */
object Updates {
    const val REPO = "asaad55555asaad-byte/sy-launcher"
    private const val API = "https://api.github.com/repos/$REPO/releases/latest"
    const val PAGE = "https://github.com/$REPO/releases/latest"
    const val WEEK_MS = 7L * 24 * 60 * 60 * 1000

    // updateMode values
    const val MODE_ASK = 0     // never asked yet -> show the question
    const val MODE_NOTIFY = 1  // check weekly and show a dot on the settings gear
    const val MODE_MANUAL = 2  // only when the user taps "Check now"

    fun installedVersion(context: Context): String =
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()

    private fun parts(v: String): List<Int> =
        Regex("\\d+").findAll(v).map { it.value.toIntOrNull() ?: 0 }.toList()

    /** True when [latest] (e.g. "v1.0.7") is a higher version than [current] ("1.0.6"). */
    fun isNewer(latest: String, current: String): Boolean {
        val a = parts(latest)
        val b = parts(current)
        if (a.isEmpty() || b.isEmpty()) return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    fun due(config: LauncherConfig, now: Long): Boolean =
        config.updateMode == MODE_NOTIFY && now - config.updateLastCheck >= WEEK_MS

    suspend fun fetchLatest(): LatestRelease? = withContext(Dispatchers.IO) {
        runCatching {
            val c = URL(API).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 10_000
                c.readTimeout = 15_000
                c.setRequestProperty("Accept", "application/vnd.github+json")
                c.setRequestProperty("User-Agent", "SyLauncher-update-check")
                if (c.responseCode != 200) return@runCatching null
                val o = Json.parseToJsonElement(c.inputStream.bufferedReader().use { it.readText() }).jsonObject
                val tag = o["tag_name"]?.jsonPrimitive?.contentOrNull ?: return@runCatching null
                LatestRelease(
                    tag = tag,
                    url = o["html_url"]?.jsonPrimitive?.contentOrNull ?: PAGE,
                    notes = o["body"]?.jsonPrimitive?.contentOrNull.orEmpty().trim(),
                )
            } finally {
                c.disconnect()
            }
        }.getOrNull()
    }

    /** Fetches the latest release and saves it in the config. Returns false when the check failed. */
    suspend fun checkAndStore(store: ConfigStore): Boolean {
        val r = fetchLatest() ?: return false
        store.update {
            it.copy(
                updateLastCheck = System.currentTimeMillis(),
                updateTag = r.tag,
                updateUrl = r.url,
                updateNotes = r.notes.take(600),
            )
        }
        return true
    }
}
