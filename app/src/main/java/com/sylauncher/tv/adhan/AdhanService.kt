package com.sylauncher.tv.adhan

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.sylauncher.tv.MainActivity
import com.sylauncher.tv.R
import com.sylauncher.tv.data.Prayer
import com.sylauncher.tv.data.prayerNameRes
import java.io.File

/**
 * Plays the adhan in a foreground service so it works while another app is on
 * screen. The notification carries a "Stop" action; the launcher UI shows the
 * same stop button as a dialog (see AdhanState).
 */
class AdhanService : Service() {

    private var player: MediaPlayer? = null
    private val handler = Handler(Looper.getMainLooper())
    private val timeout = Runnable { stopAdhan() }
    private val focusListener = AudioManager.OnAudioFocusChangeListener { }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopAdhan()
            return START_NOT_STICKY
        }
        startAdhan(intent?.getStringExtra(EXTRA_PRAYER) ?: Prayer.DHUHR.key)
        return START_NOT_STICKY
    }

    private fun localized(): Context {
        val lang = MainActivity.currentLocalePref(this)
        return if (lang.isEmpty()) this else MainActivity.applyLocale(this, lang)
    }

    private fun startAdhan(key: String) {
        val prayer = Prayer.values().firstOrNull { it.key == key } ?: Prayer.DHUHR
        val ctx = localized()

        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, ctx.getString(R.string.adhan_channel), NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val immutable = if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
        val stopPi = PendingIntent.getService(
            this, 2,
            Intent(this, AdhanService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or immutable,
        )
        val openPi = PendingIntent.getActivity(
            this, 3,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or immutable,
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(ctx.getString(R.string.adhan_notif_title, ctx.getString(prayerNameRes(prayer))))
            .setContentText(ctx.getString(R.string.adhan_notif_text))
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openPi)
            .addAction(0, ctx.getString(R.string.adhan_stop), stopPi)
            .build()
        ServiceCompat.startForeground(
            this, NOTIF_ID, notification,
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0,
        )

        stopPlayer()
        AdhanState.ringing.value = key
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            @Suppress("DEPRECATION")
            am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            val mp = MediaPlayer()
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            val f = File(filesDir, AUDIO_FILE)
            if (f.exists() && f.length() > 0) {
                mp.setDataSource(f.absolutePath)
            } else {
                // Built-in adhan (res/raw/adhan_default.m4a)
                val afd = resources.openRawResourceFd(R.raw.adhan_default)
                try {
                    mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                } finally {
                    afd.close()
                }
            }
            mp.setOnCompletionListener { stopAdhan() }
            mp.setOnErrorListener { _, _, _ -> stopAdhan(); true }
            mp.setOnPreparedListener { it.start() }
            mp.prepareAsync()
            player = mp
        } catch (e: Exception) {
            stopAdhan()
            return
        }
        // Safety net: never ring longer than 10 minutes.
        handler.removeCallbacks(timeout)
        handler.postDelayed(timeout, 10 * 60_000L)
    }

    private fun stopPlayer() {
        player?.let {
            runCatching { if (it.isPlaying) it.stop() }
            runCatching { it.release() }
        }
        player = null
        runCatching {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            @Suppress("DEPRECATION")
            am.abandonAudioFocus(focusListener)
        }
    }

    private fun stopAdhan() {
        handler.removeCallbacks(timeout)
        stopPlayer()
        AdhanState.ringing.value = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(timeout)
        stopPlayer()
        AdhanState.ringing.value = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.sylauncher.tv.ADHAN_STOP"
        const val EXTRA_PRAYER = "prayer"
        const val AUDIO_FILE = "adhan.audio"
        private const val CHANNEL_ID = "adhan"
        private const val NOTIF_ID = 4101

        /** Start playing now (used by the alarm receiver and the "test" button). */
        fun play(context: Context, prayerKey: String) {
            androidx.core.content.ContextCompat.startForegroundService(
                context,
                Intent(context, AdhanService::class.java).putExtra(EXTRA_PRAYER, prayerKey),
            )
        }

        fun stop(context: Context) {
            context.startService(Intent(context, AdhanService::class.java).setAction(ACTION_STOP))
        }
    }
}
