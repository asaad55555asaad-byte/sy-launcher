package com.sylauncher.tv.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One hadith / dua shown on the screen saver: the text and who narrated it. */
@Serializable
data class HadithItem(val t: String, val s: String = "")

/**
 * Hadiths from Sahih al-Bukhari and Sahih Muslim, bundled in assets/hadith.json
 * (extracted from "200 Hadith and Dua"). Loaded once and cached.
 */
object HadithRepo {
    @Volatile
    private var cache: List<HadithItem>? = null

    fun load(context: Context): List<HadithItem> {
        cache?.let { return it }
        val list = runCatching {
            val text = context.applicationContext.assets.open("hadith.json")
                .bufferedReader(Charsets.UTF_8).use { it.readText() }
            Json { ignoreUnknownKeys = true }.decodeFromString<List<HadithItem>>(text)
        }.getOrDefault(emptyList())
        cache = list
        return list
    }
}

/** Seconds each hadith stays on the screen saver (index = config.hadithInterval). */
val HADITH_INTERVALS = listOf(15, 30, 45, 60, 120)
