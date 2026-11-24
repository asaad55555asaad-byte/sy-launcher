package com.sylauncher.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Button
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import com.sylauncher.tv.R
import com.sylauncher.tv.data.DayWeather
import com.sylauncher.tv.data.LauncherConfig
import com.sylauncher.tv.data.Prayer
import com.sylauncher.tv.data.PrayerCalc
import com.sylauncher.tv.data.WeatherData
import com.sylauncher.tv.data.formatTemp
import com.sylauncher.tv.data.prayerNameRes
import com.sylauncher.tv.data.weatherEmoji
import com.sylauncher.tv.data.weatherLabelRes
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Small focusable pill in the status bar (weather / next prayer). */
@Composable
fun InfoChip(text: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.touchClick(onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.White.copy(alpha = 0.22f),
            contentColor = Color.White,
            focusedContentColor = Color.White,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleMedium,
            color = Color.White.copy(alpha = 0.92f),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

fun formatClock(ms: Long, h24: Boolean, tz: java.util.TimeZone, locale: Locale): String =
    SimpleDateFormat(if (h24) "HH:mm" else "h:mm a", locale).apply { timeZone = tz }.format(Date(ms))

@Composable
private fun PanelDialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(Modifier.width(420.dp).padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                content()
            }
        }
    }
}

/** Today's prayer times, next one highlighted. */
@Composable
fun PrayerDialog(config: LauncherConfig, now: Long, locale: Locale, onDismiss: () -> Unit) {
    val times = PrayerCalc.forDay(config, 0, now)
    val tz = PrayerCalc.timeZone(config)
    val next = PrayerCalc.nextOf(config, now)
    PanelDialog(onDismiss) {
        Text(stringResource(R.string.prayer_times_title), style = MaterialTheme.typography.titleMedium)
        Text(config.locName, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
        if (times == null) {
            Text(stringResource(R.string.prayer_no_location))
        } else {
            Prayer.values().forEach { p ->
                val isNext = next?.first == p && p != Prayer.SUNRISE
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(
                            if (isNext) Color.White.copy(alpha = 0.14f) else Color.Transparent,
                            RoundedCornerShape(10.dp),
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(stringResource(prayerNameRes(p)), fontSize = 18.sp)
                    Text(formatClock(times.getValue(p), config.h24, tz, locale), fontSize = 18.sp)
                }
            }
            if (next != null) {
                val mins = ((next.second - now) / 60_000L).toInt().coerceAtLeast(0)
                Text(
                    stringResource(
                        R.string.prayer_remaining,
                        stringResource(prayerNameRes(next.first)), mins / 60, mins % 60,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                )
            }
        }
        val f = initialFocus()
        TButton(onClick = onDismiss, modifier = Modifier.focusRequester(f)) { Text(stringResource(R.string.close)) }
    }
}

@Composable
fun WeatherDialog(config: LauncherConfig, weather: WeatherData?, locale: Locale, onDismiss: () -> Unit) {
    PanelDialog(onDismiss) {
        Text(config.locName, style = MaterialTheme.typography.titleMedium)
        if (weather == null) {
            Text(stringResource(R.string.weather_loading))
        } else {
            val f = config.tempFahrenheit
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(weatherEmoji(weather.code, weather.isDay), fontSize = 52.sp)
                Column {
                    Text(formatTemp(weather.temp, f), fontSize = 40.sp)
                    Text(stringResource(weatherLabelRes(weather.code)), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(
                stringResource(
                    R.string.weather_details,
                    formatTemp(weather.feels, f), weather.humidity, weather.wind.toInt(),
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp,
            )
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                weather.days.take(5).forEach { d -> DayRow(d, f, locale) }
            }
        }
        val fr = initialFocus()
        TButton(onClick = onDismiss, modifier = Modifier.focusRequester(fr)) { Text(stringResource(R.string.close)) }
    }
}

@Composable
private fun DayRow(d: DayWeather, fahrenheit: Boolean, locale: Locale) {
    val parsed = runCatching { SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(d.date) }.getOrNull()
    val name = parsed?.let { SimpleDateFormat("EEEE", locale).format(it) } ?: d.date
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(name, Modifier.width(120.dp), fontSize = 16.sp)
        Text(weatherEmoji(d.code), fontSize = 22.sp)
        Text("💧${d.rain}%", Modifier.width(64.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(Modifier.weight(1f))
        Text("${formatTemp(d.max, fahrenheit)} / ${formatTemp(d.min, fahrenheit)}", fontSize = 16.sp)
    }
}

/** Shown while the adhan plays; Close stops it. */
@Composable
fun AdhanOverlay(prayerKey: String, onStop: () -> Unit) {
    val prayer = Prayer.values().firstOrNull { it.key == prayerKey } ?: Prayer.DHUHR
    Dialog(onDismissRequest = onStop) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(
                Modifier.width(440.dp).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text("🕌", fontSize = 48.sp)
                Text(
                    stringResource(R.string.adhan_notif_title, stringResource(prayerNameRes(prayer))),
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(stringResource(R.string.adhan_notif_text), color = MaterialTheme.colorScheme.onSurfaceVariant)
                val f = initialFocus()
                TButton(onClick = onStop, modifier = Modifier.focusRequester(f)) {
                    Text(stringResource(R.string.adhan_stop))
                }
            }
        }
    }
}
