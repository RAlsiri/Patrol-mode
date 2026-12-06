package com.patrolmode.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.patrolmode.CarViewModel
import com.patrolmode.Conn
import com.patrolmode.data.CarSystem
import com.patrolmode.data.HealthItem
import com.patrolmode.data.Severity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val scanStepsEn = listOf("Fault codes", "Self-tests", "Engine sensors", "Battery & fuel", "Tyres", "Result")
private val scanStepsAr = listOf("أكواد الأعطال", "الفحوصات الذاتية", "حساسات المكينة", "البطارية والبترول", "التواير", "النتيجة")

/**
 * Car health at a glance: one big traffic light plus a light per system.
 * Shows the start-up scan while it runs, then keeps updating live while driving.
 */
@Composable
fun HealthCard(vm: CarViewModel, openFaults: () -> Unit) {
    val conn by vm.conn.collectAsState()
    val health by vm.health.collectAsState()
    val step by vm.scanStep.collectAsState()
    val lastScan by vm.lastScan.collectAsState()
    val ar = LocalArabic.current

    if (conn is Conn.Waiting || (conn == Conn.Off && health == null)) {
        Card(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (conn is Conn.Waiting) tr("🚗 Waiting for the car to start…", "🚗 بانتظار تشغيل السيارة…")
                    else tr("🚗 Car health", "🚗 صحة السيارة"), color = Palette.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(if (conn is Conn.Waiting)
                        tr("As soon as you start the engine the app connects and runs a full check by itself. You can lock the phone.",
                            "أول ما تشغّل السيارة، التطبيق بيتصل ويسوي فحص كامل بروحه. عادي تقفل التيلفون.")
                    else tr("Connect to run a full check. It runs by itself every time the car starts.",
                            "اتصل عشان يسوي فحص كامل. وبعدين بيفحص بروحه كل ما تشغّل السيارة."),
                    color = Palette.dim, fontSize = 13.sp)
            }
        }
        return
    }

    val s = step
    if (s != null) {
        ScanProgress(s)
        return
    }
    val h = health ?: return
    val overall = h.overall
    val color = severityColor(overall)
    var open by remember { mutableStateOf<CarSystem?>(null) }

    Card(Modifier.fillMaxWidth().border(2.dp, color.copy(alpha = 0.7f), RoundedCornerShape(18.dp)).animateContentSize()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TrafficLight(overall)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        when (overall) {
                            Severity.OK -> tr("All good", "السيارة سليمة")
                            Severity.WATCH -> tr("${h.problems.size} to check", "${h.problems.size} ملاحظات تبا شوفة")
                            Severity.STOP -> tr("Stop safely", "وقّف بأمان")
                        },
                        color = color, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                    )
                    Text(
                        when (overall) {
                            Severity.OK -> tr("Live monitoring is on while you drive", "المراقبة شغّالة وانت تسوق")
                            Severity.WATCH -> tr("Safe to drive. Fix soon.", "تقدر تسوق، بس صلّحها قريب")
                            Severity.STOP -> tr("Serious problem: see below", "في مشكلة خطيرة: شوف تحت")
                        },
                        color = Palette.dim, fontSize = 13.sp,
                    )
                    lastScan?.let {
                        Text(tr("Last full check ", "آخر فحص كامل ") + SimpleDateFormat("HH:mm", Locale.US).format(Date(it.at)),
                            color = Palette.dim, fontSize = 11.sp)
                    }
                }
            }
            // Problems first, then the green ones.
            h.items.sortedByDescending { it.severity }.forEach { item ->
                SystemRow(item, ar, expanded = open == item.system) {
                    open = if (open == item.system) null else item.system
                }
                if (open == item.system && item.codes.isNotEmpty()) {
                    OutlinedButton(onClick = openFaults, modifier = Modifier.fillMaxWidth()) {
                        Text(tr("How to fix it →", "شلون أصلّحها ←"))
                    }
                }
            }
            if (conn is Conn.On) {
                OutlinedButton(onClick = vm::rescan, modifier = Modifier.fillMaxWidth()) {
                    Text(tr("🔄 Full check again", "🔄 افحص من جديد"))
                }
            }
        }
    }
}

@Composable
private fun ScanProgress(step: Int) {
    val ar = LocalArabic.current
    val total = CarViewModel.SCAN_STEPS
    Card(Modifier.fillMaxWidth().border(2.dp, Palette.gold.copy(alpha = 0.6f), RoundedCornerShape(18.dp))) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(tr("🔍 Checking the car…", "🔍 قاعد أفحص السيارة…"), color = Palette.gold, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            LinearProgressIndicator(progress = { step / total.toFloat() }, modifier = Modifier.fillMaxWidth(), color = Palette.gold, trackColor = Palette.track)
            (if (ar) scanStepsAr else scanStepsEn).forEachIndexed { i, name ->
                val (mark, c) = when {
                    i < step -> "✓" to Palette.ok
                    i == step -> "…" to Palette.gold
                    else -> "○" to Palette.dim
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(mark, color = c, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(26.dp))
                    Text(name, color = if (i <= step) Palette.text else Palette.dim, fontSize = 15.sp)
                }
            }
        }
    }
}

@Composable
private fun SystemRow(item: HealthItem, ar: Boolean, expanded: Boolean, onClick: () -> Unit) {
    val c = severityColor(item.severity)
    Row(
        Modifier.fillMaxWidth()
            .background(if (item.severity == Severity.OK) Palette.track.copy(alpha = 0.5f) else c.copy(alpha = 0.16f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(14.dp).background(c, CircleShape))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("${item.system.icon}  " + if (ar) item.system.ar else item.system.en,
                color = Palette.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(if (ar) item.ar else item.en, color = if (item.severity == Severity.OK) Palette.dim else c,
                fontSize = 13.sp, maxLines = if (expanded) 6 else 1)
        }
    }
}

/** Three-lamp traffic light; only the current colour is lit. */
@Composable
private fun TrafficLight(s: Severity) {
    Column(
        Modifier.background(Color(0xFF05080B), RoundedCornerShape(14.dp)).padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(Severity.STOP to Palette.stop, Severity.WATCH to Palette.watch, Severity.OK to Palette.ok).forEach { (sev, col) ->
            Box(Modifier.size(20.dp).background(if (sev == s) col else col.copy(alpha = 0.15f), CircleShape))
        }
    }
}
