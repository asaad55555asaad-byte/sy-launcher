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
        Box(Modifier.fillMaxSize().background(SaverBrush)) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.18f)))
            ClockFace(
                style = config.saverClock,
                now = now,
                h24 = config.h24,
                showDate = config.saverShowDate,
                locale = locale,
                modifier = Modifier.align(Alignment.Center).offset(dx, dy),
            )
            if (config.saverShowInfo && infoLine.isNotEmpty()) {
                Column(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(infoLine, color = Color.White.copy(alpha = 0.9f), fontSize = 24.sp)
                }
            }
        }
    }
}
