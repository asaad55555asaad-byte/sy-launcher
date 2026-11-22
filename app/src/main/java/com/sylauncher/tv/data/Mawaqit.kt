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
        c.setRequestProperty(
            "User-Agent",
            "Mozilla/5.0 (Linux; Android 12; Android TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36",
        )
        c.setRequestProperty("Accept-Language", "en,ar;q=0.8")
        c.setRequestProperty("Accept", "application/json, text/html;q=0.9, */*;q=0.8")
        try {
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private val LANGS = setOf(
        "en", "fr", "ar", "de", "es", "nl", "tr", "it", "pt", "ru", "id", "ur", "bn", "ms", "fa", "sq", "bs",
    )
    private val RESERVED = LANGS + setOf(
        "m", "mosque", "mosques", "id", "search", "login", "register", "api", "static", "assets", "images",
        "css", "js", "about", "contact", "download", "apps", "app", "faq", "help", "privacy", "terms",
    )

    suspend fun search(query: String): List<MosqueHit> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        val viaApi = runCatching {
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
        if (viaApi.isNotEmpty()) return@withContext viaApi

        // Fallback: the public HTML search page — pick the mosque links out of it.
        runCatching {
            val html = httpGet("https://mawaqit.net/en/search?q=$q")
            val rx = Regex("""href="(?:https?://mawaqit\.net)?/[a-z]{2}/(?:m/)?([a-z0-9][a-z0-9\-_]{5,})/?"[^>]*>([^<]{0,120})""")
            rx.findAll(html)
                .mapNotNull { m ->
                    val slug = m.groupValues[1]
                    if (slug in RESERVED) return@mapNotNull null
                    MosqueHit(m.groupValues[2].trim().ifEmpty { slug }, slug, "")
                }
                .distinctBy { it.slug }
                .take(15)
                .toList()
        }.getOrDefault(emptyList())
    }

    /**
     * Accepts a slug or any mawaqit.net URL and returns the mosque slug. Handles
     * `/en/<slug>`, `/ar/m/<slug>` (the page people copy from the browser), `/<slug>`,
     * query strings, fragments and trailing slashes.
     */
    fun slugOf(input: String): String? {
        val t = input.trim().trim('"', '\'', '<', '>')
        if (t.isEmpty()) return null
        if (!t.contains("/") && !t.contains(".")) return t.lowercase()
        val path = runCatching {
            URL(if (t.startsWith("http")) t else "https://$t").path
        }.getOrNull() ?: return null
        val parts = path.split("/")
            .map { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
            .filter { it.isNotBlank() }
        return parts.firstOrNull { it.lowercase() !in RESERVED }?.takeIf { it.length > 1 }
    }

    /** Pulls the balanced `{...}` JSON that follows `confData =` out of the page HTML. */
    internal fun extractConfData(html: String): String? {
        val m = Regex("""confData\s*=\s*\{""").find(html) ?: return null
        val start = m.range.last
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
        val slug = slugOf(input) ?: return@withContext null
        // The timetable lives on the mosque's main page; try a few language
        // variants in case one is slow, blocked or redirects elsewhere.
        val candidates = listOf("en", "fr", "ar").map { "https://mawaqit.net/$it/$slug" }
        for (url in candidates) {
            val sch = runCatching { parseSchedule(slug, httpGet(url)) }.getOrNull()
            if (sch != null) return@withContext sch
        }
        null
    }

    private fun parseSchedule(slug: String, html: String): MawaqitSchedule? {
        val conf = json.parseToJsonElement(extractConfData(html) ?: return null).jsonObject
        val cal = (conf["calendar"] as? JsonArray)?.map { month ->
            val obj = month as? JsonObject
                ?: (month as? JsonArray)?.let { arr ->
                    // some mosques publish the month as an array indexed by day-1
                    JsonObject(arr.mapIndexed { i, v -> (i + 1).toString() to v }.toMap())
                }
            obj?.mapValues { (_, v) ->
                (v as? JsonArray)?.map { it.jsonPrimitive.contentOrNull.orEmpty() } ?: emptyList()
            } ?: emptyMap()
        } ?: emptyList()
        var fixed = (conf["times"] as? JsonArray)?.map { it.jsonPrimitive.contentOrNull.orEmpty() } ?: emptyList()
        // Fixed times come as 5 entries (fajr, dhuhr, asr, maghrib, isha); the table
        // wants 6 with sunrise second.
        if (fixed.size == 5) {
            val shuruq = conf["shuruq"]?.jsonPrimitive?.contentOrNull?.takeIf { it.contains(":") } ?: fixed[0]
            fixed = listOf(fixed[0], shuruq) + fixed.drop(1)
        }
        val hasCal = cal.any { it.isNotEmpty() }
        if (!hasCal && fixed.size < 6) return null
        return MawaqitSchedule(
            slug = slug,
            name = conf["name"]?.jsonPrimitive?.contentOrNull ?: slug,
            tz = conf["timezone"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            lat = conf["latitude"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
            lon = conf["longitude"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
            year = Calendar.getInstance().get(Calendar.YEAR),
            calendar = if (hasCal) cal else emptyList(),
            fixed = fixed,
        )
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
