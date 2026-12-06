package com.patrolmode.data

enum class Severity { OK, WATCH, STOP }

data class DtcInfo(
    val code: String,
    val en: String,
    val ar: String,
    val severity: Severity,
)

/**
 * Offline fault-code library: generic SAE codes common on the Y62 / VK56VD.
 * Manufacturer-specific codes (P1xxx etc.) fall back to a category description;
 * use "Ask Claude" for those.
 */
object DtcLibrary {
    private val W = Severity.WATCH
    private val S = Severity.STOP

    private val codes: Map<String, DtcInfo> = listOf(
        DtcInfo("P0011", "Intake camshaft timing over-advanced (Bank 1)", "توقيت عمود الكامات للسحب متقدم أكثر من اللازم (الجهة 1)", W),
        DtcInfo("P0021", "Intake camshaft timing over-advanced (Bank 2)", "توقيت عمود الكامات للسحب متقدم أكثر من اللازم (الجهة 2)", W),
        DtcInfo("P0101", "Mass air flow (MAF) sensor range/performance", "حساس كمية الهواء (MAF) يعطي قراءات غير منطقية", W),
        DtcInfo("P0102", "Mass air flow (MAF) sensor low input", "إشارة حساس كمية الهواء (MAF) منخفضة", W),
        DtcInfo("P0103", "Mass air flow (MAF) sensor high input", "إشارة حساس كمية الهواء (MAF) مرتفعة", W),
        DtcInfo("P0113", "Intake air temperature sensor high input", "إشارة حساس حرارة هواء السحب مرتفعة", W),
        DtcInfo("P0117", "Engine coolant temperature sensor low input", "إشارة حساس حرارة ماء الرديتر منخفضة", W),
        DtcInfo("P0118", "Engine coolant temperature sensor high input", "إشارة حساس حرارة ماء الرديتر مرتفعة", W),
        DtcInfo("P0125", "Coolant temperature too low for closed-loop fuel control", "حرارة المحرك لا تصل للدرجة المطلوبة للتحكم بالوقود", W),
        DtcInfo("P0128", "Coolant thermostat: temperature below regulating temperature", "البلف الحراري (الثرموستات) لا يصل للحرارة المطلوبة - غالباً عالق مفتوح", W),
        DtcInfo("P0130", "O2 sensor circuit (Bank 1 Sensor 1)", "دائرة حساس الأكسجين (الجهة 1 - الحساس 1)", W),
        DtcInfo("P0150", "O2 sensor circuit (Bank 2 Sensor 1)", "دائرة حساس الأكسجين (الجهة 2 - الحساس 1)", W),
        DtcInfo("P0171", "System too lean (Bank 1)", "خليط الوقود فجير - هواء زائد (الجهة 1)", W),
        DtcInfo("P0172", "System too rich (Bank 1)", "خليط الوقود غني - وقود زائد (الجهة 1)", W),
        DtcInfo("P0174", "System too lean (Bank 2)", "خليط الوقود فجير - هواء زائد (الجهة 2)", W),
        DtcInfo("P0175", "System too rich (Bank 2)", "خليط الوقود غني - وقود زائد (الجهة 2)", W),
        DtcInfo("P0217", "Engine over-temperature condition", "ارتفاع خطير في حرارة المحرك", S),
        DtcInfo("P0218", "Transmission fluid over-temperature condition", "ارتفاع خطير في حرارة زيت الجير", S),
        DtcInfo("P0300", "Random/multiple cylinder misfire detected", "تقطيع (احتراق غير منتظم) في عدة سلندرات", W),
        DtcInfo("P0301", "Cylinder 1 misfire detected", "تقطيع في السلندر 1", W),
        DtcInfo("P0302", "Cylinder 2 misfire detected", "تقطيع في السلندر 2", W),
        DtcInfo("P0303", "Cylinder 3 misfire detected", "تقطيع في السلندر 3", W),
        DtcInfo("P0304", "Cylinder 4 misfire detected", "تقطيع في السلندر 4", W),
        DtcInfo("P0305", "Cylinder 5 misfire detected", "تقطيع في السلندر 5", W),
        DtcInfo("P0306", "Cylinder 6 misfire detected", "تقطيع في السلندر 6", W),
        DtcInfo("P0307", "Cylinder 7 misfire detected", "تقطيع في السلندر 7", W),
        DtcInfo("P0308", "Cylinder 8 misfire detected", "تقطيع في السلندر 8", W),
        DtcInfo("P0325", "Knock sensor 1 circuit (Bank 1)", "دائرة حساس الطرق (النوك) - الجهة 1", W),
        DtcInfo("P0330", "Knock sensor 2 circuit (Bank 2)", "دائرة حساس الطرق (النوك) - الجهة 2", W),
        DtcInfo("P0335", "Crankshaft position sensor A circuit", "دائرة حساس عمود الكرنك - ممكن المكينة تطفّي", S),
        DtcInfo("P0340", "Camshaft position sensor A circuit (Bank 1)", "دائرة حساس عمود الكامات (الجهة 1)", W),
        DtcInfo("P0345", "Camshaft position sensor A circuit (Bank 2)", "دائرة حساس عمود الكامات (الجهة 2)", W),
        DtcInfo("P0420", "Catalyst system efficiency below threshold (Bank 1)", "كفاءة دبة التلوث (الكتلايزر) ضعيفة (الجهة 1)", W),
        DtcInfo("P0430", "Catalyst system efficiency below threshold (Bank 2)", "كفاءة دبة التلوث (الكتلايزر) ضعيفة (الجهة 2)", W),
        DtcInfo("P0440", "Evaporative emission system malfunction", "خلل في نظام أبخرة الوقود (EVAP)", W),
        DtcInfo("P0442", "EVAP system small leak detected", "تهريب صغير في نظام أبخرة الوقود", W),
        DtcInfo("P0455", "EVAP system large leak detected (check fuel cap)", "تهريب كبير في نظام أبخرة الوقود - افحص غطا تانكي البترول", W),
        DtcInfo("P0456", "EVAP system very small leak detected", "تهريب صغير جداً في نظام أبخرة الوقود - غالباً غطا تانكي البترول", W),
        DtcInfo("P0500", "Vehicle speed sensor malfunction", "خلل في حساس السرعة", W),
        DtcInfo("P0506", "Idle speed lower than expected", "دوران المحرك على الوقوف أقل من الطبيعي", W),
        DtcInfo("P0507", "Idle speed higher than expected", "دوران المحرك على الوقوف أعلى من الطبيعي", W),
        DtcInfo("P0520", "Engine oil pressure sensor/switch circuit", "دائرة حساس ضغط الزيت", W),
        DtcInfo("P0524", "Engine oil pressure too low", "ضغط زيت المحرك منخفض جداً", S),
        DtcInfo("P0562", "System voltage low", "جهد الكهرباء منخفض - افحص البطارية والدينمو", W),
        DtcInfo("P0563", "System voltage high", "جهد الكهرباء مرتفع - افحص الدينمو (منظم الشحن)", W),
        DtcInfo("P0603", "Internal control module keep-alive memory (KAM) error", "خطأ في ذاكرة كمبيوتر المحرك - غالباً بعد فصل البطارية", W),
        DtcInfo("P0700", "Transmission control system malfunction (TCM has its own codes)", "خلل في نظام التحكم بالجير - كمبيوتر الجير مسجل أعطال", W),
        DtcInfo("P0715", "Transmission input/turbine speed sensor circuit", "دائرة حساس سرعة دخول الجير", W),
        DtcInfo("P0720", "Transmission output speed sensor circuit", "دائرة حساس سرعة خروج الجير", W),
        DtcInfo("P0730", "Incorrect gear ratio", "نسبة التروس غير صحيحة - انزلاق في الجير", S),
        DtcInfo("P0740", "Torque converter clutch circuit malfunction", "خلل في دائرة قابض محول العزم (التورك كونفرتر)", W),
        DtcInfo("P0744", "Torque converter clutch circuit intermittent", "خلل متقطع في قابض محول العزم", W),
        DtcInfo("P2101", "Throttle actuator control motor circuit range/performance", "خلل في محرك بوابة الهواء (الثروتل) - قد تدخل السيارة وضع الطوارئ", S),
        DtcInfo("P2135", "Throttle position sensor A/B voltage correlation", "عدم تطابق حساسات بوابة الهواء - قد تدخل السيارة وضع الطوارئ", S),
        DtcInfo("P2138", "Accelerator pedal position sensor D/E voltage correlation", "عدم تطابق حساسات دعّاسة البترول", S),
        DtcInfo("U0100", "Lost communication with engine control module", "انقطاع الاتصال مع كمبيوتر المحرك", S),
        DtcInfo("U0101", "Lost communication with transmission control module", "انقطاع الاتصال مع كمبيوتر الجير", S),
    ).associateBy { it.code }

    fun lookup(code: String): DtcInfo =
        codes[code.uppercase()] ?: fallback(code.uppercase())

    private fun fallback(code: String): DtcInfo {
        val (en, ar) = when {
            code.length < 5 -> "Unknown code" to "كود غير معروف"
            code[0] == 'C' -> "Chassis system (brakes/ABS, suspension, steering)" to "نظام الشاصي (البريك/ABS، التعليق، التوجيه)"
            code[0] == 'B' -> "Body system (airbags, A/C, lights, locks)" to "نظام الهيكل (الإيرباق، الكنديشن، الأضواء، الأقفال)"
            code[0] == 'U' -> "Network/communication between control modules" to "شبكة الاتصال بين كمبيوترات السيارة"
            code[1] == '1' || code[1] == '3' -> "Nissan-specific code" to "كود خاص بنيسان"
            else -> when (code[2]) {
                '1', '2' -> "Fuel and air metering" to "نظام الوقود والهواء"
                '3' -> "Ignition system or misfire" to "نظام الإشعال أو التقطيع"
                '4' -> "Emission controls" to "نظام التحكم بالانبعاثات"
                '5' -> "Speed, idle control or auxiliary inputs" to "السرعة والدوران على الوقوف"
                '6' -> "Engine computer or its outputs" to "كمبيوتر المحرك ومخارجه"
                '7', '8', '9' -> "Transmission" to "ناقل الحركة (الجير)"
                else -> "Powertrain" to "نظام الدفع"
            }
        }
        // Unknown airbag/ABS/transmission faults deserve attention.
        return DtcInfo(code, "$en — details: tap Ask Claude", "$ar — للتفاصيل اضغط اسأل Claude", Severity.WATCH)
    }
}
