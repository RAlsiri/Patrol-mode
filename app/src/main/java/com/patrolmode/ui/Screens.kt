package com.patrolmode.ui

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import com.patrolmode.data.FaultRecord
import com.patrolmode.data.RepairCheck
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.patrolmode.CarViewModel
import com.patrolmode.Conn
import com.patrolmode.data.ClaudeReport
import com.patrolmode.data.Rules
import com.patrolmode.data.DtcLibrary
import com.patrolmode.data.Severity
import com.patrolmode.obd.CustomPid
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt

@Composable
private fun Page(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) { content() }
}

/* ---------------- Connection bar + alerts (shown on top of every page) ---------------- */

@Composable
fun ConnectionBar(vm: CarViewModel, requestBt: (() -> Unit) -> Unit, openSettings: () -> Unit) {
    val conn by vm.conn.collectAsState()
    val lastErr by vm.lastError.collectAsState()
    val (txt, color) = when (val c = conn) {
        Conn.Off -> tr("Not connected", "غير متصل") to Palette.dim
        Conn.Connecting -> tr("Connecting…", "جاري الاتصال…") to Palette.watch
        Conn.Waiting -> (lastErr?.let { it } ?: tr("Waiting for the car to start…", "بانتظار تشغيل السيارة…")) to Palette.gold
        is Conn.On -> (if (c.label == "DEMO") tr("Demo mode", "وضع تجريبي") else tr("Connected to car", "متصل بالسيارة")) to Palette.ok
        is Conn.Failed -> (lastErr ?: (tr("Failed: ", "فشل: ") + c.message)) to Palette.stop
    }
    Row(
        Modifier.fillMaxWidth().background(Palette.card).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("●", color = color, fontSize = 16.sp)
        Spacer(Modifier.width(8.dp))
        Text(txt, color = Palette.text, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 2)
        if (conn is Conn.On || conn is Conn.Connecting || conn is Conn.Waiting) {
            TextButton(onClick = vm::disconnect) { Text(tr("Disconnect", "قطع")) }
        } else {
            TextButton(onClick = { requestBt { vm.connectAdapter() } }) { Text(tr("Connect", "اتصال")) }
            TextButton(onClick = vm::connectDemo) { Text(tr("Demo", "تجربة")) }
        }
        androidx.compose.material3.IconButton(onClick = openSettings) {
            androidx.compose.material3.Icon(Icons.Filled.Settings, contentDescription = tr("Settings", "الإعدادات"), tint = Palette.dim)
        }
    }
}

@Composable
fun AlertBanner(vm: CarViewModel) {
    val alerts by vm.alerts.collectAsState()
    val ar = LocalArabic.current
    alerts.sortedByDescending { it.severity }.take(2).forEach { a ->
        Row(
            Modifier.fillMaxWidth().background(severityColor(a.severity)).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (a.severity == Severity.STOP) "⛔" else "⚠️", fontSize = 20.sp)
            Spacer(Modifier.width(8.dp))
            Text(if (ar) a.ar else a.en, color = if (Palette.light) Color.White else Color.Black, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
    }
}

/* ---------------- Dashboard ---------------- */

@Composable
fun DashboardScreen(vm: CarViewModel, openFaults: () -> Unit = {}) {
    val d by vm.data.collectAsState()
    val faults by vm.faults.collectAsState()
    val conn by vm.conn.collectAsState()
    val gpsSpeed by vm.gpsSpeed.collectAsState()
    // Car connected: speed from the car. Otherwise: speed from the phone's GPS.
    val speed = if (conn is Conn.On) d?.speed else gpsSpeed
    Page {
        CarPhotoHeader(vm)
        HealthCard(vm, openFaults)
        Grid2(
            { ArcGauge(if (conn is Conn.On || speed == null) tr("Speed", "السرعة") else tr("Speed (GPS)", "السرعة (GPS)"), speed, tr("km/h", "كم/س"), 0.0, 220.0, it, warn = vm.settings.speedLimit.toDouble()) },
            { ArcGauge(tr("RPM", "الدوران"), d?.rpm, "rpm", 0.0, 6500.0, it, warn = 5500.0, danger = 6200.0) },
        )
        // Connected: show only what this car actually gives (the GCC Patrol hides most standard readings).
        // The rest is listed below as "still being found" instead of empty boxes.
        val hide = conn is Conn.On
        val missing = mutableListOf<String>()
        // All meters stay on screen (as the owner prefers); the ones without data yet are listed below.
        fun <T> has(v: T?, name: String): Boolean { if (hide && v == null) missing += name; return true }
        val gauges = buildList<@Composable (Modifier) -> Unit> {
            if (has(d?.coolant, tr("engine temp", "حرارة المحرك"))) add { ArcGauge(tr("Engine temp", "حرارة المحرك"), d?.coolant, "°C", 40.0, 130.0, it, warn = 103.0, danger = 110.0) }
            if (has(d?.atf, tr("gearbox temp", "حرارة الجير"))) add { ArcGauge(tr("Gearbox temp", "حرارة الجير"), d?.atf, "°C", 40.0, 140.0, it, warn = 105.0, danger = 120.0) }
        }
        val stats = buildList<@Composable (Modifier) -> Unit> {
            if (has(d?.voltage, tr("battery", "البطارية"))) add { Stat(tr("Battery", "البطارية"), d?.voltage?.let { "%.1f V".format(it) } ?: "--", it) }
            if (has(d?.fuelLevel, tr("fuel level", "البترول"))) add { Stat(tr("Fuel", "البترول"), d?.fuelLevel?.let { "${it.roundToInt()}%" } ?: "--", it) }
            if (has(d?.oil, tr("oil temp", "حرارة الزيت"))) add { Stat(tr("Oil temp", "حرارة الزيت"), d?.oil?.let { "${it.roundToInt()}°C" } ?: "--", it) }
            if (has(d?.ambient, tr("outside temp", "حرارة الجو"))) add { Stat(tr("Outside", "حرارة الجو"), d?.ambient?.let { "${it.roundToInt()}°C" } ?: "--", it) }
            if (has(d?.load, tr("engine load", "حمل المحرك"))) add { Stat(tr("Engine load", "حمل المحرك"), d?.load?.let { "${it.roundToInt()}%" } ?: "--", it) }
            if (has(d?.fuelLph, tr("fuel use", "الاستهلاك"))) add { Stat(tr("Fuel use now", "الاستهلاك الحين"), d?.fuelLph?.let { "%.1f L/h".format(it) } ?: "--", it) }
        }
        val health = buildList<@Composable (Modifier) -> Unit> {
            if (has(d?.ltftB1 ?: d?.stftB1, tr("fuel mix", "خلطة البترول"))) {
                add { Stat(tr("Fuel mix – bank 1", "خلطة البترول – الجهة 1"), trim(d?.stftB1, d?.ltftB1), it, trimColor(d?.ltftB1)) }
                add { Stat(tr("Fuel mix – bank 2", "خلطة البترول – الجهة 2"), trim(d?.stftB2, d?.ltftB2), it, trimColor(d?.ltftB2)) }
            }
            if (has(d?.timing, tr("ignition timing", "توقيت الإشعال"))) add { Stat(tr("Ignition timing", "توقيت الإشعال"), d?.timing?.let { "%.0f°".format(it) } ?: "--", it) }
            if (has(d?.intake, tr("intake air", "هواء السحب"))) add { Stat(tr("Intake air", "هواء السحب"), d?.intake?.let { "${it.roundToInt()}°C" } ?: "--", it) }
        }
        @Composable fun grid(items: List<@Composable (Modifier) -> Unit>) = items.chunked(2).forEach { row ->
            Grid2(row[0], row.getOrNull(1) ?: { m -> Spacer(m) })
        }
        grid(gauges)
        grid(stats)
        SectionTitle(tr("V8 health", "صحة المحرك V8"))
        grid(health)
        if (health.isNotEmpty()) FuelTrimHelp()
        val misfires by vm.misfires.collectAsState()
        misfires?.let { MisfireCard(it, vm::refreshMisfires) }
        val count = faults.all.size
        Stat(
            tr("Fault codes", "أكواد الأعطال"),
            if (count == 0) tr("None ✓", "ماشي ✓") else tr("$count found – open Faults tab", "$count – افتح صفحة الأعطال"),
            color = if (count == 0) Palette.ok else Palette.watch,
        )
        if (missing.isNotEmpty()) {
            Text(
                tr("Showing -- until we find Nissan's own reading for: ",
                    "تبين -- لين نحصّل قراءة نيسان الخاصة فيها: ") + missing.joinToString("، "),
                color = Palette.dim, fontSize = 12.sp,
            )
        }
    }
}

private fun trim(s: Double?, l: Double?) =
    if (s == null && l == null) "--" else "S %+.0f%% / L %+.0f%%".format(s ?: 0.0, l ?: 0.0)

private fun trimColor(l: Double?) = when {
    l == null -> Palette.text
    abs(l) > 15 -> Palette.stop
    abs(l) > 10 -> Palette.watch
    else -> Palette.ok
}

/* ---------------- Faults ---------------- */

@Composable
fun FaultsScreen(vm: CarViewModel) {
    val faults by vm.faults.collectAsState()
    val d by vm.data.collectAsState()
    val odo by vm.odometer.collectAsState()
    val ar = LocalArabic.current
    val ctx = LocalContext.current
    var confirmClear by remember { mutableStateOf(false) }
    var confirmFixed by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }

    Page {
        SectionTitle(tr("Fault codes", "أكواد الأعطال"))
        Text(
            tr("Checked automatically every 30 seconds.", "التطبيق يفحص بروحه كل 30 ثانية."),
            color = Palette.dim, fontSize = 13.sp,
        )
        when (d?.milOn) {
            true -> Text(tr("Check-engine light: ON", "ليت المكينة: شغّال"), color = Palette.watch, fontWeight = FontWeight.Bold)
            false -> Text(tr("Check-engine light: off", "ليت المكينة: مب شغّال"), color = Palette.ok)
            null -> {}
        }
        if (faults.all.isEmpty()) {
            Card(Modifier.fillMaxWidth()) {
                Text(tr("No fault codes. ✓", "ماشي أعطال. ✓"), color = Palette.ok, fontSize = 18.sp)
            }
        }
        fun kind(code: String) = when (code) {
            in faults.stored -> if (ar) "مؤكد" else "Confirmed"
            in faults.pending -> if (ar) "قيد المراقبة" else "Pending"
            else -> if (ar) "دائم" else "Permanent"
        }
        faults.all.forEach { code ->
            val info = DtcLibrary.lookup(code)
            Card(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(code, color = Palette.gold, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(10.dp))
                        Text(kind(code), color = Palette.dim, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        SeverityBadge(info.severity)
                    }
                    Text(if (ar) info.ar else info.en, color = Palette.text, fontSize = 16.sp)
                    FixGuide(code, info, startOpen = faults.all.size <= 2)
                }
            }
        }
        val freeze by vm.freeze.collectAsState()
        freeze?.let { FreezeFrameCard(it) }
        Button(
            onClick = { ClaudeReport.send(ctx, ClaudeReport.build(faults, d, odo, ar)) },
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) { Text(tr("🤖  Ask Claude for a deeper diagnosis (optional)", "🤖  اسأل Claude لتشخيص أعمق (اختياري)"), fontSize = 16.sp) }
        Text(
            tr("Opens your Claude app with a full report (no chassis number is sent). The report is also copied, so you can paste it if needed.",
                "يفتح تطبيق Claude ويّا تقرير كامل (بدون رقم الشاصي). التقرير ينسخ بعد، لو تبا تلصقه."),
            color = Palette.dim, fontSize = 12.sp,
        )
        OutlinedButton(onClick = vm::refreshFaults, modifier = Modifier.fillMaxWidth()) { Text(tr("Scan now", "افحص الحين")) }

        val repair by vm.repair.collectAsState()
        repair?.let { RepairCard(it, vm) }

        if (faults.all.isNotEmpty()) {
            Button(
                onClick = { confirmFixed = true },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Palette.ok),
            ) { Text(tr("🔧  Fixed it? Re-scan and confirm", "🔧  صلّحت العطل؟ افحص وتأكد"), fontSize = 16.sp) }
            TextButton(onClick = { confirmClear = true }, modifier = Modifier.fillMaxWidth()) {
                Text(tr("Only clear codes (no repair check)", "مسح الأكواد بس (بدون تأكيد تصليح)"), color = Palette.dim)
            }
        }
        msg?.let { Text(it, color = Palette.dim) }

        FaultHistory(vm)
    }

    if (confirmFixed) {
        AlertDialog(
            onDismissRequest = { confirmFixed = false },
            title = { Text(tr("Confirm the repair", "تأكيد التصليح")) },
            text = {
                Text(tr("The app will clear the codes, then keep re-scanning while you drive. The car re-runs its self-tests during normal driving (city and highway, about 1–2 days). " +
                        "If a code comes back you will hear a warning; when all self-tests pass the repair is confirmed.\n\nDo this with the ignition ON.",
                    "التطبيق بيمسح الأكواد، وبعدين بيفحص مرة ثانية وانت تسوق. السيارة تعيد فحوصاتها الذاتية مع السواقة العادية (داخل المدينة وعلى الشارع، تقريباً يوم أو يومين). " +
                        "لو العطل رجع بتسمع تنبيه، ولو كل الفحوصات خلصت سليمة يتأكد التصليح.\n\nسوّها والسويتش شغّال."))
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmFixed = false
                    vm.startRepairCheck { ok -> msg = if (ok) null else (if (ar) "ما قدرنا نمسح الأكواد" else "Could not clear codes") }
                }) { Text(tr("Start", "ابدأ")) }
            },
            dismissButton = { TextButton(onClick = { confirmFixed = false }) { Text(tr("Cancel", "إلغاء")) } },
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(tr("Clear fault codes?", "مسح أكواد الأعطال؟")) },
            text = {
                Text(tr("This turns off the check-engine light but does NOT fix the problem. Ask Claude first. Do this with the engine off and ignition ON.",
                    "هذا يبنّد ليت المكينة بس ما يصلّح العطل. اسأل Claude أول. سوّها والمكينة مطفّية والسويتش شغّال."))
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    vm.clearFaults { ok -> msg = if (ok) (if (ar) "تم المسح" else "Cleared") else (if (ar) "فشل المسح" else "Clear failed") }
                }) { Text(tr("Clear", "امسح")) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(tr("Cancel", "إلغاء")) } },
        )
    }
}

@Composable
private fun RepairCard(r: RepairCheck, vm: CarViewModel) {
    val ar = LocalArabic.current
    val (title, color) = when (r.result) {
        RepairCheck.Result.CHECKING -> tr("Checking the repair…", "قاعدين نتأكد من التصليح…") to Palette.watch
        RepairCheck.Result.FIXED -> tr("Repair confirmed ✓", "التصليح تأكد ✓") to Palette.ok
        RepairCheck.Result.FAILED -> tr("Fault came back ✗", "العطل رجع ✗") to Palette.stop
    }
    Card(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, color = color, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(tr("Codes: ", "الأكواد: ") + r.codes.joinToString(", "), color = Palette.text, fontSize = 14.sp)
            if (r.result == RepairCheck.Result.CHECKING) {
                val km = r.kmDriven.coerceAtLeast(0.0)
                Text(
                    tr("Driven: %.0f of %.0f km".format(km, RepairCheck.MIN_KM), "مسافة السواقة: %.0f من %.0f كم".format(km, RepairCheck.MIN_KM)),
                    color = Palette.text, fontSize = 14.sp,
                )
                Text(
                    if (r.monitors == null) tr("Self-tests: reading…", "الفحوصات الذاتية: نقرا…")
                    else tr("Self-tests done: ${r.monitorsDone} of ${r.monitorsTotal}", "الفحوصات الذاتية الخالصة: ${r.monitorsDone} من ${r.monitorsTotal}"),
                    color = Palette.text, fontSize = 14.sp,
                )
                r.monitors?.forEach { m ->
                    Text((if (m.complete) "✓ " else "… ") + (if (ar) m.kind.ar else m.kind.en),
                        color = if (m.complete) Palette.ok else Palette.dim, fontSize = 13.sp)
                }
            }
            if (r.result == RepairCheck.Result.FAILED) {
                Text(tr("Came back: ", "رجع: ") + r.cameBack.joinToString(", ") +
                    tr(". Ask Claude with the new readings.", ". اسأل Claude مع القراءات الجديدة."), color = Palette.text, fontSize = 14.sp)
            }
            if (r.result != RepairCheck.Result.CHECKING) {
                TextButton(onClick = vm::dismissRepairCheck) { Text(tr("Close", "إغلاق")) }
            }
        }
    }
}

@Composable
private fun FaultHistory(vm: CarViewModel) {
    val history by vm.history.collectAsState()
    if (history.isEmpty()) return
    val ar = LocalArabic.current
    val fmt = remember { java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.US) }
    var confirm by remember { mutableStateOf(false) }
    SectionTitle(tr("Fault history", "سجل الأعطال"))
    Text(tr("Only faults found in your real car are saved here (never the demo).",
            "هني ينحفظ بس الأعطال اللي طلعت في سيارتك فعلياً (مب التجربة)."), color = Palette.dim, fontSize = 12.sp)
    history.asReversed().take(20).forEach { h ->
        val c = when (h.status) {
            FaultRecord.Status.FIXED -> Palette.ok
            FaultRecord.Status.RETURNED -> Palette.stop
            FaultRecord.Status.VERIFYING -> Palette.watch
            FaultRecord.Status.ACTIVE -> Palette.gold
        }
        Row(Modifier.fillMaxWidth().background(Palette.card, RoundedCornerShape(12.dp)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(h.code, color = Palette.gold, fontWeight = FontWeight.Bold, modifier = Modifier.width(70.dp))
            Column(Modifier.weight(1f)) {
                Text(if (ar) h.status.ar else h.status.en, color = c, fontSize = 14.sp)
                Text(fmt.format(java.util.Date(h.firstSeen)), color = Palette.dim, fontSize = 12.sp)
            }
        }
    }
    TextButton(onClick = { confirm = true }) { Text(tr("Clear history", "امسح السجل"), color = Palette.dim) }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(tr("Clear fault history?", "تبا تمسح سجل الأعطال؟")) },
        text = { Text(tr("This only clears the list in the app. It does not clear codes in the car.",
                "هذا يمسح القائمة في التطبيق بس، ما يمسح الأكواد من السيارة.")) },
        confirmButton = { TextButton(onClick = { vm.clearHistory(); confirm = false }) { Text(tr("Clear", "امسح")) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(tr("Cancel", "إلغاء")) } },
    )
}

/* ---------------- Desert mode ---------------- */

@Composable
fun DesertScreen(vm: CarViewModel, requestLocation: (() -> Unit) -> Unit) {
    val d by vm.data.collectAsState()
    val ctx = LocalContext.current
    var pitch by remember { mutableFloatStateOf(0f) }
    var roll by remember { mutableFloatStateOf(0f) }
    var zeroPitch by remember { mutableFloatStateOf(0f) }
    var zeroRoll by remember { mutableFloatStateOf(0f) }

    DisposableEffect(Unit) {
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sm.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        @Suppress("DEPRECATION")
        val rotation = (ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val (x, y, z) = Triple(e.values[0], e.values[1], e.values[2])
                // "up" is the phone axis pointing to the sky when mounted upright.
                val (up, side) = when (rotation) {
                    Surface.ROTATION_90 -> x to -y
                    Surface.ROTATION_270 -> -x to y
                    else -> y to x
                }
                val p = Math.toDegrees(atan2(z.toDouble(), up.toDouble())).toFloat()
                val r = Math.toDegrees(atan2(side.toDouble(), up.toDouble())).toFloat()
                pitch = pitch * 0.85f + p * 0.15f   // smoothing
                roll = roll * 0.85f + r * 0.15f
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        sensor?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        onDispose { sm.unregisterListener(listener) }
    }

    val p = pitch - zeroPitch
    val r = roll - zeroRoll
    Page {
        SectionTitle(tr("Desert mode", "وضع البر"))
        Grid2(
            { TiltDial(tr("Nose up/down", "الميلان قدّام وورا"), p, it) },
            { TiltDial(tr("Side tilt", "الميلان على الجنب"), r, it) },
        )
        if (abs(r) > 25) {
            Card(Modifier.fillMaxWidth()) {
                Text(tr("⚠️ Side tilt is high. Turn straight down the dune.", "⚠️ السيارة مايلة وايد على الجنب. لا تقطع الطعس بالعرض، نزّل عدل."),
                    color = Palette.stop, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
        OutlinedButton(onClick = { zeroPitch = pitch; zeroRoll = roll }, modifier = Modifier.fillMaxWidth()) {
            Text(tr("Set zero (park on flat ground first)", "صفّر القراءة (وقّف على أرض مستوية أول)"))
        }
        Grid2(
            { ArcGauge(tr("Engine temp", "حرارة المحرك"), d?.coolant, "°C", 40.0, 130.0, it, warn = 103.0, danger = 110.0) },
            { ArcGauge(tr("Gearbox temp", "حرارة الجير"), d?.atf, "°C", 40.0, 140.0, it, warn = 105.0, danger = 120.0) },
        )
        Grid2(
            { Stat(tr("Oil temp", "حرارة الزيت"), d?.oil?.let { "${it.roundToInt()}°C" } ?: "--", it) },
            { Stat(tr("Engine load", "حمل المحرك"), d?.load?.let { "${it.roundToInt()}%" } ?: "--", it) },
        )
        TiresCard(vm, desert = true)
        DesertNavigator(vm, requestLocation)
        SectionTitle(tr("Before the dunes", "قبل لا تطلع البر"))
        listOf(
            "Lower tyre pressure (commonly 15–20 psi for sand) and re-inflate before the road." to "نزّل هوا التواير للرمل (عادةً 15–20 psi)، وعبّيها قبل لا ترد الشارع.",
            "Switch to 4H/4L as needed; turn VDC off only in soft sand." to "حطّها على 4H أو 4L على حسب الرمل، وبنّد الـVDC في الرمل الناعم بس.",
            "Recovery gear: shovel, tow strap, shackles, compressor." to "عدّة السحب: مسحاة، حبل سحب، شناكل، كمبروسر هوا.",
            "Water and fuel for the trip; never go alone." to "خذ ماي وبترول زيادة، ولا تطلع البر بروحك، خلّك ويّا ربعك.",
        ).forEach { (en, ar) -> Text("• " + tr(en, ar), color = Palette.text, fontSize = 14.sp) }
    }
}

@Composable
private fun TiltDial(label: String, deg: Float, modifier: Modifier) {
    val c = when { abs(deg) > 30 -> Palette.stop; abs(deg) > 20 -> Palette.watch; else -> Palette.ok }
    Card(modifier) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Canvas(Modifier.fillMaxWidth().aspectRatio(1.6f).rotate(deg)) {
                val cy = size.height / 2
                drawLine(c, Offset(size.width * 0.1f, cy), Offset(size.width * 0.9f, cy), strokeWidth = 10f)
                drawLine(c, Offset(size.width / 2, cy), Offset(size.width / 2, cy - size.height * 0.25f), strokeWidth = 8f)
            }
            Text("${deg.roundToInt()}°", color = c, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text(label, color = Palette.dim, fontSize = 13.sp)
        }
    }
}

/* ---------------- Trip + service ---------------- */

@Composable
fun TripScreen(vm: CarViewModel) {
    val t by vm.trip.collectAsState()
    val services by vm.services.collectAsState()
    val odo by vm.odometer.collectAsState()
    val price by vm.fuelPrice.collectAsState()
    var odoText by remember(odo) { mutableStateOf(if (odo > 0) odo.toString() else "") }
    val odoAuto by vm.odometerFromCar.collectAsState()
    Page {
        SectionTitle(tr("This trip", "هالرحلة"))
        Grid2(
            { Stat(tr("Distance", "المسافة"), "%.1f km".format(t.km), it) },
            { Stat(tr("Fuel cost", "تكلفة البترول"), "%.2f AED".format(t.litres * price), it, Palette.gold) },
        )
        Grid2(
            { Stat(tr("Fuel used", "البترول المستهلك"), "%.1f L".format(t.litres), it) },
            { Stat(tr("Average", "المعدل"), t.lPer100?.let { "%.1f L/100km".format(it) } ?: "--", it) },
        )
        Grid2(
            { Stat(tr("Max engine temp", "أعلى حرارة محرك"), t.maxCoolant?.let { "${it.roundToInt()}°C" } ?: "--", it) },
            { Stat(tr("Max speed", "أعلى سرعة"), "${t.maxSpeed.roundToInt()} km/h", it) },
        )
        Text(tr("Fuel figures are estimated from the air-flow sensor.", "أرقام البترول تقريبية من حساس الهوا."), color = Palette.dim, fontSize = 12.sp)
        OutlinedButton(onClick = vm::resetTrip, modifier = Modifier.fillMaxWidth()) { Text(tr("Save trip and start a new one", "احفظ الرحلة وابدأ وحدة جديدة")) }
        TripLog(vm)
        FuelPriceSettings(vm)

        SectionTitle(tr("Service tracker", "متابعة الصيانة"))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = odoText, onValueChange = { odoText = it.filter(Char::isDigit) },
                label = { Text(tr("Odometer (km)", "العداد (كم)")) },
                supportingText = {
                    Text(
                        if (odoAuto) tr("Read from the car automatically", "ينقرا من السيارة تلقائياً")
                        else tr("Enter it once from the dashboard; the app then adds the km you drive.", "اكتبه مرة وحدة من طبلون السيارة، وبعدها التطبيق يزيد الكيلوات بروحه."),
                        fontSize = 11.sp,
                    )
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f), singleLine = true,
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = { odoText.toIntOrNull()?.let(vm::setOdometer) }) { Text(tr("Save", "حفظ")) }
        }
        services.forEach { s ->
            val left = s.remainingKm(odo)
            val c = when { s.lastDoneKm == 0 || odo == 0 -> Palette.dim; left < 0 -> Palette.stop; left < 1000 -> Palette.watch; else -> Palette.ok }
            Card(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(tr(s.en, s.ar), color = Palette.text, fontSize = 16.sp)
                        Text(
                            when {
                                odo == 0 -> tr("Enter odometer above", "أدخل العداد فوق")
                                s.lastDoneKm == 0 -> tr("Every ${s.intervalKm} km – tap Done when serviced", "كل ${s.intervalKm} كم – اضغط تم عند الصيانة")
                                left < 0 -> tr("Overdue by ${-left} km", "متأخر ${-left} كم")
                                else -> tr("Due in $left km", "باقي $left كم")
                            },
                            color = c, fontSize = 13.sp,
                        )
                    }
                    TextButton(onClick = { vm.markServiceDone(s) }, enabled = odo > 0) { Text(tr("Done", "تم")) }
                }
            }
        }
        Text(tr("Intervals are suggested for hot, dusty use. Check your Nissan service booklet.",
            "المدد مقترحة للحر والغبار. راجع كتيّب صيانة نيسان."), color = Palette.dim, fontSize = 12.sp)
        DateRemindersCard(vm)
    }
}

/* ---------------- Settings ---------------- */

@SuppressLint("MissingPermission")
@Composable
fun SettingsScreen(vm: CarViewModel, requestBt: (() -> Unit) -> Unit) {
    val ctx = LocalContext.current
    val ar by vm.arabic.collectAsState()
    val s = vm.settings
    var adapterName by remember { mutableStateOf(s.adapterName) }
    var showPicker by remember { mutableStateOf(false) }
    var speed by remember { mutableStateOf(s.speedLimit.toString()) }
    var voice by remember { mutableStateOf(s.voiceAlerts) }
    var autoWatch by remember { mutableStateOf(s.autoWatch) }
    var carBtName by remember { mutableStateOf(s.carBtName) }
    var pickCarBt by remember { mutableStateOf(false) }
    val atf = s.atfPid
    var atfHeader by remember { mutableStateOf(atf.header) }
    var atfCmd by remember { mutableStateOf(atf.command) }
    var atfByte by remember { mutableStateOf(atf.byteIndex.toString()) }
    var atfOffset by remember { mutableStateOf(atf.offset.toString()) }

    val conn by vm.conn.collectAsState()
    val data by vm.data.collectAsState()
    Page {
        SectionTitle(tr("Settings", "الإعدادات"))
        MyCarCard(vm)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("العربية", color = Palette.text, modifier = Modifier.weight(1f), fontSize = 16.sp)
            Switch(checked = ar, onCheckedChange = vm::setArabic)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Voice alerts", "التنبيهات الصوتية"), color = Palette.text, modifier = Modifier.weight(1f), fontSize = 16.sp)
            Switch(checked = voice, onCheckedChange = { voice = it; s.voiceAlerts = it })
        }

        var prayer by remember { mutableStateOf(s.prayerAlerts) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Prayer time voice reminder", "تنبيه صوتي لوقت الصلاة"), color = Palette.text, modifier = Modifier.weight(1f), fontSize = 16.sp)
            Switch(checked = prayer, onCheckedChange = { prayer = it; s.prayerAlerts = it })
        }
        ThemeSettings(vm)
        HomeAndPhotoSettings(vm)

        SectionTitle(tr("OBD adapter", "قطعة OBD"))
        Text(adapterName ?: tr("None chosen", "لم يتم الاختيار"), color = Palette.text)
        Button(onClick = { requestBt { pickCarBt = false; showPicker = true } }, modifier = Modifier.fillMaxWidth()) {
            Text(tr("Choose paired adapter", "اختر القطعة المقترنة"))
        }
        val connLog by vm.labLog.collectAsState()
        val lastErr by vm.lastError.collectAsState()
        lastErr?.let { Text("⚠️ $it", color = Palette.watch, fontSize = 14.sp) }
        OutlinedButton(onClick = {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("Patrol connection log", connLog))
        }, enabled = connLog.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text(tr("Copy connection log", "انسخ سجل الاتصال")) }
        Text(
            tr("First pair the OBDLink MX+ in Android Bluetooth settings (press its button, PIN 1234 if asked), then choose it here.",
                "أول شي اقرن OBDLink MX+ من إعدادات البلوتوث في التيلفون (اضغط زر القطعة، والرمز 1234 لو طلبه)، وبعدين اختارها هني."),
            color = Palette.dim, fontSize = 12.sp,
        )

        SectionTitle(tr("Auto check on every start", "فحص تلقائي كل ما تشغّل"))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Wait for the car and scan by itself", "انتظر السيارة وافحصها بروحك"), color = Palette.text, modifier = Modifier.weight(1f), fontSize = 16.sp)
            Switch(checked = autoWatch, onCheckedChange = { autoWatch = it; s.autoWatch = it })
        }
        Text(
            tr("When the car is off the app waits quietly in the background (small notification). When you start the engine the adapter wakes up, the app connects and runs a full check, then keeps watching while you drive.",
                "لمّا السيارة طافية التطبيق ينتظر في الخلفية (إشعار صغير). أول ما تشغّل المكينة القطعة تصحى، والتطبيق يتصل ويسوي فحص كامل، وبعدين يراقب وانت تسوق."),
            color = Palette.dim, fontSize = 12.sp,
        )
        Text(tr("Car's own Bluetooth (optional): ", "بلوتوث السيارة (اختياري): ") + (carBtName ?: tr("not set", "مب محدد")), color = Palette.text)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { requestBt { pickCarBt = true; showPicker = true } }, modifier = Modifier.weight(1f)) {
                Text(tr("Choose car Bluetooth", "اختر بلوتوث السيارة"))
            }
            if (carBtName != null) OutlinedButton(onClick = { s.carBtAddress = null; s.carBtName = null; carBtName = null }) {
                Text(tr("Remove", "شيل"))
            }
        }
        Text(
            tr("If your phone connects to the Patrol's radio for calls/music, pick it here: the moment the phone joins the car, the app wakes up and starts the check, even if it was closed.",
                "لو تيلفونك يتصل براديو البترول للمكالمات والأغاني، اختاره هني: أول ما التيلفون يتصل بالسيارة، التطبيق يصحى ويبدأ الفحص حتى لو كان مسكّر."),
            color = Palette.dim, fontSize = 12.sp,
        )

        SectionTitle(tr("Driving", "القيادة"))
        OutlinedTextField(speed, { speed = it.filter(Char::isDigit); speed.toIntOrNull()?.let { v -> s.speedLimit = v } },
            label = { Text(tr("Speed alert (km/h, 0 = off)", "تنبيه السرعة (كم/س، 0 = إيقاف)")) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())

        SectionTitle(tr("Gearbox temp (advanced)", "حرارة الجير (متقدم)"))
        Text(
            tr("Nissan does not publish this request. We will find the right values together in the car. Leave the command empty to disable.",
                "نيسان ما تنشر هالأمر. بنحصّل القيم الصح سوا في السيارة. خلّ الأمر فاضي عشان توقفه."),
            color = Palette.dim, fontSize = 12.sp,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(atfHeader, { atfHeader = it.uppercase() }, label = { Text("Header") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(atfCmd, { atfCmd = it.uppercase() }, label = { Text("Command") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(atfByte, { atfByte = it }, label = { Text("Byte #") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(atfOffset, { atfOffset = it }, label = { Text("Offset") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        LabTool(vm)
        OutlinedButton(onClick = {
            s.atfPid = CustomPid(atfHeader.trim(), atfCmd.trim(), atfByte.toIntOrNull() ?: 0, 1.0, atfOffset.toDoubleOrNull() ?: -40.0)
        }, modifier = Modifier.fillMaxWidth()) { Text(tr("Save (reconnect to apply)", "حفظ (أعد الاتصال للتطبيق)")) }

        Spacer(Modifier.height(20.dp))
        Text("Patrol Mode 0.12.4", color = Palette.dim, fontSize = 12.sp)
    }

    if (showPicker) {
        val bm = ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val devices = runCatching { bm.adapter?.bondedDevices?.toList() }.getOrNull().orEmpty()
            // OBD adapters first when choosing the adapter, everything else after (by name).
            .sortedWith(compareBy({ d ->
                val n = (runCatching { d.name }.getOrNull() ?: "").lowercase()
                if (!pickCarBt && (n.contains("obd") || n.contains("elm") || n.contains("vlink") || n.contains("vgate"))) 0 else 1
            }, { d -> (runCatching { d.name }.getOrNull() ?: d.address).lowercase() }))
        AlertDialog(
            onDismissRequest = { showPicker = false },
            title = { Text(tr("Paired devices", "الأجهزة المقترنة")) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                ) {
                    if (devices.isEmpty()) Text(tr("No paired devices. Pair the adapter in Bluetooth settings first.", "ماشي أجهزة مقترنة. اقرن القطعة من إعدادات البلوتوث أول."))
                    devices.forEach { dev ->
                        val name = runCatching { dev.name }.getOrNull() ?: dev.address
                        Text(
                            name + "\n" + dev.address,
                            color = Palette.text,
                            modifier = Modifier.fillMaxWidth()
                                .background(Palette.track, RoundedCornerShape(10.dp))
                                .clickable {
                                    if (pickCarBt) {
                                        s.carBtAddress = dev.address
                                        s.carBtName = name
                                        carBtName = name
                                    } else {
                                        s.adapterAddress = dev.address
                                        s.adapterName = name
                                        adapterName = name
                                    }
                                    showPicker = false
                                }
                                .padding(12.dp),
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showPicker = false }) { Text(tr("Close", "إغلاق")) } },
        )
    }
}

@Composable
private fun FuelPriceSettings(vm: CarViewModel) {
    val s = vm.settings
    val price by vm.fuelPrice.collectAsState()
    val status by vm.fuelStatus.collectAsState()
    var auto by remember { mutableStateOf(s.fuelPriceAuto) }
    var grade by remember { mutableStateOf(s.fuelGrade) }
    var manual by remember { mutableStateOf(s.fuelPrice.toString()) }

    SectionTitle(tr("Petrol price", "سعر البترول"))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        com.patrolmode.data.FuelGrade.entries.forEach { g ->
            val selected = g == grade
            Text(
                tr(g.label, g.ar),
                color = if (selected) Palette.bg else Palette.text,
                fontSize = 14.sp,
                modifier = Modifier.weight(1f)
                    .background(if (selected) Palette.gold else Palette.track, RoundedCornerShape(10.dp))
                    .clickable { grade = g; s.fuelGrade = g; vm.fuelSettingsChanged() }
                    .padding(vertical = 10.dp, horizontal = 6.dp),
            )
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(tr("Official monthly price (auto)", "السعر الرسمي الشهري (تلقائي)"), color = Palette.text, modifier = Modifier.weight(1f), fontSize = 16.sp)
        Switch(checked = auto, onCheckedChange = { auto = it; s.fuelPriceAuto = it; vm.fuelSettingsChanged(); if (it) vm.refreshFuelPrices() })
    }
    if (auto) {
        val fetched = s.fuelPricesFetchedAt
        val date = if (fetched > 0) java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.US).format(java.util.Date(fetched)) else "--"
        Card(Modifier.fillMaxWidth()) {
            Column {
                Text("%.2f ".format(price) + tr("AED / litre", "درهم / لتر"), color = Palette.gold, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text(tr("Updated $date · source: ADNOC (UAE Fuel Price Committee)", "آخر تحديث $date · المصدر: أدنوك (لجنة أسعار الوقود)"), color = Palette.dim, fontSize = 12.sp)
                when (val st = status) {
                    null -> {}
                    "…" -> Text(tr("Updating…", "جاري التحديث…"), color = Palette.dim, fontSize = 12.sp)
                    else -> Text(tr("Could not update ($st). Using last saved price.", "ما قدرنا نحدّث ($st). نستخدم آخر سعر محفوظ."), color = Palette.watch, fontSize = 12.sp)
                }
            }
        }
        OutlinedButton(onClick = vm::refreshFuelPrices, modifier = Modifier.fillMaxWidth()) { Text(tr("Update now", "حدّث الحين")) }
    } else {
        OutlinedTextField(manual, { manual = it; it.toFloatOrNull()?.let { v -> s.fuelPrice = v; vm.fuelSettingsChanged() } },
            label = { Text(tr("Fuel price (AED per litre)", "سعر البترول (درهم للتر)")) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
    }
    Text(tr("Check the label inside your fuel cap for the right grade.", "شوف الملصق داخل غطا التانكي عشان تعرف النوع المناسب."), color = Palette.dim, fontSize = 12.sp)
}

@Composable
private fun FuelTrimHelp() {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = !open }) { Text(tr("ⓘ What is fuel mix (fuel trim)?", "ⓘ شو يعني خلطة البترول؟")) }
    if (open) Card(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(tr(
                "The V8 has two sides (banks) of 4 cylinders each. The engine computer keeps adjusting how much petrol it sprays on each side so the air/petrol mix stays right.",
                "مكينة الـV8 فيها جهتين، كل جهة فيها 4 سلندرات. كمبيوتر المكينة يزيد وينقّص البترول في كل جهة عشان تظل خلطة الهوا والبترول مضبوطة."),
                color = Palette.text, fontSize = 14.sp)
            Text(tr("S = short term (right now), L = long term (what it learned over days).", "S = قصير (الحين)، L = طويل (اللي تعلّمه الكمبيوتر على أيام)."),
                color = Palette.text, fontSize = 14.sp)
            Text(tr("🟢 Between −10% and +10%: normal.", "🟢 بين −10% و +10%: طبيعي."), color = Palette.ok, fontSize = 14.sp)
            Text(tr("🟡 Above +10%: the computer is ADDING petrol – usually an air leak, dirty air-flow sensor or weak fuel pump.",
                "🟡 فوق +10%: الكمبيوتر قاعد يزيد بترول – غالباً تهريب هوا، حساس الهوا وسخ، أو طرمبة البترول ضعيفة."), color = Palette.watch, fontSize = 14.sp)
            Text(tr("🟡 Below −10%: it is REMOVING petrol – usually a leaking injector or a sensor reading wrong.",
                "🟡 تحت −10%: الكمبيوتر قاعد ينقّص بترول – غالباً بخاخ يهرّب أو حساس يقرا غلط."), color = Palette.watch, fontSize = 14.sp)
            Text(tr("If only one side is off, the problem is on that side of the engine.", "لو جهة وحدة بس فيها فرق، المشكلة في هذيك الجهة من المكينة."),
                color = Palette.dim, fontSize = 13.sp)
        }
    }
}

@Composable
private fun TripLog(vm: CarViewModel) {
    val trips by vm.savedTrips.collectAsState()
    if (trips.isEmpty()) return
    val fmt = remember { java.text.SimpleDateFormat("d MMM, h:mm a", java.util.Locale.US) }
    SectionTitle(tr("Saved trips", "الرحلات المحفوظة"))
    trips.asReversed().take(10).forEach { t ->
        Row(Modifier.fillMaxWidth().background(Palette.card, RoundedCornerShape(12.dp)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(fmt.format(java.util.Date(t.start)), color = Palette.text, fontSize = 14.sp)
                Text("%.1f km · %.1f L".format(t.km, t.litres) + (if (t.km > 1) " · %.1f L/100km".format(t.litres / t.km * 100) else ""),
                    color = Palette.dim, fontSize = 12.sp)
            }
            Text("%.2f AED".format(t.costAed), color = Palette.gold, fontWeight = FontWeight.Bold)
        }
    }
    val month = java.util.Calendar.getInstance().get(java.util.Calendar.MONTH)
    val thisMonth = trips.filter { java.util.Calendar.getInstance().apply { timeInMillis = it.start }.get(java.util.Calendar.MONTH) == month }
    if (thisMonth.isNotEmpty()) {
        Stat(tr("Fuel this month (saved trips)", "البترول هالشهر (الرحلات المحفوظة)"),
            "%.0f AED · %.0f km".format(thisMonth.sumOf { it.costAed }, thisMonth.sumOf { it.km }), color = Palette.gold)
    }
}

/** In-car tool to find the gearbox temperature request together. */
@Composable
private fun LabTool(vm: CarViewModel) {
    val ctx = LocalContext.current
    val log by vm.labLog.collectAsState()
    var open by remember { mutableStateOf(false) }
    var header by remember { mutableStateOf("7E1") }
    var cmd by remember { mutableStateOf("") }
    TextButton(onClick = { open = !open }) { Text(tr("🧪 Lab: find gearbox temp and tyre pressure", "🧪 المختبر: نحصّل حرارة الجير وهوا التواير")) }
    if (!open) return
    Card(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("1) Engine cold: tap Scan.  2) Drive 20 minutes, tap Scan again.  3) Tap Copy and send the result to Claude.",
                "1) والمكينة باردة: اضغط افحص.  2) سوق 20 دقيقة واضغط افحص مرة ثانية.  3) اضغط نسخ وارسل النتيجة لـClaude."),
                color = Palette.text, fontSize = 13.sp)
            Button(onClick = vm::labScanEngine, modifier = Modifier.fillMaxWidth()) { Text(tr("Scan engine (Nissan data)", "افحص المكينة (بيانات نيسان)"), maxLines = 1) }
            Button(onClick = vm::labWatchEngine, modifier = Modifier.fillMaxWidth()) { Text(tr("Watch engine (2 min)", "راقب المكينة (دقيقتين)"), maxLines = 1) }
            Button(onClick = vm::labListen, modifier = Modifier.fillMaxWidth()) { Text(tr("Listen to car network (12 s)", "اسمع شبكة السيارة (١٢ ثانية)"), maxLines = 1) }
            // Two buttons per row: four in one row squeezed the Arabic into one letter per line.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = vm::labScanTransmission, modifier = Modifier.weight(1f)) { Text(tr("Scan gearbox", "افحص الجير"), maxLines = 1) }
                Button(onClick = vm::labScanTires, modifier = Modifier.weight(1f)) { Text(tr("Scan tyres", "افحص التواير"), maxLines = 1) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("Patrol lab", log))
                }, modifier = Modifier.weight(1f)) { Text(tr("Copy", "نسخ"), maxLines = 1) }
                OutlinedButton(onClick = vm::labClear, modifier = Modifier.weight(1f)) { Text(tr("Clear", "امسح"), maxLines = 1) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(header, { header = it.uppercase() }, label = { Text("Header") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(cmd, { cmd = it.uppercase() }, label = { Text("Command") }, singleLine = true, modifier = Modifier.weight(1.4f))
                TextButton(onClick = { if (cmd.isNotBlank()) vm.labSend(header.trim(), cmd.trim()) }) { Text(tr("Send", "ارسل")) }
            }
            Text(log.ifBlank { "—" }, color = Palette.dim, fontSize = 11.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
        }
    }
}

/** Offline "what / how serious / how to fix / cost / where / when" for one code. */
@Composable
private fun FixGuide(code: String, info: com.patrolmode.data.DtcInfo, startOpen: Boolean) {
    val ar = LocalArabic.current
    var open by remember(code) { mutableStateOf(startOpen) }
    val fam = com.patrolmode.data.DtcLibrary.family(code)
    val g = com.patrolmode.data.DtcGuide.forCode(code)
    TextButton(onClick = { open = !open }) {
        Text(if (open) tr("▲ Hide repair guide", "▲ سكّر دليل التصليح") else tr("▼ How to fix it", "▼ كيف أصلّحها؟"), fontWeight = FontWeight.Bold)
    }
    if (!open) return
    @Composable fun head(t: String) = Text(t, color = Palette.gold, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    @Composable fun line(t: String, c: Color = Palette.text) = Text(t, color = c, fontSize = 14.sp)

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        head(tr("🚗 Can I drive?", "🚗 أقدر أسوق؟"))
        line(if (ar) g.driveAr else g.driveEn, severityColor(info.severity))

        head(tr("🔍 Likely causes (most likely first)", "🔍 الأسباب المحتملة (الأرجح أول)"))
        (if (ar) g.causesAr else g.causesEn).forEachIndexed { i, c -> line("${i + 1}. $c") }

        head(tr("🔧 What to do", "🔧 شو تسوي"))
        (if (ar) g.doAr else g.doEn).forEach { line("• $it") }

        head(tr("🏪 Where", "🏪 وين تروح"))
        line(if (ar) g.workshop.ar else g.workshop.en)

        head(tr("📅 When", "📅 متى"))
        line(if (ar) com.patrolmode.data.DtcGuide.whenAr(info.severity, fam) else com.patrolmode.data.DtcGuide.whenEn(info.severity, fam))

        if (g.costMax > 0) {
            head(tr("💰 Rough cost", "💰 التكلفة التقريبية"))
            line(tr("AED %,d – %,d".format(g.costMin, g.costMax), "%,d – %,d درهم".format(g.costMin, g.costMax)))
            line(tr("Rough range, from a simple fix at a workshop to the dealer. Always get a quote.",
                "تقدير تقريبي، من أبسط تصليح في الكراج لين الوكالة. خذ تسعيرة قبل لا تصلّح."), Palette.dim)
        }
    }
}

/** Tyre pressures (top view of the car) with PSI / bar, door-sticker targets and sand mode. */
@Composable
fun TiresCard(vm: CarViewModel, desert: Boolean = false) {
    val d by vm.data.collectAsState()
    val s = vm.settings
    var bar by remember { mutableStateOf(s.tireUnitBar) }
    var sand by remember { mutableStateOf(s.sandMode) }
    var editing by remember { mutableStateOf(false) }
    var front by remember { mutableStateOf(if (s.tireFront > 0) s.tireFront.toInt().toString() else "") }
    var rear by remember { mutableStateOf(if (s.tireRear > 0) s.tireRear.toInt().toString() else "") }
    val t = d?.tires

    fun target(i: Int) = ((if (i < 2) s.tireFront else s.tireRear).toDouble().takeIf { it > 0 } ?: 35.0)
    fun color(i: Int, p: Double?) = when {
        p == null -> Palette.dim
        sand -> Palette.gold
        p < target(i) * 0.75 -> Palette.stop
        p < target(i) - 4 || p > target(i) + 8 -> Palette.watch
        else -> Palette.ok
    }
    fun text(p: Double?) = p?.let { if (bar) "%.1f".format(it * 0.0689476) else "${it.toInt()}" } ?: "--"

    SectionTitle(tr("Tyre pressure", "هوا التواير"))
    Card(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Unit", "الوحدة"), color = Palette.dim, fontSize = 13.sp, modifier = Modifier.weight(1f))
                listOf(false to "PSI", true to "bar").forEach { (isBar, label) ->
                    Text(label, color = if (bar == isBar) Palette.bg else Palette.text, fontSize = 14.sp,
                        modifier = Modifier.padding(start = 6.dp)
                            .background(if (bar == isBar) Palette.gold else Palette.track, RoundedCornerShape(8.dp))
                            .clickable { bar = isBar; s.tireUnitBar = isBar }
                            .padding(horizontal = 14.dp, vertical = 6.dp))
                }
            }
            // Top view: front at the top.
            Text(tr("▲ Front", "▲ قدّام"), color = Palette.dim, fontSize = 12.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
            for (row in 0..1) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    for (side in 0..1) {
                        val i = row * 2 + side
                        val p = t?.getOrNull(i)
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)
                            .background(color(i, p).copy(alpha = 0.15f), RoundedCornerShape(12.dp)).padding(10.dp)) {
                            Text(text(p), color = color(i, p), fontSize = 28.sp, fontWeight = FontWeight.Bold)
                            Text(if (bar) "bar" else "PSI", color = Palette.dim, fontSize = 12.sp)
                        }
                        if (side == 0) Spacer(Modifier.width(10.dp))
                    }
                }
            }
            Text(tr("Size ", "المقاس ") + com.patrolmode.data.CarProfile.TIRE_SIZE, color = Palette.dim, fontSize = 12.sp)
            if (t == null) {
                Text(tr("Waiting for tyre sensor data. If your Patrol has tyre sensors (TPMS), we will find them in the car with the Lab.",
                    "ننتظر بيانات حساسات التواير. لو الباترول فيه حساسات تواير (TPMS)، بنحصّلها في السيارة بالمختبر."),
                    color = Palette.dim, fontSize = 12.sp)
            }
            val f = s.tireFront; val r = s.tireRear
            Text(
                if (f > 0 && r > 0) tr("Recommended: front ${Rules.psiText(f.toDouble(), bar)}, rear ${Rules.psiText(r.toDouble(), bar)}",
                    "المفروض: قدّام ${Rules.psiText(f.toDouble(), bar)}، ورا ${Rules.psiText(r.toDouble(), bar)}")
                else tr("Set the recommended pressure from the sticker on the driver's door frame.", "حط الهوا المطلوب من الملصق اللي على باب السايق."),
                color = Palette.text, fontSize = 13.sp,
            )
            TextButton(onClick = { editing = !editing }) { Text(tr("Set recommended pressure", "حط الهوا المطلوب")) }
            if (editing) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(front, { front = it.filter(Char::isDigit) }, label = { Text(tr("Front PSI", "قدّام PSI")) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                    OutlinedTextField(rear, { rear = it.filter(Char::isDigit) }, label = { Text(tr("Rear PSI", "ورا PSI")) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        front.toFloatOrNull()?.let { s.tireFront = it }; rear.toFloatOrNull()?.let { s.tireRear = it }; editing = false
                    }) { Text(tr("Save", "حفظ")) }
                }
            }
            if (desert || sand) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(tr("Sand mode (tyres lowered)", "وضع الرمل (الهوا منزّل)"), color = Palette.text, fontSize = 15.sp)
                        Text(tr("No low-pressure warnings; warns if your speed goes over 80 km/h", "ما ينبّهك على نقص الهوا، بس ينبّهك لو سرعتك زادت عن 80 كم/س"), color = Palette.dim, fontSize = 12.sp)
                    }
                    Switch(checked = sand, onCheckedChange = { sand = it; s.sandMode = it })
                }
                if (sand) Text(tr("Remember to turn this off after you re-inflate.", "لا تنسى تبنّد هالوضع بعد ما تعبّي التواير."), color = Palette.watch, fontSize = 12.sp)
            }
        }
    }
}


/** The car's details from its door-frame labels, plus the chassis number kept on this phone only. */
@Composable
private fun MyCarCard(vm: CarViewModel) {
    val s = vm.settings
    val c = com.patrolmode.data.CarProfile
    var vin by remember { mutableStateOf(s.vin) }
    Card(Modifier.fillMaxWidth()) { Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(tr("My car", "سيارتي"), color = Palette.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        @Composable fun line(k: String, v: String) = Row(Modifier.fillMaxWidth()) {
            Text(k, color = Palette.dim, fontSize = 14.sp, modifier = Modifier.weight(0.4f))
            Text(v, color = Palette.text, fontSize = 14.sp, modifier = Modifier.weight(0.6f))
        }
        line(tr("Model", "الموديل"), tr(c.MODEL_EN, c.MODEL_AR))
        line(tr("Built", "سنة وشهر الإنتاج"), c.BUILT + " – " + tr(c.COUNTRY_EN, c.COUNTRY_AR))
        line(tr("Type", "الصنف"), tr(c.TYPE_EN, c.TYPE_AR))
        line(tr("Engine", "المكينة"), c.ENGINE)
        line(tr("Gearbox", "الجير"), tr(c.GEARBOX_EN, c.GEARBOX_AR))
        line(tr("Tyres", "التواير"), c.TIRE_SIZE)
        line(tr("Tyre pressure", "هوا التواير"), tr("front & rear ", "قدّام وورا ") + "${c.TIRE_PSI.toInt()} psi (${c.TIRE_KG_CM2} kg/cm²)")
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            vin, { v -> vin = v.uppercase().filter { it.isLetterOrDigit() }.take(17); s.vin = vin },
            label = { Text(tr("Chassis number (VIN)", "رقم الشاصي (VIN)")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        Text(tr("Stays on this phone only. Never sent to Claude or anyone.", "يبقى في تيلفونك بس، وما ينرسل لClaude ولا لأي أحد."),
            color = Palette.dim, fontSize = 12.sp)
    } }
}
