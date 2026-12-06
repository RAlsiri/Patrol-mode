package com.patrolmode.data

import com.patrolmode.obd.CarData

data class Alert(
    val id: String,
    val severity: Severity,
    val en: String,
    val ar: String,
)

/**
 * Offline safety rules on live data. Thresholds are deliberately conservative
 * for a Y62 in Gulf heat; normal coolant is roughly 85–100 °C.
 */
object Rules {
    private val wheelEn = listOf("front-left", "front-right", "rear-left", "rear-right")
    private val wheelAr = listOf("الأمامي اليسار", "الأمامي اليمين", "الخلفي اليسار", "الخلفي اليمين")

    fun psiText(psi: Double, bar: Boolean) = if (bar) "%.1f bar".format(psi * 0.0689476) else "${psi.toInt()} PSI"

    /** Tyre warnings against the door-sticker pressures (0 = not set: assume 35 PSI). */
    fun tires(d: CarData, front: Float, rear: Float, sand: Boolean, bar: Boolean): List<Alert> {
        val t = d.tires ?: return emptyList()
        val out = mutableListOf<Alert>()
        if (sand) {
            if ((d.speed ?: 0.0) > 80) out += Alert("sand", Severity.WATCH,
                "Tyres are lowered for sand: keep your speed under 80 km/h and re-inflate before the highway.",
                "هوا التواير منزّل للرمل: لا تزيد سرعتك عن 80 كم/س، وعبّي التواير قبل الشارع.")
            return out
        }
        t.forEachIndexed { i, p ->
            p ?: return@forEachIndexed
            val target = (if (i < 2) front else rear).toDouble().takeIf { it > 0 } ?: 35.0
            when {
                p < target * 0.75 -> out += Alert("tire$i", Severity.STOP,
                    "Tyre ${wheelEn[i]} very low: ${psiText(p, bar)}. Slow down and stop safely to check it.",
                    "التاير ${wheelAr[i]} ناقص هوا وايد: ${psiText(p, bar)}. خفّف ووقّف بأمان شيّك عليه.")
                p < target - 4 -> out += Alert("tire$i", Severity.WATCH,
                    "Tyre ${wheelEn[i]} low: ${psiText(p, bar)} (should be ${psiText(target, bar)}).",
                    "التاير ${wheelAr[i]} ناقص هوا: ${psiText(p, bar)} (المفروض ${psiText(target, bar)}).")
                p > target + 8 -> out += Alert("tire$i", Severity.WATCH,
                    "Tyre ${wheelEn[i]} high: ${psiText(p, bar)}.", "التاير ${wheelAr[i]} هواه زايد: ${psiText(p, bar)}.")
            }
        }
        return out
    }

    fun check(d: CarData, speedLimit: Int): List<Alert> {
        val out = mutableListOf<Alert>()
        val running = (d.rpm ?: 0.0) > 400

        d.coolant?.let {
            when {
                it >= 110 -> out += Alert("coolant", Severity.STOP,
                    "Engine overheating: ${it.toInt()}°C. Pull over safely, turn off A/C, let it idle, do not open the radiator cap.",
                    "المكينة حامية وايد: ${it.toInt()} درجة. وقّف على صوب بأمان، بنّد الكنديشن، خلّ المكينة شغّالة، ولا تفتح غطا الرديتر.")
                it >= 103 -> out += Alert("coolant", Severity.WATCH,
                    "Engine running hot: ${it.toInt()}°C. Ease off and turn off A/C.",
                    "حرارة المكينة عالية: ${it.toInt()} درجة. خفّف السرعة وبنّد الكنديشن.")
            }
        }
        d.atf?.let {
            when {
                it >= 120 -> out += Alert("atf", Severity.STOP,
                    "Transmission overheating: ${it.toInt()}°C. Stop, put in Park and let it idle to cool.",
                    "الجير حامي وايد: ${it.toInt()} درجة. وقّف، حطّه على P، وخلّ المكينة شغّالة لين يبرد.")
                it >= 105 -> out += Alert("atf", Severity.WATCH,
                    "Transmission hot: ${it.toInt()}°C. Slow down, avoid soft sand climbs.",
                    "حرارة الجير عالية: ${it.toInt()} درجة. خفّف وخلّك من الطلعات الرملية.")
            }
        }
        d.oil?.let {
            when {
                it >= 135 -> out += Alert("oil", Severity.STOP,
                    "Oil overheating: ${it.toInt()}°C. Stop and let the engine cool.",
                    "زيت المكينة حامي وايد: ${it.toInt()} درجة. وقّف وخلّ المكينة تبرد.")
                it >= 125 -> out += Alert("oil", Severity.WATCH,
                    "Oil hot: ${it.toInt()}°C.", "حرارة الزيت عالية: ${it.toInt()} درجة.")
            }
        }
        d.voltage?.let {
            when {
                running && it < 12.8 -> out += Alert("volt", Severity.WATCH,
                    "Battery not charging (%.1f V). Check alternator and belt.".format(it),
                    "البطارية ما تشحن (%.1f فولت). شيّك على الداينمو والسير.".format(it))
                running && it > 15.2 -> out += Alert("volt", Severity.WATCH,
                    "Charging voltage too high (%.1f V).".format(it),
                    "الشحن عالي (%.1f فولت).".format(it))
                !running && it < 12.0 -> out += Alert("volt", Severity.WATCH,
                    "Weak battery (%.1f V).".format(it), "البطارية ضعيفة (%.1f فولت).".format(it))
            }
        }
        listOfNotNull(d.ltftB1?.let { 1 to it }, d.ltftB2?.let { 2 to it }).forEach { (bank, v) ->
            if (v > 15 || v < -15) out += Alert("trim$bank", Severity.WATCH,
                "Fuel trim bank $bank is %+.0f%%. Possible ${if (v > 0) "air leak or weak fuel pump" else "leaking injector"}.".format(v),
                "تعديل الوقود في الجهة $bank %+.0f%%. احتمال ${if (v > 0) "تهريب هواء أو ضعف طرمبة البترول" else "تهريب في البخاخات"}.".format(v))
        }
        d.fuelLevel?.let {
            if (it < 12) out += Alert("fuel", Severity.WATCH,
                "Low fuel: ${it.toInt()}%.", "البترول قليل: ${it.toInt()}٪. عبّي من أقرب محطة.")
        }
        d.speed?.let {
            if (speedLimit > 0 && it > speedLimit) out += Alert("speed", Severity.WATCH,
                "Speed ${it.toInt()} km/h, over your limit of $speedLimit.",
                "سرعتك ${it.toInt()} كم/س، فوق الحد $speedLimit.")
        }
        return out
    }
}
