package com.sylauncher.tv.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import com.sylauncher.tv.R
import com.sylauncher.tv.adhan.AdhanService
import com.sylauncher.tv.data.ConfigStore
import com.sylauncher.tv.data.FIVE_PRAYERS
import com.sylauncher.tv.data.LauncherConfig
import com.sylauncher.tv.data.HADITH_INTERVALS
import com.sylauncher.tv.data.Mawaqit
import com.sylauncher.tv.data.MawaqitSchedule
import com.sylauncher.tv.data.MosqueHit
import com.sylauncher.tv.data.PRAYER_METHODS
import com.sylauncher.tv.data.Place
import com.sylauncher.tv.data.Prayer
import com.sylauncher.tv.data.SAVER_DELAYS
import com.sylauncher.tv.data.WeatherApi
import com.sylauncher.tv.data.prayerNameRes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private fun displayName(context: Context, uri: Uri): String =
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment.orEmpty().ifEmpty { "adhan" }

@Composable
private fun ScreenTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(bottom = 12.dp, start = 8.dp),
    )
}

/* ------------------------------ location picker ------------------------------ */

@Composable
fun LocationDialog(lang: String, onPick: (Place) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Place>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun doSearch() {
        if (query.isBlank() || busy) return
        busy = true
        scope.launch {
            results = WeatherApi.search(query, lang)
            busy = false
            searched = true
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.width(440.dp).height(540.dp),
        ) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.location_dialog_title), style = MaterialTheme.typography.titleMedium)
                val f = initialFocus()
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { doSearch() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TButton(onClick = { doSearch() }) { Text(stringResource(R.string.search)) }
                    TButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                }
                if (busy) Text(stringResource(R.string.searching), color = MaterialTheme.colorScheme.onSurfaceVariant)
                else if (searched && results.isEmpty()) {
                    Text(stringResource(R.string.no_results), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(results) { p ->
                        SettingsItem(
                            selected = false,
                            onClick = { onPick(p) },
                            headlineContent = { Text(p.label) },
                        )
                    }
                }
            }
        }
    }
}

private fun LauncherConfig.withPlace(p: Place) =
    copy(locName = p.name, locLat = p.lat, locLon = p.lon, locTz = p.tz)

/* ------------------------------ mawaqit mosque picker ------------------------------ */

@Composable
fun MosqueDialog(onPicked: (MawaqitSchedule) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var link by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<MosqueHit>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun load(input: String) {
        if (busy) return
        busy = true
        failed = false
        scope.launch {
            val sch = Mawaqit.fetchSchedule(input)
            busy = false
            if (sch != null) onPicked(sch) else failed = true
        }
    }

    fun doSearch() {
        if (query.isBlank() || busy) return
        busy = true
        failed = false
        scope.launch {
            results = Mawaqit.search(query)
            busy = false
            searched = true
        }
    }

    @Composable
    fun Field(value: String, onChange: (String) -> Unit, ime: ImeAction, onGo: () -> Unit, mod: Modifier = Modifier) {
        Box(
            Modifier
                .fillMaxWidth()
                .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                .padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ime),
                keyboardActions = KeyboardActions(onSearch = { onGo() }, onGo = { onGo() }),
                modifier = mod.fillMaxWidth(),
            )
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.width(480.dp).height(600.dp),
        ) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.mawaqit_dialog_title), style = MaterialTheme.typography.titleMedium)
                val f = initialFocus()
                Field(query, { query = it }, ImeAction.Search, { doSearch() }, Modifier.focusRequester(f))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TButton(onClick = { doSearch() }) { Text(stringResource(R.string.search)) }
                    TButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                }
                Text(
                    stringResource(R.string.mawaqit_paste_hint),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                )
                Field(link, { link = it }, ImeAction.Go, { if (link.isNotBlank()) load(link) })
                TButton(onClick = { if (link.isNotBlank()) load(link) }) {
                    Text(stringResource(R.string.mawaqit_use_link))
                }
                if (busy) Text(stringResource(R.string.searching), color = MaterialTheme.colorScheme.onSurfaceVariant)
                else if (failed) Text(stringResource(R.string.mawaqit_failed), color = MaterialTheme.colorScheme.error)
                else if (searched && results.isEmpty()) {
                    Text(stringResource(R.string.mawaqit_search_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(results) { h ->
                        SettingsItem(
                            selected = false,
                            onClick = { load(h.slug) },
                            headlineContent = { Text(h.name) },
                            supportingContent = { Text(h.place) },
                        )
                    }
                }
            }
        }
    }
}

private fun LauncherConfig.withMosque(s: MawaqitSchedule): LauncherConfig {
    val base = copy(
        mawaqitEnabled = true,
        mawaqitSlug = s.slug,
        mawaqitName = s.name,
        mawaqitData = Mawaqit.encode(s),
        mawaqitUpdated = System.currentTimeMillis(),
        prayerEnabled = true,
    )
    // The shared location is only filled in when empty (weather keeps the user's own city).
    return if (locName.isEmpty()) base.copy(locName = s.name, locLat = s.lat, locLon = s.lon, locTz = s.tz) else base
}

/* ------------------------------ prayer + adhan ------------------------------ */

@Composable
fun PrayerSettingsScreen(config: LauncherConfig, store: ConfigStore, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pickLocation by remember { mutableStateOf(false) }
    var pickMosque by remember { mutableStateOf(false) }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            runCatching { notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }

    // Copy the chosen audio into app storage so the service can always read it.
    val adhanPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val name = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            File(context.filesDir, AdhanService.AUDIO_FILE).outputStream().use { out ->
                                input.copyTo(out)
                            }
                        }
                        displayName(context, uri)
                    }.getOrNull()
                }
                if (name != null) store.update { it.copy(adhanFileName = name) }
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ScreenTitle(stringResource(R.string.item_prayer))
        val f = initialFocus()
        SettingsItem(
            selected = false,
            onClick = { scope.launch { store.update { it.copy(prayerEnabled = !it.prayerEnabled) } } },
            modifier = Modifier.focusRequester(f),
            headlineContent = { Text(stringResource(R.string.prayer_enable)) },
            trailingContent = { CheckMark(checked = config.prayerEnabled) },
        )
        SettingsItem(
            selected = false,
            onClick = { pickLocation = true },
            headlineContent = { Text(stringResource(R.string.location_label)) },
            supportingContent = {
                Text(config.locName.ifEmpty { stringResource(R.string.location_not_set) })
            },
        )
        SettingsItem(
            selected = false,
            onClick = { pickMosque = true },
            headlineContent = { Text(stringResource(R.string.mawaqit_item)) },
            supportingContent = {
                Text(config.mawaqitName.ifEmpty { stringResource(R.string.mawaqit_not_set) })
            },
        )
        if (config.mawaqitSlug.isNotEmpty()) {
            SettingsItem(
                selected = false,
                onClick = { scope.launch { store.update { it.copy(mawaqitEnabled = !it.mawaqitEnabled) } } },
                headlineContent = { Text(stringResource(R.string.mawaqit_use)) },
                supportingContent = { Text(stringResource(R.string.mawaqit_use_sub)) },
                trailingContent = { CheckMark(checked = config.mawaqitEnabled) },
            )
        }
        SelectorRow(
            label = stringResource(R.string.prayer_method),
            value = stringResource(PRAYER_METHODS[config.prayerMethod.coerceIn(0, PRAYER_METHODS.size - 1)].nameRes),
            steps = PRAYER_METHODS.size,
            current = config.prayerMethod.coerceIn(0, PRAYER_METHODS.size - 1),
            onSelect = { v -> scope.launch { store.update { it.copy(prayerMethod = v) } } },
        )
        SettingsItem(
            selected = false,
            onClick = { scope.launch { store.update { it.copy(asrHanafi = !it.asrHanafi) } } },
            headlineContent = { Text(stringResource(R.string.asr_hanafi)) },
            supportingContent = { Text(stringResource(R.string.asr_hanafi_sub)) },
            trailingContent = { CheckMark(checked = config.asrHanafi) },
        )
        SettingsItem(
            selected = false,
            onClick = { scope.launch { store.update { it.copy(showPrayerChip = !it.showPrayerChip) } } },
            headlineContent = { Text(stringResource(R.string.prayer_show_chip)) },
            trailingContent = { CheckMark(checked = config.showPrayerChip) },
        )

        SectionLabel(stringResource(R.string.adhan_section))
        SettingsItem(
            selected = false,
            onClick = {
                if (!config.adhanEnabled) ensureNotificationPermission()
                scope.launch { store.update { it.copy(adhanEnabled = !it.adhanEnabled) } }
            },
            headlineContent = { Text(stringResource(R.string.adhan_enable)) },
            supportingContent = { Text(stringResource(R.string.adhan_enable_sub)) },
            trailingContent = { CheckMark(checked = config.adhanEnabled) },
        )
        FIVE_PRAYERS.forEach { p ->
            SettingsItem(
                selected = false,
                enabled = config.adhanEnabled,
                onClick = {
                    scope.launch {
                        store.update { c ->
                            c.copy(
                                adhanPrayers = if (p.key in c.adhanPrayers) c.adhanPrayers - p.key
                                else c.adhanPrayers + p.key
                            )
                        }
                    }
                },
                headlineContent = { Text(stringResource(prayerNameRes(p))) },
                trailingContent = { CheckMark(checked = p.key in config.adhanPrayers) },
            )
        }
        SettingsItem(
            selected = false,
            onClick = { runCatching { adhanPicker.launch(arrayOf("audio/*")) } },
            headlineContent = { Text(stringResource(R.string.adhan_sound)) },
            supportingContent = {
                Text(config.adhanFileName.ifEmpty { stringResource(R.string.adhan_sound_default) })
            },
        )
        if (config.adhanFileName.isNotEmpty()) {
            SettingsItem(
                selected = false,
                onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { File(context.filesDir, AdhanService.AUDIO_FILE).delete() }
                        store.update { it.copy(adhanFileName = "") }
                    }
                },
                headlineContent = { Text(stringResource(R.string.adhan_sound_reset)) },
            )
        }
        SettingsItem(
            selected = false,
            onClick = {
                ensureNotificationPermission()
                AdhanService.play(context, Prayer.DHUHR.key)
            },
            headlineContent = { Text(stringResource(R.string.adhan_test)) },
        )
    }

    if (pickLocation) {
        LocationDialog(
            lang = config.language.ifEmpty { Locale.getDefault().language },
            onPick = { p ->
                pickLocation = false
                scope.launch { store.update { it.withPlace(p) } }
            },
            onDismiss = { pickLocation = false },
        )
    }
    if (pickMosque) {
        MosqueDialog(
            onPicked = { sch ->
                pickMosque = false
                scope.launch { store.update { it.withMosque(sch) } }
            },
            onDismiss = { pickMosque = false },
        )
    }
}

/* ------------------------------ weather ------------------------------ */

@Composable
fun WeatherSettingsScreen(config: LauncherConfig, store: ConfigStore, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var pickLocation by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ScreenTitle(stringResource(R.string.item_weather))
        val f = initialFocus()
        SettingsItem(
            selected = false,
            onClick = { scope.launch { store.update { it.copy(weatherEnabled = !it.weatherEnabled) } } },
            modifier = Modifier.focusRequester(f),
            headlineContent = { Text(stringResource(R.string.weather_enable)) },
            supportingContent = { Text(stringResource(R.string.weather_enable_sub)) },
            trailingContent = { CheckMark(checked = config.weatherEnabled) },
        )
        SettingsItem(
            selected = false,
            onClick = { pickLocation = true },
            headlineContent = { Text(stringResource(R.string.location_label)) },
            supportingContent = {
                Text(config.locName.ifEmpty { stringResource(R.string.location_not_set) })
            },
        )
        SettingsItem(
            selected = false,
            onClick = { scope.launch { store.update { it.copy(tempFahrenheit = !it.tempFahrenheit) } } },
            headlineContent = { Text(stringResource(R.string.temp_fahrenheit)) },
            trailingContent = { CheckMark(checked = config.tempFahrenheit) },
        )
        SettingsItem(
            selected = false,
            onClick = { scope.launch { store.update { it.copy(showWeatherChip = !it.showWeatherChip) } } },
            headlineContent = { Text(stringResource(R.string.weather_show_chip)) },
            trailingContent = { CheckMark(checked = config.showWeatherChip) },
        )
    }
    if (pickLocation) {
        LocationDialog(
            lang = config.language.ifEmpty { Locale.getDefault().language },
            onPick = { p ->
                pickLocation = false
                scope.launch { store.update { it.withPlace(p) } }
            },
            onDismiss = { pickLocation = false },
        )
    }
}

/* ------------------------------ screen saver ------------------------------ */

@Composable
fun SaverSettingsScreen(config: LauncherConfig, store: ConfigStore, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val locale = Locale.getDefault()
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1000L)
        }
    }
    val delayIdx = config.saverDelay.coerceIn(0, SAVER_DELAYS.size - 1)
    val secs = SAVER_DELAYS[delayIdx]
    val delayLabel = if (secs < 60) stringResource(R.string.seconds_short, secs)
    else stringResource(R.string.minutes_short, secs / 60)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ScreenTitle(stringResource(R.string.item_saver))
        Box(
            Modifier
                .fillMaxWidth()
                .height(210.dp)
                .padding(bottom = 8.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(SaverBrush),
            contentAlignment = Alignment.Center,
        ) {
            ClockFace(
                style = config.saverClock, now = now, h24 = config.h24,
                showDate = config.saverShowDate, locale = locale, s = 0.42f,
            )
        }
        val f = initialFocus()
        SettingsItem(
            selected = false,
            onClick = { scope.launch { store.update { it.copy(saverEnabled = !it.saverEnabled) } } },
            modifier = Modifier.focusRequester(f),
            headlineContent = { Text(stringResource(R.string.saver_enable)) },
            trailingContent = { CheckMark(checked = config.saverEnabled) },
        )
        SelectorRow(
            label = stringResource(R.string.saver_delay),
            value = delayLabel,
            steps = SAVER_DELAYS.size,
            current = delayIdx,
            onSelect = { v -> scope.launch { store.update { it.copy(saverDelay = v) } } },
        )
        val styleIdx = config.saverClock.coerceIn(0, CLOCK_STYLE_COUNT - 1)
        SelectorRow(
            label = stringResource(R.string.saver_clock_style),
            value = "${styleIdx + 1} / $CLOCK_STYLE_COUNT",
            steps = CLOCK_STYLE_COUNT,
            current = styleIdx,
            onSelect = { v -> scope.launch { store.update { it.copy(saverClock = v) } } },
        )
        SettingsItem(
            selected = false,
            onClick = { scope.launch { store.update { it.copy(saverShowDate = !it.saverShowDate) } } },
            headlineContent = { Text(stringResource(R.string.saver_show_date)) },
            trailingContent = { CheckMark(checked = config.saverShowDate) },
        )
        SettingsItem(
            selected = false,
            onClick = { scope.launch { store.update { it.copy(saverShowInfo = !it.saverShowInfo) } } },
            headlineContent = { Text(stringResource(R.string.saver_show_info)) },
            supportingContent = { Text(stringResource(R.string.saver_show_info_sub)) },
            trailingContent = { CheckMark(checked = config.saverShowInfo) },
        )
        SettingsItem(
            selected = false,
            onClick = { scope.launch { store.update { it.copy(h24 = !it.h24) } } },
            headlineContent = { Text(stringResource(R.string.clock_24h)) },
            trailingContent = { CheckMark(checked = config.h24) },
        )
        // ----- wallpaper behind the saver -----
        SettingsItem(
            selected = false,
            onClick = { scope.launch { store.update { it.copy(saverUseWallpaper = !it.saverUseWallpaper) } } },
            headlineContent = { Text(stringResource(R.string.saver_use_wallpaper)) },
            supportingContent = { Text(stringResource(R.string.saver_use_wallpaper_sub)) },
            trailingContent = { CheckMark(checked = config.saverUseWallpaper) },
        )
        // ----- hadith section: turn the hadiths on/off + rotation speed -----
        Text(
            stringResource(R.string.saver_hadith_section),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
        )
        SettingsItem(
            selected = false,
            onClick = { scope.launch { store.update { it.copy(saverShowHadith = !it.saverShowHadith) } } },
            headlineContent = { Text(stringResource(R.string.saver_hadith_show)) },
            supportingContent = { Text(stringResource(R.string.saver_hadith_show_sub)) },
            trailingContent = { CheckMark(checked = config.saverShowHadith) },
        )
        if (config.saverShowHadith) {
            val hIdx = config.hadithInterval.coerceIn(0, HADITH_INTERVALS.size - 1)
            SelectorRow(
                label = stringResource(R.string.saver_hadith_interval),
                value = stringResource(R.string.seconds_short, HADITH_INTERVALS[hIdx]).let {
                    val sec = HADITH_INTERVALS[hIdx]
                    if (sec < 60) it else stringResource(R.string.minutes_short, sec / 60)
                },
                steps = HADITH_INTERVALS.size,
                current = hIdx,
                onSelect = { v -> scope.launch { store.update { it.copy(hadithInterval = v) } } },
            )
        }
    }
}
