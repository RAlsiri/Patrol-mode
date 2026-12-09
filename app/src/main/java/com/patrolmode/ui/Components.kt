package com.patrolmode.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.patrolmode.data.Severity

/** Colour theme. [gold] is the accent colour (gold in the default theme). */
enum class AppTheme(
    val en: String, val ar: String, val light: Boolean,
    val bg: Long, val card: Long, val track: Long, val text: Long, val dim: Long, val accent: Long,
    val ok: Long, val watch: Long, val stop: Long,
) {
    GOLD("Gold", "الذهبي", false, 0xFF0B0F14, 0xFF151B23, 0xFF26303C, 0xFFE8EDF2, 0xFF8A96A3, 0xFFE8B04B, 0xFF3DDC84, 0xFFFFB020, 0xFFFF4D4F),
    BLUE("Blue", "الأزرق", false, 0xFF070A10, 0xFF121925, 0xFF233044, 0xFFE8EDF2, 0xFF8A96A3, 0xFF4C8DFF, 0xFF3DDC84, 0xFFFFB020, 0xFFFF4D4F),
    TEAL("Teal", "الفيروزي", false, 0xFF061318, 0xFF0F2027, 0xFF1F3640, 0xFFE6F0F2, 0xFF86A0A8, 0xFF2EC4B6, 0xFF3DDC84, 0xFFFFB020, 0xFFFF4D4F),
    RED("Red", "العنابي", false, 0xFF0D0809, 0xFF1C1214, 0xFF33232A, 0xFFF0E8EA, 0xFF9E8A90, 0xFFE0475A, 0xFF3DDC84, 0xFFFFB020, 0xFFFF5A5F),
    DAY("Day (white)", "النهاري (أبيض)", true, 0xFFEEF1F6, 0xFFFFFFFF, 0xFFDDE3EC, 0xFF15191F, 0xFF5E6875, 0xFF2F6BFF, 0xFF15924C, 0xFFB86E00, 0xFFD32F2F),
    SAND("Day (sand)", "النهاري (رملي)", true, 0xFFF2EDE4, 0xFFFFFCF6, 0xFFE4DCCD, 0xFF1D1A15, 0xFF6E665A, 0xFFB8700F, 0xFF15924C, 0xFFB86E00, 0xFFD32F2F),
}

/** Current colours. Backed by Compose state, so changing the theme recolours every screen. */
object Palette {
    var bg by mutableStateOf(Color(0xFF0B0F14)); private set
    var card by mutableStateOf(Color(0xFF151B23)); private set
    var track by mutableStateOf(Color(0xFF26303C)); private set
    var text by mutableStateOf(Color(0xFFE8EDF2)); private set
    var dim by mutableStateOf(Color(0xFF8A96A3)); private set
    var gold by mutableStateOf(Color(0xFFE8B04B)); private set
    var ok by mutableStateOf(Color(0xFF3DDC84)); private set
    var watch by mutableStateOf(Color(0xFFFFB020)); private set
    var stop by mutableStateOf(Color(0xFFFF4D4F)); private set
    var light by mutableStateOf(false); private set

    fun apply(t: AppTheme) {
        bg = Color(t.bg); card = Color(t.card); track = Color(t.track); text = Color(t.text); dim = Color(t.dim)
        gold = Color(t.accent); ok = Color(t.ok); watch = Color(t.watch); stop = Color(t.stop); light = t.light
    }
}

fun severityColor(s: Severity) = when (s) {
    Severity.OK -> Palette.ok
    Severity.WATCH -> Palette.watch
    Severity.STOP -> Palette.stop
}

val LocalArabic = compositionLocalOf { true }

/** Inline bilingual text helper. */
@Composable
fun tr(en: String, ar: String): String = if (LocalArabic.current) ar else en

@Composable
fun PatrolTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (Palette.light) androidx.compose.material3.lightColorScheme(
            primary = Palette.gold, onPrimary = Color.White, background = Palette.bg, surface = Palette.card,
            onSurface = Palette.text, onBackground = Palette.text, surfaceVariant = Palette.track,
        ) else darkColorScheme(
            primary = Palette.gold,
            onPrimary = Color.Black,
            background = Palette.bg,
            surface = Palette.card,
            onSurface = Palette.text,
            onBackground = Palette.text,
        ),
        content = content,
    )
}

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier
            .background(Palette.card, RoundedCornerShape(18.dp))
            .padding(14.dp)
    ) { content() }
}

/**
 * 240° arc gauge. Colour changes at [warn] and [danger] thresholds.
 */
@Composable
fun ArcGauge(
    label: String,
    value: Double?,
    unit: String,
    min: Double,
    max: Double,
    modifier: Modifier = Modifier,
    warn: Double? = null,
    danger: Double? = null,
    decimals: Int = 0,
) {
    val color = when {
        value == null -> Palette.dim
        danger != null && value >= danger -> Palette.stop
        warn != null && value >= warn -> Palette.watch
        else -> Palette.gold
    }
    val frac = value?.let { ((it - min) / (max - min)).coerceIn(0.0, 1.0).toFloat() } ?: 0f
    Card(modifier) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().aspectRatio(1.25f)) {
                Canvas(Modifier.fillMaxWidth().aspectRatio(1f).padding(6.dp)) {
                    val sw = size.minDimension * 0.09f
                    val d = size.minDimension - sw
                    val tl = Offset((size.width - d) / 2, (size.height - d) / 2)
                    drawArc(Palette.track, 150f, 240f, false, tl, Size(d, d), style = Stroke(sw, cap = StrokeCap.Round))
                    if (value != null) drawArc(color, 150f, 240f * frac, false, tl, Size(d, d), style = Stroke(sw, cap = StrokeCap.Round))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        value?.let { "%.${decimals}f".format(it) } ?: "--",
                        color = Palette.text, fontSize = 30.sp, fontWeight = FontWeight.Bold,
                    )
                    Text(unit, color = Palette.dim, fontSize = 13.sp)
                }
            }
            Text(label, color = Palette.dim, fontSize = 14.sp, textAlign = TextAlign.Center)
        }
    }
}

/** Small label/value tile. */
@Composable
fun Stat(label: String, value: String, modifier: Modifier = Modifier, color: Color = Palette.text) {
    Card(modifier) {
        Column(Modifier.fillMaxWidth()) {
            Text(label, color = Palette.dim, fontSize = 13.sp)
            Text(value, color = color, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun SeverityBadge(s: Severity) {
    val (en, ar) = when (s) {
        Severity.OK -> "OK" to "سليم"
        Severity.WATCH -> "Service soon" to "شيّك عليها قريب"
        Severity.STOP -> "STOP safely" to "وقّف بأمان"
    }
    Box(
        Modifier.background(severityColor(s).copy(alpha = 0.18f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) { Text(tr(en, ar), color = severityColor(s), fontSize = 13.sp, fontWeight = FontWeight.Bold) }
}

@Composable
fun SectionTitle(text: String) {
    Text(text, color = Palette.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 6.dp))
}

@Composable
fun Grid2(a: @Composable (Modifier) -> Unit, b: @Composable (Modifier) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        a(Modifier.weight(1f))
        b(Modifier.weight(1f))
    }
}
