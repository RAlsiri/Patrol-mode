package com.patrolmode.ui

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.patrolmode.CarViewModel
import com.patrolmode.data.DateReminder
import com.patrolmode.data.Geo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Non-composable translation for click handlers. */
private fun pk(ar: Boolean, en: String, a: String) = if (ar) a else en

@Composable
private fun Pill(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(text, color = if (selected) Palette.bg else Palette.text, fontSize = 13.sp, maxLines = 1,
        modifier = Modifier.background(if (selected) Palette.gold else Palette.track, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp))
}

/* ---------------- 1. Themes (Settings) ---------------- */

@Composable
fun ThemeSettings(vm: CarViewModel) {
    val s = vm.settings
    var mode by remember { mutableStateOf(s.themeMode) }
    var dark by remember { mutableStateOf(s.darkTheme) }
    var light by remember { mutableStateOf(s.lightTheme) }
    SectionTitle(tr("Colours", "الألوان"))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("auto" to tr("Auto", "تلقائي"), "dark" to tr("Night", "ليلي"), "light" to tr("Day", "نهاري")).forEach { (k, l) ->
            Pill(l, mode == k) { mode = k; s.themeMode = k; vm.themeChanged() }
        }
    }
    Text(tr("Auto: day colours from sunrise to maghrib, night colours after, from today's prayer times.",
            "تلقائي: ألوان النهار من الشروق لين المغرب، وألوان الليل بعده، حسب أوقات الصلاة."), color = Palette.dim, fontSize = 12.sp)
    val ar = LocalArabic.current
    Text(tr("Night colours", "ألوان الليل"), color = Palette.text, fontSize = 14.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        AppTheme.entries.filter { !it.light }.forEach { t -> Pill(if (ar) t.ar else t.en, dark == t.name) { dark = t.name; s.darkTheme = t.name; vm.themeChanged() } }
    }
    Text(tr("Day colours", "ألوان النهار"), color = Palette.text, fontSize = 14.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        AppTheme.entries.filter { it.light }.forEach { t -> Pill(if (ar) t.ar else t.en, light == t.name) { light = t.name; s.lightTheme = t.name; vm.themeChanged() } }
    }
}

/* ---------------- 2. Where is my car (Road page) ---------------- */

@Composable
fun ParkingCard(vm: CarViewModel) {
    val ctx = LocalContext.current
    val ar = LocalArabic.current
    val p by vm.parking.collectAsState()
    val loc by vm.locationTracker.location.collectAsState()
    var msg by remember { mutableStateOf<String?>(null) }
    SectionTitle(tr("Where is my car?", "وين وقفت سيارتي؟"))
    Card(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            val spot = p
            if (spot == null) {
                Text(tr("Saved by itself when you switch off the car (with the adapter connected). You can also save it now.",
                        "ينحفظ بروحه لمّا تطفّي السيارة (والقطعة متصلة). وتقدر تحفظه الحين بعد."), color = Palette.dim, fontSize = 13.sp)
            } else {
                Text(SimpleDateFormat("EEE h:mm a", if (ar) Locale("ar") else Locale.US).format(Date(spot.time)) +
                    (if (spot.auto) tr(" · saved automatically", " · انحفظ تلقائي") else ""), color = Palette.dim, fontSize = 13.sp)
                val l = loc
                if (l != null) {
                    val d = Geo.distance(l.latitude, l.longitude, spot.lat, spot.lon)
                    val brg = Geo.bearing(l.latitude, l.longitude, spot.lat, spot.lon)
                    val moving = l.hasBearing() && l.hasSpeed() && l.speed > 0.8f
                    if (d < 25) Text(tr("✅ Your car is right here", "✅ سيارتك هني"), color = Palette.ok, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    else {
                        NavArrow(if (moving) (brg - l.bearing).toFloat() else brg.toFloat())
                        Text(Geo.distanceText(d, ar), color = Palette.text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                        if (!moving) Text(tr("Start walking and the arrow turns with you. Now it points from north.",
                            "امشِ والسهم بيلف وياك. الحين يأشر من الشمال."), color = Palette.dim, fontSize = 12.sp)
                    }
                }
                Button(onClick = {
                    runCatching {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${spot.lat},${spot.lon}&mode=w"))
                            .setPackage("com.google.android.apps.maps"))
                    }.onFailure { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${spot.lat},${spot.lon}?q=${spot.lat},${spot.lon}"))) }
                }, modifier = Modifier.fillMaxWidth()) { Text(tr("🚶 Walk there with Google Maps", "🚶 امشِ لها بخرائط Google"), maxLines = 1) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { msg = if (vm.saveParking(auto = false)) pk(ar, "Saved", "انحفظ") else pk(ar, "Waiting for GPS…", "ننتظر الـGPS…") },
                    modifier = Modifier.weight(1f)) { Text(tr("📍 Save here", "📍 احفظ هني"), maxLines = 1) }
                if (spot != null) OutlinedButton(onClick = vm::clearParking, modifier = Modifier.weight(1f)) { Text(tr("Clear", "امسح"), maxLines = 1) }
            }
            msg?.let { Text(it, color = Palette.gold, fontSize = 13.sp) }
        }
    }
}

/* ---------------- 4. Nearby (Road page) ---------------- */

private val NEARBY = listOf(
    Triple("⛽", "Petrol", "بترول") to "petrol station ADNOC ENOC",
    Triple("🛞", "Tyre shop", "محل تواير") to "tyre shop",
    Triple("🔧", "Nissan service", "وكالة نيسان") to "Nissan service center",
    Triple("🧽", "Car wash", "غسيل سيارات") to "car wash",
    Triple("🏥", "Hospital", "مستشفى") to "hospital",
    Triple("☕", "Café", "كوفي") to "cafe",
    Triple("🛒", "Supermarket", "سوبرماركت") to "supermarket",
    Triple("🕌", "Mosque", "مسجد") to "mosque",
)

@Composable
fun NearbyCard() {
    val ctx = LocalContext.current
    val ar = LocalArabic.current
    SectionTitle(tr("Nearby", "القريب مني"))
    NEARBY.chunked(2).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { (label, q) ->
                OutlinedButton(onClick = {
                    val i = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(q))).setPackage("com.google.android.apps.maps")
                    runCatching { ctx.startActivity(i) }.onFailure {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/?api=1&query=" + Uri.encode(q))))
                    }
                }, modifier = Modifier.weight(1f)) { Text(label.first + " " + if (ar) label.third else label.second, maxLines = 1) }
            }
        }
    }
    Text(tr("Opens Google Maps and searches around you (needs internet).", "يفتح خرائط Google ويدوّر حواليك (يبا نت)."), color = Palette.dim, fontSize = 12.sp)
}

/* ---------------- 6. Speed cameras (Road page) ---------------- */

@Composable
fun CamerasCard(vm: CarViewModel) {
    val cams by vm.cameras.collectAsState()
    val loc by vm.locationTracker.location.collectAsState()
    val ar = LocalArabic.current
    var alerts by remember { mutableStateOf(vm.cameraAlerts) }
    var dist by remember { mutableStateOf(vm.cameraDistance) }
    var limit by remember { mutableStateOf(100) }
    var msg by remember { mutableStateOf<String?>(null) }
    var showList by remember { mutableStateOf(false) }
    SectionTitle(tr("Speed cameras", "كاميرات السرعة"))
    Card(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("There is no official public list of camera locations, so you add the ones you know. You get a voice alert before each one. Waze also shows many cameras.",
                    "ما في قائمة رسمية لأماكن الكاميرات، فانت تضيف اللي تعرفها، والتطبيق ينبّهك بالصوت قبلها. ترا Waze بعد يبيّن وايد كاميرات."),
                color = Palette.dim, fontSize = 12.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Voice alert", "التنبيه الصوتي"), color = Palette.text, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Switch(checked = alerts, onCheckedChange = { alerts = it; vm.cameraAlerts = it })
            }
            Text(tr("Alert distance", "ينبّه قبلها بـ"), color = Palette.text, fontSize = 14.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(300, 500, 800, 1000).forEach { d -> Pill(Geo.distanceText(d.toDouble(), ar), dist == d) { dist = d; vm.cameraDistance = d } }
            }
            Text(tr("Add a camera where you are now – its speed limit:", "أضف كاميرا في مكانك الحين – السرعة فيها:"), color = Palette.text, fontSize = 14.sp)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(60, 80, 100, 120, 140).forEach { v -> Pill("$v", limit == v) { limit = v } }
            }
            Button(onClick = { msg = if (vm.addCameraHere(limit)) pk(ar, "Camera added", "انضافت الكاميرا") else pk(ar, "Waiting for GPS…", "ننتظر الـGPS…") },
                modifier = Modifier.fillMaxWidth()) { Text(tr("📸 Camera here ($limit)", "📸 كاميرا هني ($limit)"), maxLines = 1) }
            msg?.let { Text(it, color = Palette.gold, fontSize = 13.sp) }
            TextButton(onClick = { showList = !showList }) { Text(tr("My cameras (${cams.size})", "كاميراتي (${cams.size})")) }
            if (showList) cams.forEach { c ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val l = loc
                    Text("📸 ${c.limit}  ·  " + (l?.let { Geo.distanceText(Geo.distance(it.latitude, it.longitude, c.lat, c.lon), ar) } ?: "%.4f, %.4f".format(Locale.US, c.lat, c.lon)),
                        color = Palette.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { vm.deleteCamera(c) }) { Text(tr("Delete", "احذف")) }
                }
            }
        }
    }
}

/* ---------------- 3. Date reminders (Trip page) ---------------- */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateRemindersCard(vm: CarViewModel) {
    val list by vm.reminders.collectAsState()
    val ar = LocalArabic.current
    var picking by remember { mutableStateOf<DateReminder?>(null) }
    var adding by remember { mutableStateOf(false) }
    val fmt = remember { SimpleDateFormat("d MMM yyyy", Locale.US) }
    SectionTitle(tr("Reminders by date", "تذكيرات بالتاريخ"))
    list.forEach { r ->
        val left = r.daysLeft()
        val c = when { left == null -> Palette.dim; left < 0 -> Palette.stop; left <= 14 -> Palette.watch; left <= DateReminder.WARN_DAYS -> Palette.gold; else -> Palette.ok }
        Card(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (ar) r.ar else r.en, color = Palette.text, fontSize = 15.sp)
                    Text(when {
                        left == null -> tr("Tap to set the date", "اضغط وحط التاريخ")
                        left < 0 -> fmt.format(Date(r.date)) + tr(" · overdue ${-left} days", " · متأخر ${-left} يوم")
                        left == 0 -> fmt.format(Date(r.date)) + tr(" · today", " · اليوم")
                        else -> fmt.format(Date(r.date)) + tr(" · in $left days", " · باقي $left يوم")
                    }, color = c, fontSize = 13.sp)
                }
                TextButton(onClick = { picking = r }) { Text(if (left == null) tr("Set", "حط") else tr("Change", "غيّر")) }
                if (r.custom) TextButton(onClick = { vm.deleteReminder(r) }) { Text(tr("Delete", "احذف"), color = Palette.dim) }
            }
        }
    }
    OutlinedButton(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) { Text(tr("+ Add your own reminder", "+ أضف تذكير خاص")) }
    Text(tr("You get a notification 30, 14, 7, 3 and 1 days before, and when overdue. Within 14 days it also shows on the car health panel.",
            "يجيك إشعار قبل 30 و14 و7 و3 ويوم، ولمّا يتأخر. وقبل 14 يوم يطلع بعد في لوحة صحة السيارة."), color = Palette.dim, fontSize = 12.sp)

    picking?.let { r ->
        val state = rememberDatePickerState(initialSelectedDateMillis = r.date.takeIf { it > 0 } ?: System.currentTimeMillis())
        DatePickerDialog(
            onDismissRequest = { picking = null },
            confirmButton = { TextButton(onClick = { state.selectedDateMillis?.let { vm.setReminderDate(r, it) }; picking = null }) { Text(tr("Save", "حفظ")) } },
            dismissButton = { TextButton(onClick = { picking = null }) { Text(tr("Cancel", "إلغاء")) } },
        ) { DatePicker(state) }
    }
    if (adding) {
        var title by remember { mutableStateOf("") }
        val state = rememberDatePickerState(initialSelectedDateMillis = System.currentTimeMillis())
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(tr("New reminder", "تذكير جديد")) },
            text = {
                Column {
                    OutlinedTextField(title, { title = it }, label = { Text(tr("What? (e.g. Salik top-up)", "شو؟ (مثلاً: شحن سالك)")) }, singleLine = true)
                    DatePicker(state, title = null, headline = null, showModeToggle = false)
                }
            },
            confirmButton = { TextButton(onClick = {
                val d = state.selectedDateMillis
                if (title.isNotBlank() && d != null) { vm.addReminder(title.trim(), d); adding = false }
            }) { Text(tr("Add", "أضف")) } },
            dismissButton = { TextButton(onClick = { adding = false }) { Text(tr("Cancel", "إلغاء")) } },
        )
    }
}

/* ---------------- 7. Home-screen mode + 8. car photo (Settings) ---------------- */

private const val HOME_ALIAS = "com.patrolmode.HomeAlias"

fun homeModeEnabled(ctx: android.content.Context) =
    ctx.packageManager.getComponentEnabledSetting(ComponentName(ctx, HOME_ALIAS)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED

/** Opens the phone's own home screen (any launcher that is not this app). */
fun openPhoneHome(ctx: android.content.Context) {
    val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    @Suppress("DEPRECATION")
    val other = ctx.packageManager.queryIntentActivities(home, 0).firstOrNull { it.activityInfo.packageName != ctx.packageName } ?: return
    ctx.startActivity(Intent(home).setClassName(other.activityInfo.packageName, other.activityInfo.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@Composable
fun HomeAndPhotoSettings(vm: CarViewModel) {
    val ctx = LocalContext.current
    var home by remember { mutableStateOf(homeModeEnabled(ctx)) }
    val photo by vm.carPhoto.collectAsState()
    var msg by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && !vm.setCarPhoto(ctx, uri)) msg = "✗"
    }

    SectionTitle(tr("Your Patrol's photo", "صورة سيارتك"))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, modifier = Modifier.weight(1f)) {
            Text(if (photo == null) tr("Choose photo", "اختر صورة") else tr("Change photo", "غيّر الصورة"), maxLines = 1)
        }
        if (photo != null) OutlinedButton(onClick = vm::removeCarPhoto, modifier = Modifier.weight(1f)) { Text(tr("Remove", "شيل"), maxLines = 1) }
    }
    Text(tr("Shown at the top of the main page. Stays on your phone only.", "تطلع فوق في الصفحة الرئيسية، وتتم في تيلفونك بس."), color = Palette.dim, fontSize = 12.sp)
    msg?.let { Text(it, color = Palette.stop) }

    SectionTitle(tr("Car home-screen mode", "وضع الشاشة الرئيسية"))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(tr("Use Patrol Mode as the home screen", "خلّ التطبيق هو الشاشة الرئيسية"), color = Palette.text, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Switch(checked = home, onCheckedChange = { on ->
            ctx.packageManager.setComponentEnabledSetting(ComponentName(ctx, HOME_ALIAS),
                if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
            home = on
            // Let the user pick the default home app.
            runCatching { ctx.startActivity(Intent(android.provider.Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        })
    }
    Text(tr("For a spare phone or tablet kept in the car: the home button opens Patrol Mode. \"Phone apps\" on the Road page opens the normal home screen. Turn off here to go back.",
            "للتيلفون أو التابلت اللي تخلّيه في السيارة: زر الهوم يفتح التطبيق. وزر \"تطبيقات التيلفون\" في صفحة الطريق يفتح الشاشة العادية. بنّده من هني عشان ترجع."),
        color = Palette.dim, fontSize = 12.sp)
}

/** Your car photo at the top of the main page (only if one was chosen). */
@Composable
fun CarPhotoHeader(vm: CarViewModel) {
    val photo by vm.carPhoto.collectAsState()
    val bmp = photo ?: return
    val img = remember(bmp) { bmp.asImageBitmap() }
    Image(img, contentDescription = null, contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(18.dp)))
}
