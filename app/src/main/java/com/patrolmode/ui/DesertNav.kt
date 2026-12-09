package com.patrolmode.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.patrolmode.CarViewModel
import com.patrolmode.data.Geo
import com.patrolmode.data.Place
import com.patrolmode.data.TrackPoint
import com.patrolmode.data.TrailGuide
import kotlin.math.cos

private enum class NavMode { CAMP, RETRACE, WAYPOINT, ROUTE }

/**
 * Offline desert navigator using the phone's GPS (satellites, no mobile signal needed):
 * camp arrow, back along your own tracks, saved points, imported GPX routes,
 * plus SMS location and an emergency card.
 */
@Composable
fun DesertNavigator(vm: CarViewModel, requestLocation: (() -> Unit) -> Unit) {
    LaunchedEffect(Unit) { requestLocation { vm.startLocation() } }
    val ctx = LocalContext.current
    val ar = LocalArabic.current
    /** Plain (non-composable) translation for use inside click handlers. */
    fun pick(en: String, a: String) = if (ar) a else en
    val loc by vm.locationTracker.location.collectAsState()
    val start by vm.startPoint.collectAsState()
    val trail by vm.trail.collectAsState()
    val route by vm.route.collectAsState()
    val places by vm.places.collectAsState()
    val recording by vm.recording.collectAsState()
    var mode by rememberSaveable { mutableStateOf(NavMode.CAMP) }
    var wpIndex by rememberSaveable { mutableStateOf(0) }
    var msg by remember { mutableStateOf<String?>(null) }
    var naming by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { msg = vm.importGpx(ctx, uri); if (vm.route.value.isNotEmpty()) mode = NavMode.ROUTE }
    }

    SectionTitle(tr("Desert navigator (no signal needed)", "الملاحة في البر (بدون شبكة)"))
    Text(tr("Uses the phone's GPS from satellites: works with zero bars.", "يستخدم GPS التيلفون من الأقمار الصناعية: يشتغل حتى لو ما في ولا شرطة شبكة."),
        color = Palette.dim, fontSize = 12.sp)

    // GPS status
    val l = loc
    Text(
        when {
            l == null -> tr("📡 Waiting for GPS… (go outside the tent / under open sky)", "📡 ننتظر الـGPS… (خلّك تحت السما المفتوحة)")
            l.hasAccuracy() && l.accuracy > 40 -> tr("📡 GPS weak (±${l.accuracy.toInt()} m)", "📡 الـGPS ضعيف (±${l.accuracy.toInt()} م)")
            else -> tr("📡 GPS good", "📡 الـGPS زين") + (if (l.hasAccuracy()) " (±${l.accuracy.toInt()} ${if (ar) "م" else "m"})" else "")
        },
        color = if (l == null || (l.hasAccuracy() && l.accuracy > 40)) Palette.watch else Palette.ok, fontSize = 13.sp,
    )

    // Where to go
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        NavChip(tr("🏕️ To camp", "🏕️ للمخيّم"), mode == NavMode.CAMP) { mode = NavMode.CAMP }
        NavChip(tr("↩️ Back on my tracks", "↩️ ارجع على دربي"), mode == NavMode.RETRACE) { mode = NavMode.RETRACE }
        NavChip(tr("📍 Saved point", "📍 نقطة محفوظة"), mode == NavMode.WAYPOINT) { mode = NavMode.WAYPOINT }
        NavChip(tr("🗺️ Imported route", "🗺️ مسار مستورد"), mode == NavMode.ROUTE) { mode = NavMode.ROUTE }
    }

    // Work out the target for the chosen mode.
    var target: TrackPoint? = null
    var info: String? = null
    var warn: String? = null
    var arrived = false
    when (mode) {
        NavMode.CAMP -> {
            val s = start
            if (s == null) info = tr("Mark the camp (or the road) before you go into the sand.", "حط علامة عند المخيّم أو الشارع قبل لا تدخل الرمل.")
            else target = TrackPoint(s.lat, s.lon)
        }
        NavMode.RETRACE -> {
            if (trail.size < 2) info = tr("Start recording the trail when you leave the road; then you can come back on the same tracks.",
                "شغّل تسجيل الدرب أول ما تطلع من الشارع، وبعدين تقدر ترجع على نفس الدرب.")
            else if (l != null) TrailGuide.step(trail, l.latitude, l.longitude, forward = false)?.let { st ->
                target = st.target; arrived = st.arrived
                info = tr("Left along your tracks: ", "الباقي على دربك: ") + Geo.distanceText(st.remaining, ar)
                if (st.offTrack > TrailGuide.OFF_TRACK_M) warn = tr("You are ${Geo.distanceText(st.offTrack, false)} off your tracks. The arrow takes you back to them.",
                    "انت بعيد عن دربك ${Geo.distanceText(st.offTrack, true)}. السهم بيرجّعك له.")
            }
        }
        NavMode.WAYPOINT -> {
            if (places.isEmpty()) info = tr("No saved points yet. Save one below.", "ما في نقاط محفوظة. احفظ وحدة من تحت.")
            else {
                val i = wpIndex.coerceIn(0, places.lastIndex)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    places.forEachIndexed { k, p -> NavChip(p.name, k == i) { wpIndex = k } }
                }
                target = TrackPoint(places[i].lat, places[i].lon)
            }
        }
        NavMode.ROUTE -> {
            if (route.size < 2) info = tr("Import a GPX route from a friend or a desert club (button below).", "استورد مسار GPX من ربعك أو من نادي البر (الزر تحت).")
            else if (l != null) TrailGuide.step(route, l.latitude, l.longitude, forward = true)?.let { st ->
                target = st.target; arrived = st.arrived
                info = (vm.routeName?.let { "$it · " } ?: "") + tr("left: ", "الباقي: ") + Geo.distanceText(st.remaining, ar)
                if (st.offTrack > TrailGuide.OFF_TRACK_M) warn = tr("You are ${Geo.distanceText(st.offTrack, false)} off the route.",
                    "انت بعيد عن المسار ${Geo.distanceText(st.offTrack, true)}.")
            }
        }
    }

    Card(Modifier.fillMaxWidth()) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            val t = target
            if (l == null && t != null) Text(tr("Waiting for GPS…", "ننتظر الـGPS…"), color = Palette.dim)
            if (l != null && t != null) {
                val dist = Geo.distance(l.latitude, l.longitude, t.lat, t.lon)
                val brg = Geo.bearing(l.latitude, l.longitude, t.lat, t.lon)
                val moving = l.hasBearing() && l.hasSpeed() && l.speed > 1.5f
                if (arrived || (mode != NavMode.RETRACE && mode != NavMode.ROUTE && dist < TrailGuide.ARRIVED_M)) {
                    Text(tr("✅ You have arrived", "✅ وصلت"), color = Palette.ok, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                } else {
                    NavArrow(if (moving) (brg - l.bearing).toFloat() else brg.toFloat())
                    Text(Geo.distanceText(dist, ar), color = Palette.text, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    Text(if (moving) tr("Arrow turns with your driving direction", "السهم حسب اتجاه سواقتك")
                        else tr("Start driving and the arrow turns with the car. Now it points from north (${brg.toInt()}°).",
                            "حرّك السيارة والسهم بيلف وياها. الحين يأشر من الشمال (${brg.toInt()}°)."),
                        color = Palette.dim, fontSize = 12.sp)
                }
            }
            info?.let { Text(it, color = Palette.text, fontSize = 14.sp) }
            warn?.let { Text("⚠️ $it", color = Palette.watch, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
            if (trail.isNotEmpty() || route.isNotEmpty() || start != null || places.isNotEmpty()) {
                TrailMap(trail, route, start, places, l?.let { TrackPoint(it.latitude, it.longitude) }, target)
            }
        }
    }

    // Camp mark
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { msg = if (vm.markStartPoint()) pick("Camp marked", "انحفظت علامة المخيّم") else pick("Waiting for GPS…", "ننتظر الـGPS…") },
            modifier = Modifier.weight(1f)) { Text(tr("🏕️ Mark camp here", "🏕️ علامة المخيّم هني"), maxLines = 1) }
        OutlinedButton(onClick = { naming = true }, modifier = Modifier.weight(1f)) { Text(tr("📍 Save point", "📍 احفظ نقطة"), maxLines = 1) }
    }

    // Trail recording
    SectionTitle(tr("Trail", "الدرب"))
    Text(
        (if (recording) tr("⏺ Recording · ", "⏺ قاعد يسجّل · ") else "") +
            Geo.distanceText(Geo.length(trail), ar) + tr(" recorded", " متسجّل"),
        color = if (recording) Palette.stop else Palette.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!recording) Button(onClick = { requestLocation { vm.startTrail() } }, modifier = Modifier.weight(1f)) {
            Text(tr("⏺ Record trail", "⏺ سجّل الدرب"), maxLines = 1)
        } else Button(onClick = vm::stopTrail, modifier = Modifier.weight(1f),
            colors = ButtonDefaults.buttonColors(containerColor = Palette.stop)) { Text(tr("⏹ Stop", "⏹ وقّف"), maxLines = 1) }
        OutlinedButton(onClick = { confirmClear = true }, enabled = trail.isNotEmpty(), modifier = Modifier.weight(1f)) {
            Text(tr("Clear trail", "امسح الدرب"), maxLines = 1)
        }
    }
    Text(tr("Keeps recording with the screen off. Start it when you leave the road; \"Back on my tracks\" then leads you out the way you came, on ground you know is drivable.",
            "يكمل التسجيل حتى لو الشاشة مقفلة. شغّله أول ما تطلع من الشارع، وبعدين \"ارجع على دربي\" يطلّعك من نفس الدرب اللي دخلت منه، على أرض تعرف إنها تنمشي."),
        color = Palette.dim, fontSize = 12.sp)

    // GPX
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { if (!vm.exportGpx(ctx)) msg = pick("Nothing to share yet", "ما في شي ينرسل لين الحين") }, modifier = Modifier.weight(1f)) {
            Text(tr("📤 Share GPX", "📤 ارسل GPX"), maxLines = 1)
        }
        OutlinedButton(onClick = { importer.launch(arrayOf("*/*")) }, modifier = Modifier.weight(1f)) {
            Text(tr("📥 Import GPX", "📥 استورد GPX"), maxLines = 1)
        }
    }
    if (route.isNotEmpty()) TextButton(onClick = vm::clearRoute) {
        Text(tr("Remove imported route", "شيل المسار المستورد"), color = Palette.dim)
    }
    Text(tr("GPX is the file desert GPS devices and clubs use. Share your trail with friends, or follow theirs.",
            "GPX هو الملف اللي تستخدمه أجهزة الـGPS ونوادي البر. ارسل دربك لربعك، أو امشِ على دربهم."),
        color = Palette.dim, fontSize = 12.sp)
    msg?.let { Text(it, color = Palette.gold, fontSize = 13.sp) }

    EmergencyCard(vm)

    if (naming) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text(tr("Save this point", "احفظ هالنقطة")) },
            text = { OutlinedTextField(name, { name = it }, label = { Text(tr("Name (e.g. fuel, meeting point)", "الاسم (مثلاً: بترول، نقطة التجمّع)")) }, singleLine = true) },
            confirmButton = { TextButton(onClick = {
                msg = if (vm.saveCurrentPlace(name.ifBlank { (if (ar) "نقطة " else "Point ") + (places.size + 1) })) pick("Point saved", "انحفظت النقطة")
                    else pick("Waiting for GPS…", "ننتظر الـGPS…")
                naming = false
            }) { Text(tr("Save", "حفظ")) } },
            dismissButton = { TextButton(onClick = { naming = false }) { Text(tr("Cancel", "إلغاء")) } },
        )
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text(tr("Clear the recorded trail?", "تبا تمسح الدرب المتسجّل؟")) },
        text = { Text(tr("Share it as GPX first if you want to keep it.", "لو تبا تحتفظ فيه، ارسله GPX أول.")) },
        confirmButton = { TextButton(onClick = { vm.clearTrail(); confirmClear = false }) { Text(tr("Clear", "امسح")) } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(tr("Cancel", "إلغاء")) } },
    )
}

@Composable
private fun NavChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(text, color = if (selected) Palette.bg else Palette.text, fontSize = 13.sp, maxLines = 1,
        modifier = Modifier.background(if (selected) Palette.gold else Palette.track, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp))
}

@Composable
internal fun NavArrow(angle: Float) {
    Canvas(Modifier.fillMaxWidth(0.45f).aspectRatio(1f).rotate(angle)) {
        val w = size.width; val h = size.height
        val path = Path().apply {
            moveTo(w / 2, h * 0.08f); lineTo(w * 0.8f, h * 0.75f); lineTo(w / 2, h * 0.6f); lineTo(w * 0.2f, h * 0.75f); close()
        }
        drawPath(path, Palette.gold)
        drawCircle(Palette.track, radius = w * 0.48f, center = Offset(w / 2, h / 2), style = Stroke(4f))
    }
}

/** North-up sketch of trail (gold), imported route (blue), camp, saved points and you. */
@Composable
private fun TrailMap(trail: List<TrackPoint>, route: List<TrackPoint>, camp: Place?, places: List<Place>, me: TrackPoint?, target: TrackPoint?) {
    val all = trail + route + listOfNotNull(camp?.let { TrackPoint(it.lat, it.lon) }, me, target) + places.map { TrackPoint(it.lat, it.lon) }
    if (all.size < 2) return
    val latMin = all.minOf { it.lat }; val latMax = all.maxOf { it.lat }
    val lonMin = all.minOf { it.lon }; val lonMax = all.maxOf { it.lon }
    val k = cos(Math.toRadians((latMin + latMax) / 2))
    val spanM = maxOf(Geo.distance(latMin, lonMin, latMax, lonMin), Geo.distance(latMin, lonMin, latMin, lonMax), 200.0)
    val blue = Color(0xFF4EA8FF)
    Box(Modifier.fillMaxWidth().height(240.dp).background(Palette.bg, RoundedCornerShape(12.dp))) {
        Canvas(Modifier.fillMaxSize().padding(14.dp)) {
            val w = size.width; val h = size.height
            val sx = (lonMax - lonMin) * k; val sy = latMax - latMin
            val scale = minOf(w / (if (sx > 0) sx else 1e-6), h / (if (sy > 0) sy else 1e-6)).let { if (sx == 0.0 && sy == 0.0) 1.0 else it }
            val ox = (w - sx * scale) / 2; val oy = (h - sy * scale) / 2
            fun p(t: TrackPoint) = Offset((ox + (t.lon - lonMin) * k * scale).toFloat(), (oy + (latMax - t.lat) * scale).toFloat())
            fun line(pts: List<TrackPoint>, c: Color, dashed: Boolean) {
                if (pts.size < 2) return
                val path = Path(); pts.forEachIndexed { i, t -> if (i == 0) path.moveTo(p(t).x, p(t).y) else path.lineTo(p(t).x, p(t).y) }
                drawPath(path, c, style = Stroke(width = 5f, pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(14f, 10f)) else null))
            }
            line(route, blue, true)
            line(trail, Palette.gold, false)
            places.forEach { drawCircle(Palette.watch, 8f, p(TrackPoint(it.lat, it.lon))) }
            camp?.let { drawCircle(Palette.ok, 12f, p(TrackPoint(it.lat, it.lon))) }
            target?.let { drawCircle(Palette.text, 14f, p(it), style = Stroke(3f)) }
            me?.let { drawCircle(Color.White, 11f, p(it)); drawCircle(Palette.stop, 7f, p(it)) }
        }
        Text("N ↑", color = Palette.dim, fontSize = 11.sp, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
        Text(Geo.distanceText(spanM, false), color = Palette.dim, fontSize = 11.sp, modifier = Modifier.align(Alignment.BottomStart).padding(6.dp))
    }
    Text(tr("🟡 your trail · 🔵 imported route · 🟢 camp · 🟠 saved points · 🔴 you",
            "🟡 دربك · 🔵 المسار المستورد · 🟢 المخيّم · 🟠 النقاط · 🔴 انت"), color = Palette.dim, fontSize = 11.sp)
}

/** Big coordinates to read out on a call, SMS location, and emergency numbers. */
@Composable
private fun EmergencyCard(vm: CarViewModel) {
    val ctx = LocalContext.current
    val ar = LocalArabic.current
    val loc by vm.locationTracker.location.collectAsState()
    SectionTitle(tr("My location / emergency", "موقعي والطوارئ"))
    Card(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val l = loc
            if (l == null) Text(tr("Waiting for GPS…", "ننتظر الـGPS…"), color = Palette.dim)
            else {
                Text("%.5f, %.5f".format(java.util.Locale.US, l.latitude, l.longitude), color = Palette.text, fontSize = 26.sp,
                    fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                Text(Geo.dms(l.latitude, true) + "  " + Geo.dms(l.longitude, false), color = Palette.dim, fontSize = 14.sp, fontFamily = FontFamily.Monospace)
                val ageMin = (System.currentTimeMillis() - l.time) / 60_000
                if (ageMin >= 2) Text(tr("Last fix $ageMin min ago", "آخر قراءة قبل $ageMin دقيقة"), color = Palette.watch, fontSize = 12.sp)
                val coords = "%.5f,%.5f".format(java.util.Locale.US, l.latitude, l.longitude)
                val body = (if (ar) "موقعي في البر: " else "My location in the desert: ") + coords + "\nhttps://maps.google.com/?q=$coords"
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")).putExtra("sms_body", body)) }
                    }, modifier = Modifier.weight(1f)) { Text(tr("💬 Send by SMS", "💬 ارسل بالمسج"), maxLines = 1) }
                    OutlinedButton(onClick = {
                        runCatching { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, body), null)) }
                    }, modifier = Modifier.weight(1f)) { Text(tr("Share", "شارك"), maxLines = 1) }
                }
                Text(tr("An SMS often gets through with one weak bar when internet does not.",
                        "المسج عادةً يوصل حتى لو الشبكة شرطة وحدة والنت ما يشتغل."), color = Palette.dim, fontSize = 12.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:999"))) } },
                    colors = ButtonDefaults.buttonColors(containerColor = Palette.stop), modifier = Modifier.weight(1f)) {
                    Text(tr("🚓 999 Police", "🚓 999 الشرطة"), maxLines = 1)
                }
                Button(onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:998"))) } },
                    colors = ButtonDefaults.buttonColors(containerColor = Palette.stop), modifier = Modifier.weight(1f)) {
                    Text(tr("🚑 998 Ambulance", "🚑 998 الإسعاف"), maxLines = 1)
                }
            }
        }
    }
}
