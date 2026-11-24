package com.sylauncher.tv.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL

/** Latest release published on GitHub. */
data class LatestRelease(val tag: String, val url: String, val notes: String, val apk: String)

/**
 * "Tell me when there is a new version" — checks the GitHub Releases of the project once a day
 * (only if the user said yes). Nothing is downloaded or installed unless the user taps
 * "Install update"; even then Android's own installer asks for confirmation and only accepts
 * an APK signed with the same key as the installed app.
 */
object Updates {
    /** PUBLIC repository holding only the APK releases. The source code lives in a private repository. */
    const val REPO = "asaad55555asaad-byte/sy-launcher-releases"
    private const val API = "https://api.github.com/repos/$REPO/releases/latest"
    const val PAGE = "https://github.com/$REPO/releases/latest"
    const val CHECK_MS = 24L * 60 * 60 * 1000 // one check per day

    // updateMode values
    const val MODE_ASK = 0     // never asked yet -> show the question
    const val MODE_NOTIFY = 1  // check daily and show a dot on the settings gear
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
        config.updateMode == MODE_NOTIFY && now - config.updateLastCheck >= CHECK_MS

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
                    apk = apkUrl(o),
                )
            } finally {
                c.disconnect()
            }
        }.getOrNull()
    }

    /** Download address of the first .apk attached to the release ("" when there is none). */
    private fun apkUrl(release: kotlinx.serialization.json.JsonObject): String {
        val assets = runCatching { release["assets"]?.jsonArray }.getOrNull() ?: return ""
        for (a in assets) {
            val o = a.jsonObject
            val name = o["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (name.endsWith(".apk", ignoreCase = true)) return o["browser_download_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
        }
        return ""
    }

    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    /** Opens Android's "install unknown apps" switch for this launcher. */
    fun openInstallPermission(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    /** Downloads the release APK (only from this project's GitHub releases). Progress is reported as 0..100. */
    suspend fun downloadApk(context: Context, url: String, onProgress: (Int) -> Unit): File = withContext(Dispatchers.IO) {
        // GitHub writes the repository name exactly as created (for example "sy-Launcher-releases"), so compare ignoring case
        require(url.startsWith("https://github.com/$REPO/", ignoreCase = true)) { "unexpected address" }
        val dir = File(context.cacheDir, "update").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val f = File(dir, "SyLauncher-update.apk")
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", "SyLauncher-update-check")
            if (c.responseCode !in 200..299) throw java.io.IOException("HTTP ${c.responseCode}")
            val total = c.contentLength.toLong()
            c.inputStream.use { input ->
                f.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var last = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val pct = (done * 100 / total).toInt()
                            if (pct != last) { last = pct; onProgress(pct) }
                        }
                    }
                }
            }
            if (total > 0 && f.length() != total) throw java.io.IOException("incomplete download")
            f.inputStream().use {
                val h = ByteArray(2)
                if (it.read(h) != 2 || h[0] != 'P'.code.toByte() || h[1] != 'K'.code.toByte()) throw java.io.IOException("not an APK")
            }
            f
        } finally {
            c.disconnect()
        }
    }

    /** Hands the APK to Android's installer, which asks the user to confirm. */
    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".update", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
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
                updateApk = r.apk,
            )
        }
        return true
    }
}
