package com.patrolmode.data

import com.patrolmode.obd.CarData
import com.patrolmode.obd.FaultCodes
import com.patrolmode.obd.Monitor

/** The car's systems, each shown as one green / yellow / red light. */
enum class CarSystem(val icon: String, val en: String, val ar: String) {
    ENGINE("🔧", "Engine", "المكينة"),
    GEARBOX("⚙️", "Gearbox", "الجير"),
    BATTERY("🔋", "Battery & charging", "البطارية والشحن"),
    FUEL("⛽", "Fuel & air", "البترول والهوا"),
    EMISSIONS("🌫️", "Exhaust & self-tests", "الدبة والفحوصات الذاتية"),
    TYRES("🛞", "Tyres", "التواير"),
    ELECTRONICS("📟", "Other modules (ABS, body)", "باقي الأنظمة (ABS والبودي)"),
    SERVICE("🗓️", "Service", "الصيانة"),
}

data class HealthItem(
    val system: CarSystem,
    val severity: Severity,
    val en: String,
    val ar: String,
    /** Fault codes behind this light, if any. */
    val codes: List<String> = emptyList(),
)

data class HealthReport(val items: List<HealthItem>, val at: Long = System.currentTimeMillis()) {
    val overall: Severity get() = items.maxOfOrNull { it.severity } ?: Severity.OK
    val problems: List<HealthItem> get() = items.filter { it.severity != Severity.OK }.sortedByDescending { it.severity }
    fun of(s: CarSystem) = items.first { it.system == s }

    /** One short spoken sentence after the start-up scan. */
    fun summary(arabic: Boolean): String {
        val p = problems
        val first = p.firstOrNull()
        return when {
            p.isEmpty() -> if (arabic) "الفحص خلص. السيارة سليمة، كل شي أخضر. الله يحفظك." else "Scan complete. Everything is green. Drive safe."
            overall == Severity.STOP -> if (arabic) "انتبه، الفحص لقى شي خطير في ${first!!.system.ar}: ${first.ar}"
                else "Warning. The scan found a serious problem in ${first!!.system.en}: ${first.en}"
            p.size == 1 -> if (arabic) "الفحص خلص. في ملاحظة وحدة في ${first!!.system.ar}: ${first.ar}"
                else "Scan complete. One thing to watch in ${first!!.system.en}: ${first.en}"
            else -> if (arabic) "الفحص خلص. في ${p.size} ملاحظات، أهمها ${first!!.system.ar}: ${first.ar}"
                else "Scan complete. ${p.size} things to watch. Most important, ${first!!.system.en}: ${first.en}"
        }
    }
}

/**
 * Turns everything the app knows (fault codes, live readings, self-tests, service km)
 * into one traffic light per system. Pure function: recomputed on every poll.
 */
object Health {

    fun systemOf(code: String): CarSystem {
        if (!code.startsWith("P")) return CarSystem.ELECTRONICS
        return when (DtcLibrary.family(code)) {
            Fam.MISFIRE, Fam.ECT, Fam.THERMOSTAT, Fam.OVERHEAT, Fam.CAM_TIMING, Fam.KNOCK,
            Fam.CRANK, Fam.CAM_SENSOR, Fam.OIL_LOW, Fam.OIL_SENSOR -> CarSystem.ENGINE
            Fam.ATF_HOT, Fam.TRANSMISSION, Fam.SPEED_SENSOR -> CarSystem.GEARBOX
            Fam.VOLT_LOW, Fam.VOLT_HIGH -> CarSystem.BATTERY
            Fam.LEAN, Fam.RICH, Fam.MAF, Fam.IAT, Fam.THROTTLE, Fam.IDLE, Fam.FUEL_LEVEL -> CarSystem.FUEL
            Fam.CATALYST, Fam.EVAP, Fam.O2 -> CarSystem.EMISSIONS
            Fam.ECU_MEMORY, Fam.COMMS, Fam.IMMOBILIZER, Fam.ABS_WHEEL -> CarSystem.ELECTRONICS
            Fam.GENERIC -> CarSystem.ENGINE
        }
    }

    /** Which system a live-reading alert from [Rules] belongs to. */
    private fun systemOfAlert(id: String): CarSystem? = when {
        id == "coolant" || id == "oil" -> CarSystem.ENGINE
        id == "atf" -> CarSystem.GEARBOX
        id == "volt" -> CarSystem.BATTERY
        id.startsWith("trim") || id == "fuel" -> CarSystem.FUEL
        id.startsWith("tire") || id == "sand" -> CarSystem.TYRES
        else -> null // speed limit is not a car-health issue
    }

    fun evaluate(
        d: CarData?,
        faults: FaultCodes,
        monitors: List<Monitor>?,
        alerts: List<Alert>,
        services: List<ServiceItem>,
        odometer: Int,
        tyreBar: Boolean,
        reminders: List<DateReminder> = emptyList(),
    ): HealthReport {
        // Severity of each code: confirmed/permanent use the library; pending is "not confirmed yet" so at most yellow.
        val codeSev = mutableMapOf<String, Severity>()
        (faults.stored + faults.permanent).forEach { codeSev[it] = DtcLibrary.lookup(it).severity.atLeastWatch() }
        faults.pending.forEach { if (it !in codeSev) codeSev[it] = Severity.WATCH }

        val items = CarSystem.entries.map { sys ->
            val codes = codeSev.keys.filter { systemOf(it) == sys }
            val sysAlerts = alerts.filter { systemOfAlert(it.id) == sys }
            var sev = (codes.map { codeSev.getValue(it) } + sysAlerts.map { it.severity }).maxOrNull() ?: Severity.OK
            var en: String
            var ar: String
            val worstAlert = sysAlerts.maxByOrNull { it.severity }
            val worstCode = codes.maxByOrNull { codeSev.getValue(it) }
            when {
                worstAlert != null && (worstCode == null || worstAlert.severity >= codeSev.getValue(worstCode)) -> {
                    en = worstAlert.en; ar = worstAlert.ar
                }
                worstCode != null -> {
                    val info = DtcLibrary.lookup(worstCode)
                    val more = if (codes.size > 1) " (+${codes.size - 1})" else ""
                    en = "$worstCode: ${info.en}$more"; ar = "$worstCode: ${info.ar}$more"
                }
                else -> {
                    val (e, a) = okText(sys, d, monitors, services, odometer, tyreBar)
                    en = e; ar = a
                }
            }
            // Systems with extra checks beyond codes and live alerts.
            if (sys == CarSystem.ENGINE && d?.milOn == true && sev == Severity.OK) {
                sev = Severity.WATCH
                en = "Check-engine light is on"; ar = "لمبة المكينة شابّة"
            }
            if (sys == CarSystem.SERVICE) {
                val due = services.filter { odometer > 0 && it.remainingKm(odometer) <= 0 }
                if (due.isNotEmpty() && sev == Severity.OK) {
                    sev = Severity.WATCH
                    en = "Due now: " + due.joinToString { it.en }
                    ar = "موعدها الحين: " + due.joinToString("، ") { it.ar }
                }
                // Registration, insurance etc. within 14 days or overdue.
                val soon = reminders.filter { (it.daysLeft() ?: Int.MAX_VALUE) <= 14 }.sortedBy { it.daysLeft() }
                if (soon.isNotEmpty() && sev == Severity.OK) {
                    sev = Severity.WATCH
                    val r = soon.first(); val d = r.daysLeft()!!
                    en = r.en + if (d < 0) ": overdue ${-d} days" else ": in $d days"
                    ar = r.ar + if (d < 0) ": متأخر ${-d} يوم" else ": باقي $d يوم"
                }
            }
            if (sys == CarSystem.EMISSIONS && sev == Severity.OK && monitors != null) {
                val missing = monitors.filter { !it.complete }
                if (missing.size >= 3) {
                    // Not a fault: the car's self-tests haven't run since codes were cleared or the battery was off.
                    en = "Self-tests not finished yet (${monitors.size - missing.size}/${monitors.size}). Normal after clearing codes."
                    ar = "الفحوصات الذاتية ما خلصت (${monitors.size - missing.size}/${monitors.size}). عادي بعد مسح الأكواد."
                }
            }
            HealthItem(sys, sev, en, ar, codes)
        }
        return HealthReport(items)
    }

    private fun Severity.atLeastWatch() = if (this == Severity.OK) Severity.WATCH else this

    private fun okText(sys: CarSystem, d: CarData?, monitors: List<Monitor>?, services: List<ServiceItem>, odometer: Int, bar: Boolean): Pair<String, String> =
        when (sys) {
            CarSystem.ENGINE -> d?.coolant?.let { "No faults · ${it.toInt()}°C" to "ما فيها شي · ${it.toInt()}°" }
                ?: ("No engine faults" to "ما في أعطال بالمكينة")
            CarSystem.GEARBOX -> d?.atf?.let { "No faults · ${it.toInt()}°C" to "ما فيه شي · ${it.toInt()}°" }
                ?: ("No gearbox faults" to "ما في أعطال بالجير")
            CarSystem.BATTERY -> d?.voltage?.let { "%.1f V · OK".format(it) to "%.1f فولت · تمام".format(it) }
                ?: ("No charging faults" to "ما في أعطال بالشحن")
            CarSystem.FUEL -> {
                val t = listOfNotNull(d?.ltftB1, d?.ltftB2).maxByOrNull { kotlin.math.abs(it) }
                if (t != null) "Fuel mix normal (%+.0f%%)".format(t) to "خلطة البترول طبيعية (%+.0f٪)".format(t)
                else "No fuel or air faults" to "ما في أعطال بالبترول والهوا"
            }
            CarSystem.EMISSIONS -> monitors?.let { m ->
                "Self-tests passed ${m.count { it.complete }}/${m.size}" to "الفحوصات الذاتية ${m.count { it.complete }}/${m.size} تمام"
            } ?: ("No exhaust faults" to "ما في أعطال بالدبة")
            CarSystem.TYRES -> d?.tires?.filterNotNull()?.takeIf { it.isNotEmpty() }?.let { t ->
                val lo = t.min()
                "All OK · lowest ${Rules.psiText(lo, bar)}" to "كلها تمام · أقل وحدة ${Rules.psiText(lo, bar)}"
            } ?: ("Waiting for tyre reading" to "بانتظار قراءة التواير")
            CarSystem.ELECTRONICS -> "No faults stored" to "ما في أعطال"
            CarSystem.SERVICE -> {
                val next = services.takeIf { odometer > 0 }?.minByOrNull { it.remainingKm(odometer) }
                if (next != null) "Next: ${next.en} in ${next.remainingKm(odometer)} km" to "الجاية: ${next.ar} بعد ${next.remainingKm(odometer)} كم"
                else "Enter odometer on the Trip page" to "دخّل العداد في صفحة الرحلة"
            }
        }
}
