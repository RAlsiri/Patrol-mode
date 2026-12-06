package com.patrolmode.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.patrolmode.CarViewModel
import com.patrolmode.data.Metric
import com.patrolmode.data.PerfTimer
import com.patrolmode.obd.FreezeFrame
import com.patrolmode.obd.Misfire
import kotlin.math.roundToInt

@Composable
fun PerformanceScreen(vm: CarViewModel) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PerfCard(vm)
        PowerCard(vm)
        GraphCard(vm)
    }
}

private fun sec(x: Double?) = x?.let { "%.1f".format(it) } ?: "--"

@Composable
private fun PerfCard(vm: CarViewModel) {
    val p by vm.perf.collectAsState()
    val d by vm.data.collectAsState()
    val s = vm.settings
    SectionTitle(tr("0–100 & 1/4 mile", "صفر لمية وربع ميل"))
    Card(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val (title, color) = when (p.state) {
                PerfTimer.State.WAITING -> tr("Stop the car to get ready", "وقّف السيارة عشان تتجهز") to Palette.dim
                PerfTimer.State.READY -> tr("READY – go when safe", "جاهز – انطلق لمّا يكون آمن") to Palette.ok
                PerfTimer.State.RUNNING -> tr("Timing…", "قاعد أحسب…") to Palette.gold
                PerfTimer.State.DONE -> (if (p.newBest) tr("🏆 New best!", "🏆 رقم قياسي جديد!") else tr("Done", "خلصت")) to Palette.gold
            }
            Text(title, color = color, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(if (p.state == PerfTimer.State.RUNNING) sec(p.elapsed) else sec(p.t100 ?: p.last?.t100),
                    color = Palette.text, fontSize = 56.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(6.dp))
                Text(tr("s", "ث"), color = Palette.dim, fontSize = 18.sp, modifier = Modifier.padding(bottom = 12.dp))
                Spacer(Modifier.weight(1f))
                Text("${d?.speed?.roundToInt() ?: "--"} " + tr("km/h", "كم/س"), color = Palette.dim, fontSize = 18.sp,
                    modifier = Modifier.padding(bottom = 12.dp))
            }
            Grid2(
                { Stat(tr("0–100 km/h", "صفر لمية"), sec(p.t100 ?: p.last?.t100) + tr(" s", " ث"), it) },
                { Stat(tr("1/4 mile", "ربع ميل"), sec(p.quarter ?: p.last?.quarter) + tr(" s", " ث") +
                    ((p.quarterSpeed ?: p.last?.quarterSpeed)?.let { v -> " @${v.roundToInt()}" } ?: ""), it) },
            )
            Text(tr("Best: ", "أحسن رقم: ") +
                (if (s.bestT100 > 0) tr("0–100 ", "صفر لمية ") + "%.1f".format(s.bestT100) + tr(" s", " ث") else "--") + " · " +
                (if (s.bestQuarter > 0) tr("1/4 mile ", "ربع ميل ") + "%.1f".format(s.bestQuarter) + tr(" s", " ث") else "--"),
                color = Palette.gold, fontSize = 14.sp)
            Text(tr("Stop for a second, then accelerate. Times are taken from the car's speed, so they are close (about ±0.3 s), not lab-exact. Only on a closed track or empty safe road – never in traffic.",
                    "وقّف ثانية وبعدين دوس. الوقت محسوب من سرعة السيارة، فهو قريب (تقريباً ±0.3 ثانية) مب دقيق ١٠٠٪. بس في حلبة أو مكان فاضي وآمن – لا تسويها في الشارع."),
                color = Palette.dim, fontSize = 12.sp)
        }
    }
}

@Composable
private fun PowerCard(vm: CarViewModel) {
    val p by vm.perf.collectAsState()
    val s = vm.settings
    SectionTitle(tr("Power (estimate)", "القوة (تقديرية)"))
    Card(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Grid2(
                { Stat(tr("Engine now", "المكينة الحين"), p.engineHp?.let { "${it.roundToInt()} hp" } ?: "--", it) },
                { Stat(tr("Engine peak (full throttle)", "أعلى قوة (دعسة كاملة)"), p.peakEngineHp?.let { "${it.roundToInt()} hp" } ?: "--", it, Palette.gold) },
            )
            Grid2(
                { Stat(tr("At the wheels (last run)", "على التواير (آخر مرة)"), (p.wheelHp ?: p.last?.peakWheelHp)?.let { "${it.roundToInt()} hp" } ?: "--", it) },
                { Stat(tr("Best at the wheels", "أحسن على التواير"), if (s.bestWheelHp > 0) "${s.bestWheelHp.roundToInt()} hp" else "--", it) },
            )
            TextButton(onClick = vm::resetPeakPower) { Text(tr("Reset peak", "صفّر أعلى قوة")) }
            Text(tr("Factory rating: 400 hp at the engine. Engine power is estimated from the air flow; wheel power from how fast the car speeds up (weight ~2,900 kg). Wheel power is always lower (gearbox and 4×4 losses). Use them to compare before/after, not as a dyno.",
                    "رقم المصنع: 400 حصان في المكينة. قوة المكينة محسوبة من كمية الهوا، وقوة التواير من سرعة التسارع (الوزن تقريباً 2,900 كيلو). قوة التواير دايماً أقل (الجير والدبل ياكلون منها). استخدمها للمقارنة قبل وبعد، مب بدال الداينو."),
                color = Palette.dim, fontSize = 12.sp)
        }
    }
}

@Composable
private fun GraphCard(vm: CarViewModel) {
    val samples by vm.samples.collectAsState()
    val ctx = LocalContext.current
    var metric by remember { mutableStateOf(Metric.COOLANT) }
    var minutes by remember { mutableIntStateOf(15) }
    val ar = LocalArabic.current
    SectionTitle(tr("Graphs & recording", "الرسوم والتسجيل"))
    Card(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Metric.entries.forEach { m -> Chip(if (ar) m.ar else m.en, m == metric) { metric = m } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(5, 15, 60).forEach { mins -> Chip(tr("$mins min", "$mins دقيقة"), mins == minutes) { minutes = mins } }
            }
            val cutoff = System.currentTimeMillis() - minutes * 60_000L
            val pts = samples.filter { it.t >= cutoff }.mapNotNull { s -> metric.get(s)?.let { s.t to it } }
            LineChart(pts, metric, cutoff)
            pts.map { it.second }.takeIf { it.isNotEmpty() }?.let { v ->
                Text(tr("Now ", "الحين ") + fmt(v.last(), metric) + " · " + tr("min ", "أقل ") + fmt(v.min(), metric) +
                    " · " + tr("max ", "أعلى ") + fmt(v.max(), metric), color = Palette.text, fontSize = 14.sp)
            }
            Text(tr("Recording: ", "التسجيل: ") + "${samples.size / 60} " + tr("min saved (last hour, one reading per second)", "دقيقة محفوظة (آخر ساعة، قراءة كل ثانية)"),
                color = Palette.dim, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.exportRecording(ctx) }, enabled = samples.isNotEmpty(), modifier = Modifier.weight(1f)) {
                    Text(tr("📤 Send file", "📤 ارسل الملف"), maxLines = 1)
                }
                OutlinedButton(onClick = vm::clearRecording, modifier = Modifier.weight(1f)) { Text(tr("Clear", "امسح"), maxLines = 1) }
            }
            Text(tr("The file (Excel/CSV) can go to a workshop by WhatsApp or email, or to Claude for analysis.",
                    "الملف (Excel/CSV) تقدر ترسله للكراج بالواتساب أو الإيميل، أو لـClaude يحلله."),
                color = Palette.dim, fontSize = 12.sp)
        }
    }
}

private fun fmt(v: Double, m: Metric) = when (m) {
    Metric.VOLT -> "%.1f".format(v)
    Metric.TRIM1, Metric.TRIM2 -> "%+.0f".format(v)
    else -> v.roundToInt().toString()
} + " " + m.unit

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(text, color = if (selected) Palette.bg else Palette.text, fontSize = 13.sp, maxLines = 1,
        modifier = Modifier.background(if (selected) Palette.gold else Palette.track, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp))
}

/** Simple line chart; warning and danger levels drawn as dashed lines. */
@Composable
private fun LineChart(pts: List<Pair<Long, Double>>, m: Metric, from: Long) {
    Box(Modifier.fillMaxWidth().height(180.dp).background(Palette.bg, RoundedCornerShape(12.dp))) {
        if (pts.size < 2) {
            Text(tr("No data yet – connect and drive", "ماشي بيانات – اتصل وسوق"), color = Palette.dim,
                modifier = Modifier.align(Alignment.Center))
            return@Box
        }
        val to = maxOf(System.currentTimeMillis(), pts.last().first)
        val values = pts.map { it.second } + listOfNotNull(m.warn, m.danger).filter { l -> pts.any { it.second > l * 0.85 } }
        var lo = values.min(); var hi = values.max()
        if (hi - lo < 1) { lo -= 1; hi += 1 }
        val pad = (hi - lo) * 0.1; lo -= pad; hi += pad
        Canvas(Modifier.fillMaxSize().padding(8.dp)) {
            fun x(t: Long) = ((t - from).toFloat() / (to - from)) * size.width
            fun y(v: Double) = size.height - ((v - lo) / (hi - lo)).toFloat() * size.height
            listOfNotNull(m.warn?.let { it to Palette.watch }, m.danger?.let { it to Palette.stop }).forEach { (lvl, c) ->
                if (lvl in lo..hi) drawLine(c.copy(alpha = 0.6f), Offset(0f, y(lvl)), Offset(size.width, y(lvl)), 2f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f)))
            }
            val path = Path()
            pts.forEachIndexed { i, (t, v) -> if (i == 0) path.moveTo(x(t), y(v)) else path.lineTo(x(t), y(v)) }
            drawPath(path, Palette.gold, style = Stroke(width = 4f))
        }
    }
}

/* ---------------- Cards used on the Faults and Dashboard pages ---------------- */

/** "Freeze frame": what the car was doing when the fault code was stored. */
@Composable
fun FreezeFrameCard(f: FreezeFrame) {
    val d = f.data
    fun v(x: Double?, u: String, p: String = "%.0f") = x?.let { p.format(it) + u } ?: "--"
    Card(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(tr("📸 The moment ${f.code} happened", "📸 لحظة ما صار العطل ${f.code}"), color = Palette.gold, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(tr("The car saved these readings when it stored the code. Useful for the workshop.",
                    "السيارة حفظت هالقراءات وقت ما سجّلت العطل. تفيد الكراج وايد."), color = Palette.dim, fontSize = 12.sp)
            Grid2({ Stat(tr("Speed", "السرعة"), v(d.speed, tr(" km/h", " كم/س")), it) }, { Stat(tr("RPM", "الدوران"), v(d.rpm, ""), it) })
            Grid2({ Stat(tr("Engine temp", "حرارة المكينة"), v(d.coolant, "°"), it) }, { Stat(tr("Engine load", "حمل المكينة"), v(d.load, "%"), it) })
            Grid2(
                { Stat(tr("Fuel mix 1", "خلطة البترول 1"), v(d.ltftB1, "%", "%+.0f"), it) },
                { Stat(tr("Fuel mix 2", "خلطة البترول 2"), v(d.ltftB2, "%", "%+.0f"), it) },
            )
            Grid2({ Stat(tr("Throttle", "دعسة البنزين"), v(d.throttle, "%"), it) }, { Stat(tr("Intake air", "هوا السحب"), v(d.intake, "°"), it) })
        }
    }
}

/** Misfire counters for the 8 cylinders, as bars. */
@Composable
fun MisfireCard(list: List<Misfire>, onRefresh: () -> Unit) {
    val worst = list.maxOfOrNull { maxOf(it.recent ?: 0, it.average ?: 0) } ?: 0
    Card(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(tr("🔥 Misfires per cylinder", "🔥 التقطيع في كل سلندر"), color = Palette.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(
                when {
                    worst == 0 -> tr("No misfires. All 8 cylinders firing clean ✓", "ما في تقطيع. الثمان سلندرات تشتغل زين ✓")
                    else -> tr("Cylinder ${list.maxBy { maxOf(it.recent ?: 0, it.average ?: 0) }.cylinder} has the most misfires. Check its spark plug and coil first.",
                        "سلندر ${list.maxBy { maxOf(it.recent ?: 0, it.average ?: 0) }.cylinder} فيه أكثر تقطيع. شيّك على البوجي والكويل حقه أول.")
                },
                color = if (worst == 0) Palette.ok else Palette.watch, fontSize = 13.sp,
            )
            val scale = maxOf(worst, 10).toFloat()
            list.forEach { m ->
                val n = maxOf(m.recent ?: 0, m.average ?: 0)
                val c = when { n >= 20 -> Palette.stop; n >= 5 -> Palette.watch; else -> Palette.ok }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Cyl ", "سلندر ") + m.cylinder, color = Palette.dim, fontSize = 13.sp, modifier = Modifier.width(72.dp))
                    Box(Modifier.weight(1f).height(14.dp).background(Palette.track, RoundedCornerShape(7.dp))) {
                        Box(Modifier.fillMaxWidth((n / scale).coerceIn(0.02f, 1f)).height(14.dp).background(c, RoundedCornerShape(7.dp)))
                    }
                    Text(if (m.recent == null && m.average == null) "--" else "$n", color = c, fontSize = 13.sp,
                        modifier = Modifier.width(40.dp).padding(start = 8.dp))
                }
            }
            Text(tr("Bank 1 = odd cylinders (1-3-5-7), bank 2 = even (2-4-6-8). Counts from the car's own misfire test.",
                    "الجهة 1 = السلندرات الفردية (1-3-5-7)، والجهة 2 = الزوجية (2-4-6-8). الأرقام من فحص السيارة نفسها."),
                color = Palette.dim, fontSize = 11.sp)
            TextButton(onClick = onRefresh) { Text(tr("Read again", "اقرا من جديد")) }
        }
    }
}
