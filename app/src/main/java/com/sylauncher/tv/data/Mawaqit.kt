package com.sylauncher.tv.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Calendar
import java.util.TimeZone

/** A mosque found on mawaqit.net. */
data class MosqueHit(val name: String, val slug: String, val place: String)

/**
 * Prayer-time table of one mosque, as published on mawaqit.net.
 * [calendar] has 12 entries (Jan..Dec); each maps the day of month to six "HH:mm"
 * strings: fajr, sunrise, dhuhr, asr, maghrib, isha. [fixed] is used when the
 * mosque has no yearly calendar.
 */
@Serializable
data class MawaqitSchedule(
    val slug: String,
    val name: String,
    val tz: String = "",
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val year: Int = 0,
    val calendar: List<Map<String, List<String>>> = emptyList(),
    val fixed: List<String> = emptyList(),
) {
    /** Epoch millis of the six times for the given civil date in [tzId]'s zone, or null. */
    fun timesFor(y: Int, month0: Int, day: Int, zone: TimeZone): LongArray? {
        val row = calendar.getOrNull(month0)?.get(day.toString())?.takeIf { it.size >= 6 }
            ?: fixed.takeIf { it.size >= 6 }
            ?: return null
        val out = LongArray(6)
        for (i in 0 until 6) {
            val hm = row[i].trim().split(":")
            val h = hm.getOrNull(0)?.toIntOrNull() ?: return null
            val m = hm.getOrNull(1)?.take(2)?.toIntOrNull() ?: return null
            out[i] = Calendar.getInstance(zone).apply {
                clear(); set(y, month0, day, h, m, 0)
            }.timeInMillis
        }
        return out
    }
}

/**
 * Talks to the public mawaqit.net endpoints (no API key):
 *  - search:  https://mawaqit.net/api/2.0/mosque/search?word=...
 *  - mosque page https://mawaqit.net/<lang>/<slug>, which embeds a `confData` JSON blob
 *    with the whole year's calendar.
 */
object Mawaqit {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun httpGet(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 20_000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) SyLauncher")
        c.setRequestProperty("Accept", "application/json, text/html;q=0.9, */*;q=0.8")
        try {
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    suspend fun search(query: String): List<MosqueHit> = withContext(Dispatchers.IO) {
        runCatching {
            val q = URLEncoder.encode(query.trim(), "UTF-8")
            val arr = json.parseToJsonElement(httpGet("https://mawaqit.net/api/2.0/mosque/search?word=$q"))
                .let { if (it is JsonArray) it else (it as? JsonObject)?.get("data") as? JsonArray ?: JsonArray(emptyList()) }
            arr.mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                val slug = o["slug"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val name = o["name"]?.jsonPrimitive?.contentOrNull ?: slug
                val place = o["localisation"]?.jsonPrimitive?.contentOrNull
                    ?: o["label"]?.jsonPrimitive?.contentOrNull.orEmpty()
                MosqueHit(name, slug, place)
            }
        }.getOrDefault(emptyList())
    }

    /** Accepts a slug or a full mawaqit.net URL; returns the slug. */
    fun slugOf(input: String): String? {
        val t = input.trim()
        if (t.isEmpty()) return null
        if (!t.contains("/") && !t.contains(".")) return t
        val path = runCatching { URL(if (t.startsWith("http")) t else "https://$t").path }.getOrNull() ?: return null
        val parts = path.split("/").filter { it.isNotEmpty() }
        // /en/<slug>  or  /<slug>
        val reserved = setOf("en", "fr", "ar", "de", "es", "nl", "tr", "it", "pt", "ru", "id", "ur", "bn")
        val i = if (parts.firstOrNull() in reserved && parts.size > 1) 1 else 0
        return parts.getOrNull(i)?.takeIf { it.isNotBlank() && it != "id" }
    }

    /** Pulls the balanced `{...}` JSON that follows `confData =` out of the page HTML. */
    internal fun extractConfData(html: String): String? {
        val key = html.indexOf("confData")
        if (key < 0) return null
        val start = html.indexOf('{', html.indexOf('=', key))
        if (start < 0) return null
        var depth = 0
        var inStr = false
        var esc = false
        for (i in start until html.length) {
            val ch = html[i]
            if (inStr) {
                if (esc) esc = false
                else if (ch == '\\') esc = true
                else if (ch == '"') inStr = false
            } else when (ch) {
                '"' -> inStr = true
                '{' -> depth++
                '}' -> { depth--; if (depth == 0) return html.substring(start, i + 1) }
            }
        }
        return null
    }

    suspend fun fetchSchedule(input: String): MawaqitSchedule? = withContext(Dispatchers.IO) {
        runCatching {
            val slug = slugOf(input) ?: return@runCatching null
            val html = httpGet("https://mawaqit.net/en/$slug")
            val conf = json.parseToJsonElement(extractConfData(html) ?: return@runCatching null).jsonObject
            val cal = (conf["calendar"] as? JsonArray)?.map { month ->
                (month as? JsonObject)?.mapValues { (_, v) ->
                    (v as? JsonArray)?.map { it.jsonPrimitive.contentOrNull.orEmpty() } ?: emptyList()
                } ?: emptyMap()
            } ?: emptyList()
            val fixed = (conf["times"] as? JsonArray)?.map { it.jsonPrimitive.contentOrNull.orEmpty() } ?: emptyList()
            if (cal.isEmpty() && fixed.size < 6) return@runCatching null
            MawaqitSchedule(
                slug = slug,
                name = conf["name"]?.jsonPrimitive?.contentOrNull ?: slug,
                tz = conf["timezone"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                lat = conf["latitude"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
                lon = conf["longitude"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
                year = Calendar.getInstance().get(Calendar.YEAR),
                calendar = cal,
                fixed = fixed,
            )
        }.getOrNull()
    }

    fun encode(s: MawaqitSchedule): String = json.encodeToString(s)

    private var cacheKey: String? = null
    private var cacheVal: MawaqitSchedule? = null

    /** Decoded schedule stored in the config (memoized), or null when Mawaqit is off/empty. */
    fun active(cfg: LauncherConfig): MawaqitSchedule? {
        if (!cfg.mawaqitEnabled || cfg.mawaqitData.isEmpty()) return null
        if (cacheKey != cfg.mawaqitData) {
            cacheVal = runCatching { json.decodeFromString<MawaqitSchedule>(cfg.mawaqitData) }.getOrNull()
            cacheKey = cfg.mawaqitData
        }
        return cacheVal
    }

    /** True when the stored table is missing, from a previous year, or older than 14 days. */
    fun needsRefresh(cfg: LauncherConfig, nowMs: Long): Boolean {
        if (!cfg.mawaqitEnabled || cfg.mawaqitSlug.isEmpty()) return false
        val s = active(cfg) ?: return true
        val year = Calendar.getInstance().apply { timeInMillis = nowMs }.get(Calendar.YEAR)
        return s.year != year || nowMs - cfg.mawaqitUpdated > 14 * 86_400_000L
    }
}
