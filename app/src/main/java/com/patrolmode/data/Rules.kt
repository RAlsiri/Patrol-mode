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
    fun check(d: CarData, speedLimit: Int): List<Alert> {
        val out = mutableListOf<Alert>()
        val running = (d.rpm ?: 0.0) > 400

        d.coolant?.let {
            when {
                it >= 110 -> out += Alert("coolant", Severity.STOP,
                    "Engine overheating: ${it.toInt()}°C. Pull over safely, turn off A/C, let it idle, do not open the radiator cap.",
                    "المحرك حار جداً: ${it.toInt()} درجة. وقف بأمان، طفي المكيف، خل المحرك شغال، ولا تفتح غطاء الرديتر.")
                it >= 103 -> out += Alert("coolant", Severity.WATCH,
                    "Engine running hot: ${it.toInt()}°C. Ease off and turn off A/C.",
                    "حرارة المحرك مرتفعة: ${it.toInt()} درجة. خفف السرعة وطفي المكيف.")
            }
        }
        d.atf?.let {
            when {
                it >= 120 -> out += Alert("atf", Severity.STOP,
                    "Transmission overheating: ${it.toInt()}°C. Stop, put in Park and let it idle to cool.",
                    "القير حار جداً: ${it.toInt()} درجة. وقف، حط على P، وخل المحرك شغال ليبرد.")
                it >= 105 -> out += Alert("atf", Severity.WATCH,
                    "Transmission hot: ${it.toInt()}°C. Slow down, avoid soft sand climbs.",
                    "حرارة القير مرتفعة: ${it.toInt()} درجة. خفف واترك الطلعات الرملية.")
            }
        }
        d.oil?.let {
            when {
                it >= 135 -> out += Alert("oil", Severity.STOP,
                    "Oil overheating: ${it.toInt()}°C. Stop and let the engine cool.",
                    "زيت المحرك حار جداً: ${it.toInt()} درجة. وقف وخل المحرك يبرد.")
                it >= 125 -> out += Alert("oil", Severity.WATCH,
                    "Oil hot: ${it.toInt()}°C.", "حرارة الزيت مرتفعة: ${it.toInt()} درجة.")
            }
        }
        d.voltage?.let {
            when {
                running && it < 12.8 -> out += Alert("volt", Severity.WATCH,
                    "Battery not charging (%.1f V). Check alternator and belt.".format(it),
                    "البطارية ما تشحن (%.1f فولت). افحص الدينمو والسير.".format(it))
                running && it > 15.2 -> out += Alert("volt", Severity.WATCH,
                    "Charging voltage too high (%.1f V).".format(it),
                    "جهد الشحن مرتفع (%.1f فولت).".format(it))
                !running && it < 12.0 -> out += Alert("volt", Severity.WATCH,
                    "Weak battery (%.1f V).".format(it), "البطارية ضعيفة (%.1f فولت).".format(it))
            }
        }
        listOfNotNull(d.ltftB1?.let { 1 to it }, d.ltftB2?.let { 2 to it }).forEach { (bank, v) ->
            if (v > 15 || v < -15) out += Alert("trim$bank", Severity.WATCH,
                "Fuel trim bank $bank is %+.0f%%. Possible ${if (v > 0) "air leak or weak fuel pump" else "leaking injector"}.".format(v),
                "تعديل الوقود في الجهة $bank %+.0f%%. احتمال ${if (v > 0) "تهريب هواء أو ضعف طرمبة البنزين" else "تهريب في البخاخات"}.".format(v))
        }
        d.fuelLevel?.let {
            if (it < 12) out += Alert("fuel", Severity.WATCH,
                "Low fuel: ${it.toInt()}%.", "البنزين قليل: ${it.toInt()}٪.")
        }
        d.speed?.let {
            if (speedLimit > 0 && it > speedLimit) out += Alert("speed", Severity.WATCH,
                "Speed ${it.toInt()} km/h, over your limit of $speedLimit.",
                "السرعة ${it.toInt()} كم/س، فوق الحد $speedLimit.")
        }
        return out
    }
}
