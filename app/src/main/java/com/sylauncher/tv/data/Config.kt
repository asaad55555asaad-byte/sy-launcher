package com.sylauncher.tv.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.sylauncher.tv.R
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import androidx.compose.runtime.Immutable

@Serializable
data class CategoryCfg(
    val id: String,
    val name: String,
)

@Immutable
@Serializable
data class LauncherConfig(
    val categories: List<CategoryCfg> = listOf(
        CategoryCfg("streaming", "Streaming"),
        CategoryCfg("games", "Games"),
        CategoryCfg("music", "Music"),
        CategoryCfg("apps", "Apps"),
    ),
    /** package -> section ids the user assigned (an app may be in several) */
    val sections: Map<String, Set<String>> = emptyMap(),
    /** category id -> explicit package order */
    val order: Map<String, List<String>> = emptyMap(),
    val hidden: Set<String> = emptySet(),
    /** packages seen on the last scan — new installs are auto-added to the first section */
    val knownApps: Set<String> = emptySet(),
    val wallpaper: Int = 1, // Aurora
    val useCustomWallpaper: Boolean = false,
    /** video wallpaper: persisted content-URI of a local video, looped muted */
    val videoUri: String = "",
    val useVideoWallpaper: Boolean = false,
    /** built-in aerials source */
    val useBuiltinAerials: Boolean = false,
    /** which built-in collection (index into BuiltinAerials.SOURCES; 0 = all) */
    val builtinSource: Int = 0,
    /** video wallpaper playback speed: index into VIDEO_SPEEDS */
    val videoSpeed: Int = 3, // 1x
    val accent: Int = 0,
    val h24: Boolean = true,
    val showHidden: Boolean = false,
    val setupDone: Boolean = false,
    // ----- status bar -----
    val showStatusBar: Boolean = true,
    /** package of the app the VPN icon opens; empty = system VPN settings */
    val vpnApp: String = "",
    val showVpnButton: Boolean = true,
    /** wrap the status-bar icons in the same glass panel as dock mode */
    val statusBarGlass: Boolean = true,
    /** index into DATE_FORMATS; 0 = no date shown */
    val dateFormat: Int = 0,
    // ----- display options -----
    /** wallpaper dimming: 0 = top & bottom, 1 = top, 2 = bottom, 3 = full, 4 = off */
    val scrimMode: Int = 1, // Top
    val showCategoryNames: Boolean = true,
    val showAppLabels: Boolean = true,
    /** spacing step 0..4 (see GAP_SIZES) */
    val spacing: Int = 1, // Small
    /** icon size step 0..4 (see ICON_SIZES) */
    val iconScale: Int = 1, // Small
    /** icon/panel corner roundness step 0..4 (see CORNER_RADII) */
    val cornerRadius: Int = 3, // Large
    /** UI scale: 0 = Auto (compact high-DPI TVs), 1..5 = fixed (see UI_SCALES) */
    val uiScale: Int = 0, // Auto
    /** language code (e.g. "fr", "de"); empty = system default */
    val language: String = "",
    /** 0 = carousel (fixed selection), 1 = grid, 2 = dock */
    val layout: Int = 2, // Dock
    // ----- location (shared by prayer times + weather) -----
    val locName: String = "",
    val locLat: Double = 0.0,
    val locLon: Double = 0.0,
    /** IANA time zone of the chosen city, e.g. "Asia/Riyadh" */
    val locTz: String = "",
    // ----- prayer times & adhan -----
    val prayerEnabled: Boolean = false,
    /** index into PRAYER_METHODS */
    val prayerMethod: Int = 0,
    val asrHanafi: Boolean = false,
    val showPrayerChip: Boolean = true,
    val adhanEnabled: Boolean = true,
    /** which prayers play the adhan (keys of [Prayer]) */
    val adhanPrayers: Set<String> = setOf("fajr", "dhuhr", "asr", "maghrib", "isha"),
    /** display name of the user-picked adhan audio (copied to filesDir/adhan.audio); empty = default tone */
    val adhanFileName: String = "",
    // ----- mawaqit.net (mosque timetable; overrides the offline calculation) -----
    val mawaqitEnabled: Boolean = false,
    /** slug of the chosen mosque on mawaqit.net */
    val mawaqitSlug: String = "",
    val mawaqitName: String = "",
    /** serialized MawaqitSchedule (whole-year calendar), refreshed from the network */
    val mawaqitData: String = "",
    val mawaqitUpdated: Long = 0L,
    // ----- weather -----
    val weatherEnabled: Boolean = false,
    val showWeatherChip: Boolean = true,
    val tempFahrenheit: Boolean = false,
    // ----- screen saver -----
    val saverEnabled: Boolean = true,
    /** index into SAVER_DELAYS */
    val saverDelay: Int = 2, // 60 s
    /** clock design 0..8 (see ClockStyles.kt) */
    val saverClock: Int = 0,
    val saverShowDate: Boolean = true,
    /** show weather + next prayer line on the screen saver */
    val saverShowInfo: Boolean = true,
    /** show a random hadith on the screen saver, rotating */
    val saverShowHadith: Boolean = true,
    /** index into HADITH_INTERVALS */
    val hadithInterval: Int = 2, // 45 s
    /** use the launcher wallpaper (incl. live aerial / video) behind the screen saver */
    val saverUseWallpaper: Boolean = true,
    /** update notifications: 0 = not asked yet, 1 = daily check, 2 = manual only (see Updates) */
    val updateMode: Int = 0,
    val updateLastCheck: Long = 0L,
    val updateTag: String = "",
    val updateUrl: String = "",
    val updateNotes: String = "",
    /** download address of the APK attached to the announced release */
    val updateApk: String = "",
)

/** Screen-saver idle delays in seconds. */
val SAVER_DELAYS = listOf(15, 30, 60, 120, 300, 600)

const val LAYOUT_CAROUSEL = 0
const val LAYOUT_GRID = 1
const val LAYOUT_DOCK = 2

/** Status bar date formats (SimpleDateFormat patterns); index 0 = off. */
val DATE_FORMATS = listOf("", "EEE d", "EEE d MMM", "d MMM yyyy", "dd/MM", "MM/dd", "yyyy-MM-dd")

/** Sorted by user base — the display name is localized in the UI via string resource. */
val LANGUAGES = listOf(
    "",     // system default
    "zh", "es", "ja", "de", "fr",   // tier 1
    "pt", "ru", "ko", "ar", "it",   // tier 2
    "tr", "pl", "nl", "hi", "th", "in", "vi", // tier 3
)

private val Context.dataStore by preferencesDataStore(name = "launcher")
private val KEY_CONFIG = stringPreferencesKey("config")
private val json = Json { ignoreUnknownKeys = true }

class ConfigStore(private val context: Context) {

    val flow: Flow<LauncherConfig> = context.dataStore.data.map { prefs ->
        prefs[KEY_CONFIG]?.let {
            runCatching { json.decodeFromString<LauncherConfig>(it) }.getOrNull()
        } ?: LauncherConfig(categories = defaultCategories(context))
    }

    private fun defaultCategories(ctx: Context) = listOf(
        CategoryCfg("streaming", ctx.getString(R.string.cat_streaming)),
        CategoryCfg("games", ctx.getString(R.string.cat_games)),
        CategoryCfg("music", ctx.getString(R.string.cat_music)),
        CategoryCfg("apps", ctx.getString(R.string.cat_apps)),
    )

    suspend fun update(transform: (LauncherConfig) -> LauncherConfig) {
        context.dataStore.edit { prefs ->
            val current = prefs[KEY_CONFIG]?.let {
                runCatching { json.decodeFromString<LauncherConfig>(it) }.getOrNull()
            } ?: LauncherConfig()
            prefs[KEY_CONFIG] = json.encodeToString(transform(current))
        }
    }
}
