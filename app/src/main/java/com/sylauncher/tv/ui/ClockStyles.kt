package com.sylauncher.tv.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/** Number of clock designs: 0-4 digital, 5-8 analog (matches the reference image). */
const val CLOCK_STYLE_COUNT = 9

private val Purple = Color(0xFF8B5CF6)
private val PurpleSoft = Color(0xFFB794FF)

/**
 * One clock face. [now] is epoch millis — the caller ticks it (1 s) so the
 * second hand moves. [s] scales the whole thing (settings preview uses < 1).
 */
@Composable
fun ClockFace(
    style: Int,
    now: Long,
    h24: Boolean,
    showDate: Boolean,
    locale: Locale,
    modifier: Modifier = Modifier,
    s: Float = 1f,
) {
    val date = SimpleDateFormat("EEE, MMM d", locale).format(Date(now))
    if (style.coerceIn(0, CLOCK_STYLE_COUNT - 1) <= 4) {
        val hm = SimpleDateFormat(if (h24) "HH:mm" else "h:mm", locale).format(Date(now))
        val ap = if (h24) "" else SimpleDateFormat("a", locale).format(Date(now))
        DigitalClock(style.coerceIn(0, 4), hm, ap, date, showDate, s, modifier)
    } else {
        AnalogClock(style.coerceIn(5, 8), now, date, showDate, s, modifier)
    }
}

/* ------------------------------- digital ------------------------------- */

@Composable
private fun DigitalClock(
    style: Int, hm: String, ap: String, date: String, showDate: Boolean, s: Float, modifier: Modifier,
) {
    val serif = style == 0 || style == 4
    val family = if (serif) FontFamily.Serif else FontFamily.SansSerif
    val weight = when (style) {
        1, 3 -> FontWeight.ExtraLight
        2 -> FontWeight.Bold
        else -> FontWeight.Medium
    }
    val apColor = if (style == 2) PurpleSoft else Color.White
    val timeSize = (if (style == 3) 84 else 112).sp * s
    val apSize = (if (style == 3) 28 else 36).sp * s

    @Composable
    fun TimeText() {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp * s)) {
            Text(
                hm, color = Color.White, fontFamily = family, fontWeight = weight,
                fontSize = timeSize,
                style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
                modifier = Modifier.alignByBaseline(),
            )
            if (ap.isNotEmpty()) {
                Text(
                    ap, color = apColor, fontFamily = family, fontWeight = FontWeight.Normal,
                    fontSize = apSize, modifier = Modifier.alignByBaseline(),
                )
            }
        }
    }

    @Composable
    fun DateLine(withLines: Boolean, star: Boolean = false) {
        if (!showDate) return
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp * s)) {
            if (withLines) Box(Modifier.width(70.dp * s).height(1.dp).background(Color.White.copy(alpha = 0.55f)))
            Text(date, color = Color.White.copy(alpha = 0.92f), fontFamily = family, fontSize = 24.sp * s)
            if (withLines) Box(Modifier.width(70.dp * s).height(1.dp).background(Color.White.copy(alpha = 0.55f)))
        }
        if (star) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp * s)) {
                Box(Modifier.width(90.dp * s).height(1.dp).background(Brush.horizontalGradient(listOf(Color.Transparent, Purple))))
                Text("✦", color = PurpleSoft, fontSize = 20.sp * s)
                Box(Modifier.width(90.dp * s).height(1.dp).background(Brush.horizontalGradient(listOf(Purple, Color.Transparent))))
            }
        }
    }

    @Composable
    fun GlowLine(w: Int) {
        Box(
            Modifier.width(w.dp * s).height(3.dp * s).background(
                Brush.horizontalGradient(listOf(Color.Transparent, Purple, PurpleSoft, Purple, Color.Transparent))
            )
        )
    }

    when (style) {
        3 -> Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp * s)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(22.dp * s)) {
                TimeText()
                if (showDate) {
                    Box(Modifier.width(2.dp).height(70.dp * s).background(Color.White.copy(alpha = 0.6f)))
                    Text(date, color = Color.White.copy(alpha = 0.95f), fontFamily = family, fontSize = 26.sp * s)
                }
            }
            GlowLine(420)
        }
        1 -> Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp * s)) {
            TimeText()
            if (showDate) Text(date, color = Color.White.copy(alpha = 0.92f), fontFamily = family, fontSize = 26.sp * s)
            GlowLine(300)
        }
        4 -> Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp * s)) {
            TimeText()
            DateLine(withLines = true, star = true)
        }
        else -> Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp * s)) {
            TimeText()
            DateLine(withLines = true)
        }
    }
}

/* ------------------------------- analog ------------------------------- */

private val ROMAN = listOf("XII", "I", "II", "III", "IIII", "V", "VI", "VII", "VIII", "IX", "X", "XI")

@Composable
private fun AnalogClock(
    style: Int, now: Long, date: String, showDate: Boolean, s: Float, modifier: Modifier,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp * s)) {
        Canvas(Modifier.size(340.dp * s)) {
            val cal = Calendar.getInstance().apply { timeInMillis = now }
            val sec = cal.get(Calendar.SECOND) + cal.get(Calendar.MILLISECOND) / 1000f
            val min = cal.get(Calendar.MINUTE) + sec / 60f
            val hr = (cal.get(Calendar.HOUR) % 12) + min / 60f
            drawFace(style)
            val r = size.minDimension / 2f
            val c = center
            fun hand(angleDeg: Float, len: Float, tail: Float, width: Float, color: Color) {
                val a = Math.toRadians((angleDeg - 90f).toDouble())
                val dx = cos(a).toFloat()
                val dy = sin(a).toFloat()
                drawLine(
                    color, Offset(c.x - dx * tail, c.y - dy * tail), Offset(c.x + dx * len, c.y + dy * len),
                    strokeWidth = width, cap = StrokeCap.Round,
                )
            }
            hand(hr * 30f, r * 0.50f, 0f, r * 0.045f, Color.White)
            hand(min * 6f, r * 0.72f, 0f, r * 0.035f, Color.White)
            hand(sec * 6f, r * 0.78f, r * 0.20f, r * 0.014f, Purple)
            drawCircle(Color.White, r * 0.035f, c)
            drawCircle(Purple, r * 0.016f, c)
        }
        if (showDate) Text(date, color = Color.White.copy(alpha = 0.9f), fontSize = 22.sp * s)
    }
}

private fun DrawScope.drawFace(style: Int) {
    val r = size.minDimension / 2f
    val c = center
    fun polar(angleDeg: Float, radius: Float): Offset {
        val a = Math.toRadians((angleDeg - 90f).toDouble())
        return Offset(c.x + cos(a).toFloat() * radius, c.y + sin(a).toFloat() * radius)
    }
    val white = Color.White
    when (style) {
        5, 6 -> {
            // numerals (Arabic digits or Roman), upright
            val paint = Paint().apply {
                isAntiAlias = true
                color = android.graphics.Color.WHITE
                textAlign = Paint.Align.CENTER
                textSize = r * (if (style == 5) 0.15f else 0.12f)
                typeface = if (style == 5) Typeface.create("sans-serif", Typeface.NORMAL)
                else Typeface.create(Typeface.SERIF, Typeface.NORMAL)
            }
            for (i in 0 until 12) {
                val p = polar(i * 30f, r * 0.82f)
                val label = if (style == 5) (if (i == 0) "12" else "$i") else ROMAN[i]
                drawContext.canvas.nativeCanvas.drawText(label, p.x, p.y + paint.textSize * 0.35f, paint)
            }
            if (style == 5) {
                for (i in 0 until 60) {
                    val major = i % 5 == 0
                    drawLine(
                        white.copy(alpha = if (major) 0.8f else 0.4f),
                        polar(i * 6f, r * (if (major) 0.94f else 0.96f)), polar(i * 6f, r),
                        strokeWidth = if (major) 2.5f else 1.5f, cap = StrokeCap.Round,
                    )
                }
            }
        }
        7 -> for (i in 0 until 12) {
            drawCircle(white.copy(alpha = 0.95f), r * 0.025f, polar(i * 30f, r * 0.92f))
        }
        else -> for (i in 0 until 12) { // 8: hour dashes
            val major = i % 3 == 0
            drawLine(
                white.copy(alpha = 0.9f),
                polar(i * 30f, r * (if (major) 0.80f else 0.86f)), polar(i * 30f, r * 0.96f),
                strokeWidth = if (major) 5f else 3.5f, cap = StrokeCap.Round,
            )
        }
    }
}

/** Gradient used behind the clocks (screen saver + preview) — mirrors the reference image. */
val SaverBrush: Brush = Brush.linearGradient(
    listOf(Color(0xFF3A57C4), Color(0xFF6A62CF), Color(0xFFB08AD0), Color(0xFF4A78DC)),
)
