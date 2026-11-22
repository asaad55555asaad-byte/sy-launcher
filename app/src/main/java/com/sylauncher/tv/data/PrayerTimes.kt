package com.sylauncher.tv.data

import com.sylauncher.tv.R
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

enum class Prayer(val key: String) {
    FAJR("fajr"), SUNRISE("sunrise"), DHUHR("dhuhr"), ASR("asr"), MAGHRIB("maghrib"), ISHA("isha")
}

/** The five obligatory prayers (sunrise is shown in the list but never rings). */
val FIVE_PRAYERS = listOf(Prayer.FAJR, Prayer.DHUHR, Prayer.ASR, Prayer.MAGHRIB, Prayer.ISHA)

fun prayerNameRes(p: Prayer): Int = when (p) {
    Prayer.FAJR -> R.string.prayer_fajr
    Prayer.SUNRISE -> R.string.prayer_sunrise
    Prayer.DHUHR -> R.string.prayer_dhuhr
    Prayer.ASR -> R.string.prayer_asr
    Prayer.MAGHRIB -> R.string.prayer_maghrib
    Prayer.ISHA -> R.string.prayer_isha
}

/** [ishaMinutes] > 0 means "Isha = Maghrib + N minutes" (Umm al-Qura style). */
data class PrayerMethod(val nameRes: Int, val fajrAngle: Double, val ishaAngle: Double, val ishaMinutes: Int = 0)

val PRAYER_METHODS = listOf(
    PrayerMethod(R.string.method_umm_al_qura, 18.5, 0.0, 90),
    PrayerMethod(R.string.method_mwl, 18.0, 17.0),
    PrayerMethod(R.string.method_egypt, 19.5, 17.5),
    PrayerMethod(R.string.method_karachi, 18.0, 18.0),
    PrayerMethod(R.string.method_isna, 15.0, 15.0),
    PrayerMethod(R.string.method_gulf, 19.5, 0.0, 90),
)

/**
 * Offline prayer-time calculator (same astronomical algorithm family as
 * praytimes.org). Accurate to about a minute; no network needed.
 */
object PrayerCalc {

    private fun rad(d: Double) = Math.toRadians(d)
    private fun deg(r: Double) = Math.toDegrees(r)
    private fun fixAngle(a: Double) = a - 360.0 * floor(a / 360.0)
    private fun fixHour(h: Double) = h - 24.0 * floor(h / 24.0)

    private fun julian(year: Int, month: Int, day: Int): Double {
        var y = year
        var m = month
        if (m <= 2) { y -= 1; m += 12 }
        val a = floor(y / 100.0)
        val b = 2 - a + floor(a / 4.0)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + day + b - 1524.5
    }

    private class Sun(val decl: Double, val eqt: Double)

    private fun sun(jd: Double): Sun {
        val d = jd - 2451545.0
        val g = fixAngle(357.529 + 0.98560028 * d)
        val q = fixAngle(280.459 + 0.98564736 * d)
        val l = fixAngle(q + 1.915 * sin(rad(g)) + 0.020 * sin(rad(2 * g)))
        val e = 23.439 - 0.00000036 * d
        val ra = fixHour(deg(atan2(cos(rad(e)) * sin(rad(l)), cos(rad(l)))) / 15.0)
        val decl = deg(asin(sin(rad(e)) * sin(rad(l))))
        return Sun(decl, q / 15.0 - ra)
    }

    private fun midDay(jd: Double, t: Double) = fixHour(12.0 - sun(jd + t).eqt)

    private fun angleTime(jd: Double, lat: Double, angle: Double, t: Double, ccw: Boolean): Double {
        val decl = sun(jd + t).decl
        val noon = midDay(jd, t)
        val x = (-sin(rad(angle)) - sin(rad(decl)) * sin(rad(lat))) / (cos(rad(decl)) * cos(rad(lat)))
        if (x < -1.0 || x > 1.0) return Double.NaN
        val dt = deg(acos(x)) / 15.0
        return noon + if (ccw) -dt else dt
    }

    private fun asrTime(jd: Double, lat: Double, factor: Double, t: Double): Double {
        val decl = sun(jd + t).decl
        val angle = -deg(atan(1.0 / (factor + tan(rad(abs(lat - decl))))))
        return angleTime(jd, lat, angle, t, false)
    }

    /** Local clock hours (0..24+) per prayer, or null at extreme latitudes. */
    private fun hours(
        year: Int, month: Int, day: Int,
        lat: Double, lon: Double, tzHours: Double,
        method: PrayerMethod, hanafi: Boolean,
    ): Map<Prayer, Double>? {
        val jd = julian(year, month, day) - lon / (15.0 * 24.0)
        val shift = tzHours - lon / 15.0
        val fajr = angleTime(jd, lat, method.fajrAngle, 5.0 / 24, true) + shift
        val rise = angleTime(jd, lat, 0.833, 6.0 / 24, true) + shift
        val dhuhr = midDay(jd, 12.0 / 24) + shift
        val asr = asrTime(jd, lat, if (hanafi) 2.0 else 1.0, 13.0 / 24) + shift
        val maghrib = angleTime(jd, lat, 0.833, 18.0 / 24, false) + shift
        val isha = if (method.ishaMinutes > 0) maghrib + method.ishaMinutes / 60.0
        else angleTime(jd, lat, method.ishaAngle, 18.0 / 24, false) + shift
        val all = mapOf(
            Prayer.FAJR to fajr, Prayer.SUNRISE to rise, Prayer.DHUHR to dhuhr,
            Prayer.ASR to asr, Prayer.MAGHRIB to maghrib, Prayer.ISHA to isha,
        )
        return if (all.values.any { it.isNaN() }) null else all
    }

    fun timeZone(cfg: LauncherConfig): TimeZone {
        val mq = Mawaqit.active(cfg)?.tz.orEmpty()
        return TimeZone.getTimeZone(mq.ifEmpty { cfg.locTz.ifEmpty { TimeZone.getDefault().id } })
    }

    /** Epoch millis of each prayer for the day [dayOffset] days from [nowMs] (in the city's zone). */
    fun forDay(cfg: LauncherConfig, dayOffset: Int, nowMs: Long): Map<Prayer, Long>? {
        if (cfg.locName.isEmpty()) return null
        val tz = timeZone(cfg)
        val cal = Calendar.getInstance(tz)
        cal.timeInMillis = nowMs
        cal.add(Calendar.DAY_OF_YEAR, dayOffset)
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH)
        val d = cal.get(Calendar.DAY_OF_MONTH)
        val midnight = Calendar.getInstance(tz).apply {
            clear()
            set(y, m, d, 0, 0, 0)
        }.timeInMillis
        val tzHours = tz.getOffset(midnight + 12 * 3_600_000L) / 3_600_000.0
        // Mosque timetable from mawaqit.net wins over the astronomical calculation.
        Mawaqit.active(cfg)?.timesFor(y, m, d, tz)?.let { t ->
            return Prayer.values().associateWith { t[it.ordinal] }
        }
        val method = PRAYER_METHODS[cfg.prayerMethod.coerceIn(0, PRAYER_METHODS.size - 1)]
        val h = hours(y, m + 1, d, cfg.locLat, cfg.locLon, tzHours, method, cfg.asrHanafi) ?: return null
        return h.mapValues { (_, v) -> midnight + (v * 3_600_000.0).toLong() }
    }

    /** First prayer after [nowMs] that passes [accept] (looks up to 3 days ahead). */
    fun nextOf(cfg: LauncherConfig, nowMs: Long, accept: (Prayer) -> Boolean = { true }): Pair<Prayer, Long>? {
        for (off in 0..2) {
            val t = forDay(cfg, off, nowMs) ?: return null
            for (p in FIVE_PRAYERS) {
                val ms = t[p] ?: continue
                if (ms > nowMs && accept(p)) return p to ms
            }
        }
        return null
    }
}
