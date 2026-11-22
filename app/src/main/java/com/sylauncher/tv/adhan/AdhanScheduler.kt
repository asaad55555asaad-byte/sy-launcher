package com.sylauncher.tv.adhan

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.sylauncher.tv.data.ConfigStore
import com.sylauncher.tv.data.LauncherConfig
import com.sylauncher.tv.data.PrayerCalc
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Keeps exactly one alarm armed: the next prayer that should play the adhan. */
object AdhanScheduler {
    const val ACTION_ALARM = "com.sylauncher.tv.ADHAN_ALARM"
    private const val REQUEST = 1001

    private fun pending(context: Context, key: String?): PendingIntent {
        val i = Intent(context, AdhanReceiver::class.java).setAction(ACTION_ALARM)
        if (key != null) i.putExtra(AdhanService.EXTRA_PRAYER, key)
        val immutable = if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
        return PendingIntent.getBroadcast(context, REQUEST, i, PendingIntent.FLAG_UPDATE_CURRENT or immutable)
    }

    fun schedule(context: Context, cfg: LauncherConfig, fromMs: Long = System.currentTimeMillis()) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if (!cfg.prayerEnabled || !cfg.adhanEnabled || cfg.locName.isEmpty()) {
            am.cancel(pending(context, null))
            return
        }
        val next = PrayerCalc.nextOf(cfg, fromMs) { it.key in cfg.adhanPrayers }
        if (next == null) {
            am.cancel(pending(context, null))
            return
        }
        val pi = pending(context, next.first.key)
        val canExact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        try {
            if (canExact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.second, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.second, pi)
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.second, pi)
        }
    }
}

/** Fired by the alarm: plays the adhan, then arms the following prayer. */
class AdhanReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AdhanScheduler.ACTION_ALARM) return
        val app = context.applicationContext
        val key = intent.getStringExtra(AdhanService.EXTRA_PRAYER).orEmpty()
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val cfg = ConfigStore(app).flow.first()
                if (cfg.prayerEnabled && cfg.adhanEnabled && key in cfg.adhanPrayers) {
                    AdhanService.play(app, key)
                }
                // +1 min so an alarm that fires a hair early can't re-arm the same prayer.
                AdhanScheduler.schedule(app, cfg, System.currentTimeMillis() + 60_000L)
            } finally {
                pending.finish()
            }
        }
    }
}

/** Re-arms the alarm after reboot, app update, clock or time-zone change. */
class AdhanBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                AdhanScheduler.schedule(app, ConfigStore(app).flow.first())
            } finally {
                pending.finish()
            }
        }
    }
}
