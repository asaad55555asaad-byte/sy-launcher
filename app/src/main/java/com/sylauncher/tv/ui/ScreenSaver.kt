package com.sylauncher.tv.ui

import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import com.sylauncher.tv.data.HADITH_INTERVALS
import com.sylauncher.tv.data.HadithItem
import com.sylauncher.tv.data.HadithRepo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.sylauncher.tv.data.LauncherConfig
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Locale

/** Shared idle/wake state. MainActivity feeds it from every input event. */
object ScreenSaverState {
    val active = MutableStateFlow(false)

    @Volatile
    var lastInput: Long = SystemClock.elapsedRealtime()
        private set

    /** Key whose release must be swallowed after it woke the saver. */
    @Volatile
    private var swallowKeyUp = -1

    fun touch() {
        lastInput = SystemClock.elapsedRealtime()
    }

    fun wake() {
        active.value = false
        touch()
    }

    /** Returns true when the event was consumed by the saver. */
    fun onKey(event: KeyEvent): Boolean {
        if (active.value) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                swallowKeyUp = event.keyCode
                wake()
            }
            return true
        }
        if (event.action == KeyEvent.ACTION_UP && event.keyCode == swallowKeyUp) {
            swallowKeyUp = -1
            return true
        }
        touch()
        return false
    }
}

@Composable
fun ScreenSaver(
    visible: Boolean,
    config: LauncherConfig,
    now: Long,
    locale: Locale,
    infoLine: String,
) {
    val context = LocalContext.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(700)),
        exit = fadeOut(tween(250)),
        modifier = Modifier.fillMaxSize(),
    ) {
        // Drift a few dp every minute so a static clock never burns into the panel.
        val phase = ((now / 60_000L) % 4).toInt()
        val dx by animateDpAsState(listOf(0, 24, 0, (-24)).get(phase).dp, tween(4000), label = "driftX")
        val dy by animateDpAsState(listOf(0, 12, 24, 12).get(phase).dp, tween(4000), label = "driftY")

        // Hadiths: loaded off the main thread, shown in a shuffled order so none
        // repeats until all have been seen; swapped every [interval] seconds.
        val hadiths by androidx.compose.runtime.produceState(emptyList<HadithItem>(), config.saverShowHadith) {
            value = if (config.saverShowHadith) {
                withContext(Dispatchers.IO) { HadithRepo.load(context) }
            } else emptyList()
        }
        val order = remember(hadiths) { hadiths.indices.shuffled() }
        var pos by remember(hadiths) { mutableIntStateOf(0) }
        val interval = HADITH_INTERVALS[config.hadithInterval.coerceIn(0, HADITH_INTERVALS.size - 1)]
        LaunchedEffect(hadiths, interval) {
            if (hadiths.size < 2) return@LaunchedEffect
            while (true) {
                delay(interval * 1000L)
                pos = (pos + 1) % order.size
            }
        }

        // With the wallpaper option the (live) wallpaper behind the launcher shows
        // through, just dimmed for legibility; otherwise the classic solid backdrop.
        val bg = if (config.saverUseWallpaper) Modifier else Modifier.background(SaverBrush)
        val dim = if (config.saverUseWallpaper) 0.35f else 0.18f
        Box(Modifier.fillMaxSize().then(bg)) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dim)))
            ClockFace(
                style = config.saverClock,
                now = now,
                h24 = config.h24,
                showDate = config.saverShowDate,
                locale = locale,
                modifier = Modifier.align(Alignment.Center).offset(dx, dy),
            )
            val showInfo = config.saverShowInfo && infoLine.isNotEmpty()
            val hadithOn = hadiths.isNotEmpty() && order.isNotEmpty()
            if (hadithOn || showInfo) {
                Column(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp, start = 64.dp, end = 64.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    if (hadithOn) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                            Crossfade(
                                targetState = order[pos.coerceIn(0, order.size - 1)],
                                animationSpec = tween(1200),
                                label = "hadith",
                            ) { i ->
                                val h = hadiths[i]
                                Column(
                                    Modifier.widthIn(max = 1100.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        "«${h.t}»",
                                        color = Color.White,
                                        fontSize = if (h.t.length > 170) 26.sp else 32.sp,
                                        lineHeight = if (h.t.length > 170) 40.sp else 48.sp,
                                        textAlign = TextAlign.Center,
                                    )
                                    if (h.s.isNotEmpty()) {
                                        Text(
                                            h.s,
                                            color = Color.White.copy(alpha = 0.7f),
                                            fontSize = 20.sp,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (showInfo) {
                        Text(infoLine, color = Color.White.copy(alpha = 0.9f), fontSize = 24.sp)
                    }
                }
            }
        }
    }
}
