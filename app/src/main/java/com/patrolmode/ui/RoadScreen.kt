package com.patrolmode.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.patrolmode.CarViewModel
import com.patrolmode.data.Navigator
import com.patrolmode.data.Place
import com.patrolmode.data.Prayer
import com.patrolmode.data.PrayerName
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RoadScreen(vm: CarViewModel, requestLocation: (() -> Unit) -> Unit) {
    LaunchedEffect(Unit) { requestLocation { vm.startLocation() } }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        if (homeModeEnabled(ctx)) OutlinedButton(onClick = { openPhoneHome(ctx) }, modifier = Modifier.fillMaxWidth()) {
            Text(tr("📱 Phone apps (normal home screen)", "📱 تطبيقات التيلفون (الشاشة العادية)"))
        }
        PrayerCard(vm)
        MapsCard(vm)
        ParkingCard(vm)
        NearbyCard()
        CamerasCard(vm)
        MusicCard()
    }
}

/* ---------------- Prayer times ---------------- */

@Composable
private fun PrayerCard(vm: CarViewModel) {
    val ar = LocalArabic.current
    val loc by vm.locationTracker.location.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(15_000) } }

    SectionTitle(tr("Prayer times", "أوقات الصلاة"))
    val c = loc?.let { it.latitude to it.longitude } ?: vm.coords()
    if (c == null) {
        Card(Modifier.fillMaxWidth()) {
            Text(tr("Waiting for GPS… allow location and go near a window.", "ننتظر الـGPS… اسمح بالموقع وقرّب من الدريشة."), color = Palette.dim)
        }
        return
    }
    val day = remember(c.first.toInt(), c.second.toInt(), now / 3_600_000) { Prayer.forDay(c.first, c.second) }
    val next = remember(c, now) { Prayer.next(c.first, c.second, Date(now)) }
    val fmt = remember { SimpleDateFormat("h:mm a", Locale.US) }
    val mins = ((next.second.time - now) / 60_000).coerceAtLeast(0)

    Card(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(Prayer.hijri(ar), color = Palette.dim, fontSize = 13.sp)
            Text(tr("Next: ", "الصلاة الجاية: ") + (if (ar) next.first.ar else next.first.en),
                color = Palette.gold, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(fmt.format(next.second) + "  ·  " +
                tr("in ${mins / 60}h ${mins % 60}m", "باقي ${mins / 60} ساعة و ${mins % 60} دقيقة"),
                color = Palette.text, fontSize = 16.sp)
            Spacer(Modifier.height(6.dp))
            day.times.forEach { (name, time) ->
                val isNext = name == next.first && time == next.second
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text(if (ar) name.ar else name.en, color = if (isNext) Palette.gold else if (name == PrayerName.SUNRISE) Palette.dim else Palette.text,
                        fontSize = 16.sp, modifier = Modifier.weight(1f), fontWeight = if (isNext) FontWeight.Bold else FontWeight.Normal)
                    Text(fmt.format(time), color = if (isNext) Palette.gold else Palette.text, fontSize = 16.sp)
                }
            }
            Text(
                tr("UAE method (18.2°), from your phone's GPS, works offline.", "طريقة الإمارات (18.2°)، من GPS التيلفون، تشتغل بدون نت."),
                color = Palette.dim, fontSize = 12.sp,
            )
        }
    }
}

/* ---------------- Maps ---------------- */

@Composable
private fun MapsCard(vm: CarViewModel) {
    val ctx = LocalContext.current
    val places by vm.places.collectAsState()
    var naming by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var toDelete by remember { mutableStateOf<Place?>(null) }
    var msg by remember { mutableStateOf<String?>(null) }
    val ar = LocalArabic.current

    SectionTitle(tr("Maps", "الخرايط"))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(onClick = { Navigator.googleMaps(ctx, null) }, modifier = Modifier.weight(1f).height(56.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1A73E8), contentColor = Color.White)) {
            Text("Google Maps", fontSize = 16.sp)
        }
        Button(onClick = { Navigator.waze(ctx, null) }, modifier = Modifier.weight(1f).height(56.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF33CCFF), contentColor = Color.Black)) {
            Text("Waze", fontSize = 16.sp)
        }
    }

    SectionTitle(tr("My places", "أماكني"))
    if (places.isEmpty()) {
        Text(tr("Save places like Home, Work, Majlis or your desert camp.", "احفظ أماكن مثل البيت، الدوام، المجلس أو مخيّم البر."), color = Palette.dim, fontSize = 13.sp)
    }
    places.forEach { p ->
        Card(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(p.name, color = Palette.text, fontSize = 16.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = { Navigator.googleMaps(ctx, p) }) { Text("Google") }
                TextButton(onClick = { Navigator.waze(ctx, p) }) { Text("Waze") }
                TextButton(onClick = { toDelete = p }) { Text("✕", color = Palette.dim) }
            }
        }
    }
    OutlinedButton(onClick = { name = ""; naming = true }, modifier = Modifier.fillMaxWidth()) {
        Text(tr("＋ Save where I am now", "＋ احفظ مكاني الحين"))
    }
    msg?.let { Text(it, color = Palette.watch, fontSize = 13.sp) }

    SectionTitle(tr("Offline maps", "الخرايط بدون نت"))
    Card(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(tr("Download the UAE in Google Maps once, and it navigates with no signal:", "نزّل خريطة الإمارات في Google Maps مرة وحدة، وبتشتغل الملاحة بدون شبكة:"),
                color = Palette.text, fontSize = 14.sp)
            listOf(
                "Open Google Maps → tap your profile picture → Offline maps" to "افتح Google Maps ← اضغط صورتك ← الخرائط المحفوظة بلا إنترنت (Offline maps)",
                "Select your own map → zoom out to cover the emirates you use → Download" to "اختر خريطتك (Select your own map) ← صغّر عشان تغطي الإمارات اللي تروحها ← تنزيل",
                "Large areas: download 2–3 maps (e.g. Abu Dhabi, Dubai + north, Al Ain)" to "لو المساحة كبيرة: نزّل 2–3 خرايط (مثلاً أبوظبي، دبي والشمال، العين)",
                "Turn on auto-update over Wi-Fi so they stay fresh" to "فعّل التحديث التلقائي على الواي فاي عشان تظل محدّثة",
            ).forEachIndexed { i, (en, a) -> Text("${i + 1}. " + if (ar) a else en, color = Palette.text, fontSize = 13.sp) }
            Text(tr("Waze needs internet for routes. In the desert, use the back-to-start arrow in Desert mode.",
                "Waze يبا نت للطرق. في البر استخدم سهم الرجوع لنقطة البداية في وضع البر."), color = Palette.dim, fontSize = 12.sp)
            TextButton(onClick = { Navigator.googleMaps(ctx, null) }) { Text(tr("Open Google Maps now", "افتح Google Maps الحين")) }
        }
    }

    if (naming) {
        AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text(tr("Name this place", "سمّ المكان")) },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, placeholder = { Text(tr("Home", "البيت")) }) },
            confirmButton = {
                TextButton(onClick = {
                    naming = false
                    msg = if (vm.saveCurrentPlace(name)) null else (if (ar) "ما شي موقع بعد. انتظر الـGPS." else "No location yet. Wait for GPS.")
                }) { Text(tr("Save", "حفظ")) }
            },
            dismissButton = { TextButton(onClick = { naming = false }) { Text(tr("Cancel", "إلغاء")) } },
        )
    }
    toDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(tr("Delete ${p.name}?", "تحذف ${p.name}؟")) },
            confirmButton = { TextButton(onClick = { vm.deletePlace(p); toDelete = null }) { Text(tr("Delete", "احذف")) } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text(tr("Cancel", "إلغاء")) } },
        )
    }
}

/* ---------------- Back to start (used in Desert mode) ---------------- */

@Composable
fun BackToStartCard(vm: CarViewModel, requestLocation: (() -> Unit) -> Unit) {
    LaunchedEffect(Unit) { requestLocation { vm.startLocation() } }
    val loc by vm.locationTracker.location.collectAsState()
    val start by vm.startPoint.collectAsState()
    var msg by remember { mutableStateOf<String?>(null) }
    val ar = LocalArabic.current

    SectionTitle(tr("Back to start", "الرده للمخيّم"))
    val s = start
    if (s == null) {
        Text(tr("Mark your camp or the road before entering the dunes. An arrow will point you back, no signal needed.",
            "حط علامة عند المخيّم أو الشارع قبل لا تدخل الرمل، والتطبيق بيعطيك سهم يدلّك الدرب للرده بدون شبكة."), color = Palette.dim, fontSize = 13.sp)
        Button(onClick = { msg = if (vm.markStartPoint()) null else (if (ar) "ننتظر الـGPS…" else "Waiting for GPS…") }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text(tr("📍  Mark start point here", "📍  حط علامة هني"), fontSize = 16.sp)
        }
        msg?.let { Text(it, color = Palette.watch, fontSize = 13.sp) }
        return
    }
    val l = loc
    Card(Modifier.fillMaxWidth()) {
        if (l == null) {
            Text(tr("Waiting for GPS…", "ننتظر الـGPS…"), color = Palette.dim)
        } else {
            val res = FloatArray(2)
            android.location.Location.distanceBetween(l.latitude, l.longitude, s.lat, s.lon, res)
            val dist = res[0]
            val bearingTo = (res[1] + 360) % 360
            // Direction relative to where the car is heading (GPS course while moving).
            val moving = l.hasBearing() && l.hasSpeed() && l.speed > 1.5f
            val arrow = if (moving) bearingTo - l.bearing else bearingTo
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Canvas(Modifier.fillMaxWidth(0.5f).aspectRatio(1f).rotate(arrow)) {
                    val w = size.width; val h = size.height
                    val path = Path().apply {
                        moveTo(w / 2, h * 0.08f); lineTo(w * 0.8f, h * 0.75f); lineTo(w / 2, h * 0.6f); lineTo(w * 0.2f, h * 0.75f); close()
                    }
                    drawPath(path, Palette.gold)
                    drawCircle(Palette.track, radius = w * 0.48f, center = Offset(w / 2, h / 2), style = androidx.compose.ui.graphics.drawscope.Stroke(4f))
                }
                Text(if (dist >= 1000) "%.1f km".format(dist / 1000) else "${dist.toInt()} m",
                    color = Palette.text, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (moving) tr("Arrow is relative to your driving direction", "السهم حسب اتجاه سواقتك")
                    else tr("Start driving: the arrow turns with the car. Now it points from north (${bearingTo.toInt()}°).",
                        "حرّك السيارة عشان السهم يلف وياها. الحين يأشر من الشمال (${bearingTo.toInt()}°)."),
                    color = Palette.dim, fontSize = 12.sp,
                )
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onClick = { vm.markStartPoint() }, modifier = Modifier.weight(1f)) { Text(tr("Mark again", "حط علامة جديدة")) }
        OutlinedButton(onClick = vm::clearStartPoint, modifier = Modifier.weight(1f)) { Text(tr("Clear", "امسح")) }
    }
}

/* ---------------- Music ---------------- */

@Composable
private fun MusicCard() {
    val ctx = LocalContext.current
    SectionTitle(tr("Music", "الأغاني والراديو"))
    Text(tr("Controls the app that is playing (Spotify, Anghami, YouTube Music…).", "يتحكم في التطبيق الشغّال (سبوتيفاي، أنغامي، يوتيوب ميوزك…)."),
        color = Palette.dim, fontSize = 12.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf("⏮" to { com.patrolmode.data.Media.previous(ctx) }, "⏯" to { com.patrolmode.data.Media.playPause(ctx) },
            "⏭" to { com.patrolmode.data.Media.next(ctx) }).forEach { (label, action) ->
            Button(onClick = action, modifier = Modifier.weight(1f).height(72.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Palette.card, contentColor = Palette.text)) {
                Text(label, fontSize = 30.sp)
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onClick = { com.patrolmode.data.Media.volumeDown(ctx) }, modifier = Modifier.weight(1f).height(52.dp)) { Text("🔉  −", fontSize = 18.sp) }
        OutlinedButton(onClick = { com.patrolmode.data.Media.volumeUp(ctx) }, modifier = Modifier.weight(1f).height(52.dp)) { Text("🔊  +", fontSize = 18.sp) }
    }
}
