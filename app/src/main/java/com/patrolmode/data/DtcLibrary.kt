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
 * plus common Nissan-specific codes. Each code maps to a repair guide (DtcGuide).
 * Unknown codes fall back to a category description; "Ask Claude" covers those.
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
        // --- more generic codes seen on the Y62 ---
        DtcInfo("P0014", "Exhaust camshaft timing over-advanced (Bank 1)", "توقيت عمود الكامات للعادم متقدم أكثر من اللازم (الجهة 1)", W),
        DtcInfo("P0024", "Exhaust camshaft timing over-advanced (Bank 2)", "توقيت عمود الكامات للعادم متقدم أكثر من اللازم (الجهة 2)", W),
        DtcInfo("P0031", "A/F sensor heater circuit low (Bank 1)", "سخان حساس الأكسجين إشارته منخفضة (الجهة 1)", W),
        DtcInfo("P0032", "A/F sensor heater circuit high (Bank 1)", "سخان حساس الأكسجين إشارته عالية (الجهة 1)", W),
        DtcInfo("P0051", "A/F sensor heater circuit low (Bank 2)", "سخان حساس الأكسجين إشارته منخفضة (الجهة 2)", W),
        DtcInfo("P0052", "A/F sensor heater circuit high (Bank 2)", "سخان حساس الأكسجين إشارته عالية (الجهة 2)", W),
        DtcInfo("P0116", "Coolant temperature sensor range/performance", "حساس حرارة الماي يعطي قراءات مب منطقية", W),
        DtcInfo("P0139", "Rear O2 sensor slow response (Bank 1)", "حساس الأكسجين الخلفي بطيء (الجهة 1)", W),
        DtcInfo("P0159", "Rear O2 sensor slow response (Bank 2)", "حساس الأكسجين الخلفي بطيء (الجهة 2)", W),
        DtcInfo("P0222", "Throttle position sensor B low", "حساس بوابة الهوا B إشارته منخفضة", S),
        DtcInfo("P0223", "Throttle position sensor B high", "حساس بوابة الهوا B إشارته عالية", S),
        DtcInfo("P0441", "EVAP incorrect purge flow", "تدفق أبخرة البترول مب صحيح (بلف الـPurge)", W),
        DtcInfo("P0443", "EVAP purge valve circuit", "دائرة بلف الـPurge لأبخرة البترول", W),
        DtcInfo("P0446", "EVAP vent control circuit", "دائرة بلف التهوية لأبخرة البترول", W),
        DtcInfo("P0460", "Fuel level sensor circuit", "دائرة حساس مستوى البترول", W),
        DtcInfo("P0505", "Idle air control system", "نظام التحكم بالدوران على الوقوف", W),
        DtcInfo("P0605", "Engine computer internal error (ROM)", "خطأ داخلي في كمبيوتر المكينة", W),
        DtcInfo("P0710", "Transmission fluid temperature sensor circuit", "دائرة حساس حرارة زيت الجير", W),
        DtcInfo("P0711", "Transmission fluid temperature sensor range", "حساس حرارة زيت الجير يعطي قراءات مب منطقية", W),
        DtcInfo("P0717", "Transmission turbine speed sensor: no signal", "حساس سرعة دخول الجير ما يعطي إشارة", W),
        DtcInfo("P0725", "Engine speed input to transmission", "إشارة دوران المكينة للجير", W),
        DtcInfo("P0731", "Gear 1 incorrect ratio", "نسبة الجير الأول مب صحيحة", S),
        DtcInfo("P0732", "Gear 2 incorrect ratio", "نسبة الجير الثاني مب صحيحة", S),
        DtcInfo("P0733", "Gear 3 incorrect ratio", "نسبة الجير الثالث مب صحيحة", S),
        DtcInfo("P0734", "Gear 4 incorrect ratio", "نسبة الجير الرابع مب صحيحة", S),
        DtcInfo("P0735", "Gear 5 incorrect ratio", "نسبة الجير الخامس مب صحيحة", S),
        DtcInfo("P0745", "Transmission pressure control solenoid", "سولونويد التحكم بضغط الجير", W),
        DtcInfo("P0750", "Shift solenoid A", "سولونويد التبديل A", W),
        DtcInfo("P0755", "Shift solenoid B", "سولونويد التبديل B", W),
        DtcInfo("P0760", "Shift solenoid C", "سولونويد التبديل C", W),
        DtcInfo("P0765", "Shift solenoid D", "سولونويد التبديل D", W),
        DtcInfo("P0770", "Shift solenoid E", "سولونويد التبديل E", W),
        DtcInfo("P0841", "Transmission fluid pressure sensor range", "حساس ضغط زيت الجير يعطي قراءات مب منطقية", W),
        DtcInfo("P0850", "Park/neutral switch", "سويتش الـP/N في الجير", W),
        DtcInfo("P2A00", "A/F sensor 1 range/performance (Bank 1)", "حساس الأكسجين الأمامي أداؤه مب طبيعي (الجهة 1)", W),
        DtcInfo("P2A03", "A/F sensor 1 range/performance (Bank 2)", "حساس الأكسجين الأمامي أداؤه مب طبيعي (الجهة 2)", W),
        // --- Nissan-specific ---
        DtcInfo("P1610", "Nissan immobilizer (NATS): key system fault", "نظام مفتاح نيسان (NATS): خلل في نظام المفتاح", W),
        DtcInfo("P1611", "Nissan immobilizer (NATS): engine computer / key system mismatch", "نظام مفتاح نيسان (NATS): كمبيوتر المكينة ونظام المفتاح مب متفاهمين", W),
        DtcInfo("P1612", "Nissan immobilizer (NATS): communication fault", "نظام مفتاح نيسان (NATS): خلل في الاتصال", W),
        DtcInfo("P1614", "Nissan immobilizer (NATS): key not recognised", "نظام مفتاح نيسان (NATS): المفتاح مب معروف", W),
        DtcInfo("P1615", "Nissan immobilizer (NATS): key ID fault", "نظام مفتاح نيسان (NATS): خلل في رقم المفتاح", W),
        DtcInfo("U1000", "Nissan CAN communication line fault", "خلل في خط اتصال الـCAN (نيسان)", W),
        DtcInfo("U1001", "Nissan CAN communication fault", "خلل في اتصال الـCAN (نيسان)", W),
        DtcInfo("C1101", "ABS: rear right wheel sensor", "الـABS: حساس الكفر الخلفي اليمين", W),
        DtcInfo("C1102", "ABS: rear left wheel sensor", "الـABS: حساس الكفر الخلفي اليسار", W),
        DtcInfo("C1103", "ABS: front right wheel sensor", "الـABS: حساس الكفر الأمامي اليمين", W),
        DtcInfo("C1104", "ABS: front left wheel sensor", "الـABS: حساس الكفر الأمامي اليسار", W),
    ).associateBy { it.code }

    /** Which repair guide applies to a code. */
    fun family(code: String): Fam {
        val c = code.uppercase()
        return when (c) {
            in setOf("P0300", "P0301", "P0302", "P0303", "P0304", "P0305", "P0306", "P0307", "P0308") -> Fam.MISFIRE
            "P0171", "P0174" -> Fam.LEAN
            "P0172", "P0175" -> Fam.RICH
            "P0420", "P0430" -> Fam.CATALYST
            "P0440", "P0441", "P0442", "P0443", "P0446", "P0455", "P0456" -> Fam.EVAP
            "P0130", "P0150", "P0031", "P0032", "P0051", "P0052", "P0139", "P0159", "P2A00", "P2A03" -> Fam.O2
            "P0101", "P0102", "P0103" -> Fam.MAF
            "P0113" -> Fam.IAT
            "P0116", "P0117", "P0118" -> Fam.ECT
            "P0125", "P0128" -> Fam.THERMOSTAT
            "P0217" -> Fam.OVERHEAT
            "P0218" -> Fam.ATF_HOT
            "P0011", "P0021", "P0014", "P0024" -> Fam.CAM_TIMING
            "P0325", "P0330" -> Fam.KNOCK
            "P0335" -> Fam.CRANK
            "P0340", "P0345" -> Fam.CAM_SENSOR
            "P0524" -> Fam.OIL_LOW
            "P0520" -> Fam.OIL_SENSOR
            "P0562" -> Fam.VOLT_LOW
            "P0563" -> Fam.VOLT_HIGH
            "P0603", "P0605" -> Fam.ECU_MEMORY
            "P2101", "P2135", "P2138", "P0222", "P0223" -> Fam.THROTTLE
            "P0505", "P0506", "P0507" -> Fam.IDLE
            "P0500" -> Fam.SPEED_SENSOR
            "P0460" -> Fam.FUEL_LEVEL
            "U0100", "U0101", "U1000", "U1001" -> Fam.COMMS
            in setOf("P1610", "P1611", "P1612", "P1613", "P1614", "P1615") -> Fam.IMMOBILIZER
            "C1101", "C1102", "C1103", "C1104" -> Fam.ABS_WHEEL
            else -> if (c.length == 5 && c[0] == 'P' && c[1] == '0' && c[2] == '7') Fam.TRANSMISSION
                else if (c.startsWith("P08")) Fam.TRANSMISSION
                else Fam.GENERIC
        }
    }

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
