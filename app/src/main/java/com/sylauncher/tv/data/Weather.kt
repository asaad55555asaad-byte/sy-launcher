package com.sylauncher.tv.data

import com.sylauncher.tv.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.roundToInt

data class Place(
    val name: String,
    val admin: String,
    val country: String,
    val lat: Double,
    val lon: Double,
    val tz: String,
) {
    val label: String
        get() = listOf(name, admin, country).filter { it.isNotBlank() }.distinct().joinToString(", ")
}

data class DayWeather(val date: String, val code: Int, val max: Double, val min: Double, val rain: Int)

data class WeatherData(
    val temp: Double,
    val feels: Double,
    val code: Int,
    val wind: Double,
    val humidity: Int,
    val isDay: Boolean,
    val days: List<DayWeather>,
    val fetchedAt: Long,
)

/** Free, key-less Open-Meteo API (geocoding + forecast). */
object WeatherApi {
    private val json = Json { ignoreUnknownKeys = true }

    private fun httpGet(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 10_000
        c.setRequestProperty("User-Agent", "SyLauncher")
        try {
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    suspend fun search(query: String, lang: String): List<Place> = withContext(Dispatchers.IO) {
        runCatching {
            val q = URLEncoder.encode(query.trim(), "UTF-8")
            val text = httpGet(
                "https://geocoding-api.open-meteo.com/v1/search?name=$q&count=8&language=$lang&format=json"
            )
            val arr: JsonArray = json.parseToJsonElement(text).jsonObject["results"]?.jsonArray
                ?: return@runCatching emptyList<Place>()
            arr.mapNotNull { e ->
                val o = e.jsonObject
                Place(
                    name = o["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null,
                    admin = o["admin1"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    country = o["country"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    lat = o["latitude"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null,
                    lon = o["longitude"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null,
                    tz = o["timezone"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                )
            }
        }.getOrDefault(emptyList())
    }

    suspend fun fetch(lat: Double, lon: Double): WeatherData? = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://api.open-meteo.com/v1/forecast" +
                "?latitude=" + String.format(Locale.US, "%.4f", lat) +
                "&longitude=" + String.format(Locale.US, "%.4f", lon) +
                "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,wind_speed_10m,is_day" +
                "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                "&timezone=auto&forecast_days=7"
            val root = json.parseToJsonElement(httpGet(url)).jsonObject
            val cur = root["current"]!!.jsonObject
            val daily = root["daily"]!!.jsonObject
            val times = daily["time"]!!.jsonArray
            val codes = daily["weather_code"]!!.jsonArray
            val maxs = daily["temperature_2m_max"]!!.jsonArray
            val mins = daily["temperature_2m_min"]!!.jsonArray
            val rains = daily["precipitation_probability_max"]?.jsonArray
            val days = times.indices.map { i ->
                DayWeather(
                    date = times[i].jsonPrimitive.content,
                    code = codes[i].jsonPrimitive.intOrNull ?: 0,
                    max = maxs[i].jsonPrimitive.doubleOrNull ?: 0.0,
                    min = mins[i].jsonPrimitive.doubleOrNull ?: 0.0,
                    rain = rains?.getOrNull(i)?.jsonPrimitive?.intOrNull ?: 0,
                )
            }
            WeatherData(
                temp = cur["temperature_2m"]!!.jsonPrimitive.double(),
                feels = cur["apparent_temperature"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
                code = cur["weather_code"]?.jsonPrimitive?.intOrNull ?: 0,
                wind = cur["wind_speed_10m"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
                humidity = cur["relative_humidity_2m"]?.jsonPrimitive?.intOrNull ?: 0,
                isDay = (cur["is_day"]?.jsonPrimitive?.intOrNull ?: 1) == 1,
                days = days,
                fetchedAt = System.currentTimeMillis(),
            )
        }.getOrNull()
    }

    private fun kotlinx.serialization.json.JsonPrimitive.double(): Double = doubleOrNull ?: 0.0
}

fun weatherEmoji(code: Int, isDay: Boolean = true): String = when (code) {
    0 -> if (isDay) "☀️" else "🌙"
    1 -> if (isDay) "🌤️" else "🌙"
    2 -> "⛅"
    3 -> "☁️"
    45, 48 -> "🌫️"
    in 51..57 -> "🌦️"
    in 61..67 -> "🌧️"
    in 71..77 -> "❄️"
    in 80..82 -> "🌧️"
    85, 86 -> "❄️"
    95, 96, 99 -> "⛈️"
    else -> "🌡️"
}

fun weatherLabelRes(code: Int): Int = when (code) {
    0 -> R.string.w_clear
    1, 2 -> R.string.w_partly
    3 -> R.string.w_cloudy
    45, 48 -> R.string.w_fog
    in 51..57 -> R.string.w_drizzle
    in 61..67 -> R.string.w_rain
    in 71..77, 85, 86 -> R.string.w_snow
    in 80..82 -> R.string.w_showers
    95, 96, 99 -> R.string.w_thunder
    else -> R.string.w_cloudy
}

fun formatTemp(celsius: Double, fahrenheit: Boolean): String =
    if (fahrenheit) "${(celsius * 9.0 / 5.0 + 32.0).roundToInt()}°" else "${celsius.roundToInt()}°"
