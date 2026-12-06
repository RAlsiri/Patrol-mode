package com.patrolmode.data

/** Where the job is normally done. */
enum class Workshop(val en: String, val ar: String) {
    DIY("You can check it yourself first", "تقدر تشيّك عليها بروحك أول"),
    ANY("Any good workshop", "أي كراج زين"),
    SPECIALIST("Patrol / Nissan specialist workshop", "كراج متخصص في الباترول / نيسان"),
    DEALER("Nissan dealer (needs Nissan CONSULT computer)", "وكالة نيسان (يبالها كمبيوتر نيسان CONSULT)"),
    TRANSMISSION("Transmission (gearbox) specialist or Nissan dealer", "كراج متخصص جيرات أو وكالة نيسان"),
    ELECTRICIAN("Auto electrician", "كهربائي سيارات"),
    TOW("Do not drive – call recovery (tow truck)", "لا تسوقها – اتصل على ريكفري (سطحة)"),
}

/**
 * Offline repair guide for a family of fault codes on the Y62 / VK56VD.
 * Costs are rough AED ranges (parts + labour, independent workshop to dealer) and vary a lot;
 * they are a starting point for asking for quotes, not a price list.
 */
data class Guide(
    val causesEn: List<String>,
    val causesAr: List<String>,
    val doEn: List<String>,
    val doAr: List<String>,
    val driveEn: String,
    val driveAr: String,
    val workshop: Workshop,
    val costMin: Int,
    val costMax: Int,
)

enum class Fam { MISFIRE, LEAN, RICH, CATALYST, EVAP, O2, MAF, IAT, ECT, THERMOSTAT, OVERHEAT, ATF_HOT,
    CAM_TIMING, KNOCK, CRANK, CAM_SENSOR, OIL_LOW, OIL_SENSOR, VOLT_LOW, VOLT_HIGH, ECU_MEMORY,
    TRANSMISSION, THROTTLE, IDLE, SPEED_SENSOR, COMMS, IMMOBILIZER, ABS_WHEEL, FUEL_LEVEL, GENERIC }

object DtcGuide {

    private fun g(
        causesEn: List<String>, causesAr: List<String>, doEn: List<String>, doAr: List<String>,
        driveEn: String, driveAr: String, w: Workshop, min: Int, max: Int,
    ) = Guide(causesEn, causesAr, doEn, doAr, driveEn, driveAr, w, min, max)

    val guides: Map<Fam, Guide> = mapOf(
        Fam.MISFIRE to g(
            listOf("Worn spark plugs (VK56 plugs are usually changed around 100,000 km)", "Weak ignition coil on that cylinder", "Dirty or leaking injector", "Air (vacuum) leak", "Poor or wrong fuel"),
            listOf("البواجي خربانة (بواجي VK56 عادةً تتبدل تقريباً كل 100,000 كم)", "الكويل (ملف الإشعال) ضعيف في هالسلندر", "بخاخ وسخ أو يهرّب", "تهريب هوا", "بترول مب زين أو مب النوع الصح"),
            listOf("If the check-engine light FLASHES: slow down and stop safely – unburnt fuel can destroy the catalytic converters", "One cylinder: swap its coil with the next cylinder, clear codes, and see if the misfire moves – if it moves, the coil is bad", "Check when the spark plugs were last changed", "Fill up with fresh fuel of the right grade"),
            listOf("لو ليت المكينة يرمش (يطفّي ويشغّل): خفّف ووقّف بأمان – البترول اللي ما يحترق يخرّب دبات التلوث", "لو سلندر واحد: بدّل الكويل حقه ويّا السلندر اللي جنبه، امسح الأكواد، وشوف لو التقطيع ينتقل – لو انتقل يعني الكويل خربان", "شيّك متى آخر مرة تبدّلت البواجي", "عبّي بترول جديد من النوع الصح"),
            "Drive gently and short distances only. Flashing light = stop.", "سوق على هونك ومسافات قصيرة بس. لو الليت يرمش = وقّف.",
            Workshop.SPECIALIST, 300, 1800,
        ),
        Fam.LEAN to g(
            listOf("Air leak after the air-flow sensor (cracked intake hose, loose clamp, PCV hose)", "Dirty air-flow (MAF) sensor", "Weak fuel pump or clogged fuel filter", "One bank only: air leak on that side of the engine"),
            listOf("تهريب هوا بعد حساس الهوا (لي السحب مشقوق، كلبس مرخي، لي الـPCV)", "حساس الهوا (MAF) وسخ", "طرمبة البترول ضعيفة أو فلتر البترول مسدود", "لو جهة وحدة بس: تهريب هوا في هذيك الجهة من المكينة"),
            listOf("Check the big rubber intake hose and its clamps for cracks", "Clean the MAF sensor with MAF cleaner spray only (never touch the wire)", "Watch 'Fuel mix' on the dashboard: both sides high = MAF or fuel pump; one side = leak on that side"),
            listOf("شيّك لي السحب المطاط الكبير والكلبسات لو فيها شق", "نظّف حساس الهوا ببخاخ منظف MAF بس (لا تلمس السلك)", "شوف 'خلطة البترول' في الرئيسية: الجهتين عالية = حساس الهوا أو الطرمبة؛ جهة وحدة = تهريب في هذيك الجهة"),
            "OK to drive. Fix within 1–2 weeks to avoid engine damage.", "عادي تسوق. صلّحها خلال أسبوع أو أسبوعين عشان ما تتضرر المكينة.",
            Workshop.ANY, 50, 1500,
        ),
        Fam.RICH to g(
            listOf("Leaking injector", "Faulty air/fuel (A/F) sensor", "Very dirty air filter", "Fuel pressure too high"),
            listOf("بخاخ يهرّب", "حساس الأكسجين (A/F) خربان", "فلتر الهوا وسخ وايد", "ضغط البترول عالي"),
            listOf("Check and replace the air filter (very common with UAE dust)", "Clean the MAF sensor", "Look for fuel smell or black smoke"),
            listOf("شيّك فلتر الهوا وبدّله (وايد يصير مع غبار الإمارات)", "نظّف حساس الهوا", "شوف لو فيه ريحة بترول أو دخان أسود"),
            "OK to drive short term. Fuel use will be higher.", "عادي تسوق لفترة قصيرة. استهلاك البترول بيزيد.",
            Workshop.ANY, 100, 1500,
        ),
        Fam.CATALYST to g(
            listOf("Catalytic converter worn out", "Rear oxygen sensor faulty", "Exhaust leak", "Old misfires damaged the converter"),
            listOf("دبة التلوث (الكتلايزر) ضعفت", "حساس الأكسجين الخلفي خربان", "تهريب في الاكزوز", "تقطيع قديم خرّب الدبة"),
            listOf("Fix any misfire or fuel-mix codes FIRST – they cause this code", "Have the rear O2 sensor tested before buying a converter (much cheaper)", "Check the exhaust for leaks or noise"),
            listOf("صلّح أي كود تقطيع أو خلطة بترول أول – هي اللي تسبب هالكود", "خلهم يفحصون حساس الأكسجين الخلفي قبل لا تشتري دبة (أرخص وايد)", "شيّك الاكزوز لو فيه تهريب أو صوت"),
            "OK to drive. Fix before the yearly registration test.", "عادي تسوق. صلّحها قبل الفحص السنوي للتسجيل.",
            Workshop.SPECIALIST, 400, 7000,
        ),
        Fam.EVAP to g(
            listOf("Fuel cap loose or its seal worn (most common)", "Cracked EVAP hose", "Purge or vent valve faulty"),
            listOf("غطا تانكي البترول مرخي أو المطاط حقه خربان (أكثر سبب)", "لي أبخرة البترول مشقوق", "بلف الـPurge أو الـVent خربان"),
            listOf("Tighten the fuel cap until it clicks; check the rubber seal", "Clear the code and drive 2–3 days – if it does not return, it was the cap", "If it returns: workshop smoke test finds the leak"),
            listOf("سكّر غطا التانكي لين يطقطق؛ شيّك المطاط حقه", "امسح الكود وسوق يومين ثلاث – لو ما رجع، كان الغطا", "لو رجع: الكراج يسوي فحص دخان (Smoke test) ويحصّل التهريب"),
            "Safe to drive.", "عادي تسوق، ما فيها خطر.",
            Workshop.DIY, 0, 600,
        ),
        Fam.O2 to g(
            listOf("Oxygen / air-fuel sensor aged", "Damaged wiring or connector (heat, sand)", "Exhaust leak near the sensor"),
            listOf("حساس الأكسجين قدم", "السلك أو الفيش خربان (من الحر والرمل)", "تهريب اكزوز قريب من الحساس"),
            listOf("Check the sensor wiring and plug for melting or damage", "Replace the sensor on the bank shown in the code"),
            listOf("شيّك سلك الحساس والفيش لو ذايب أو خربان", "بدّل الحساس في الجهة اللي في الكود"),
            "OK to drive. Fuel use may rise. Fix within a few weeks.", "عادي تسوق. يمكن يزيد الاستهلاك. صلّحها خلال كم أسبوع.",
            Workshop.ANY, 300, 900,
        ),
        Fam.MAF to g(
            listOf("Dirty air-flow (MAF) sensor", "Air leak after the sensor", "Connector loose or corroded", "Sensor failed"),
            listOf("حساس الهوا (MAF) وسخ", "تهريب هوا بعد الحساس", "الفيش مرخي أو مصدّي", "الحساس خربان"),
            listOf("Clean the MAF with MAF cleaner spray", "Check the air filter and intake hose", "Unplug and re-plug the sensor connector"),
            listOf("نظّف حساس الهوا ببخاخ منظف MAF", "شيّك فلتر الهوا ولي السحب", "فك فيش الحساس ورجّعه زين"),
            "OK to drive gently.", "عادي تسوق على هونك.",
            Workshop.DIY, 50, 1200,
        ),
        Fam.IAT to g(
            listOf("Intake air temperature sensor (built into the MAF)", "Connector unplugged or damaged"),
            listOf("حساس حرارة هوا السحب (داخل حساس الهوا MAF)", "الفيش مفكوك أو خربان"),
            listOf("Check the MAF connector", "Compare 'Intake air' on the dashboard with outside temperature"),
            listOf("شيّك فيش حساس الهوا", "قارن 'هواء السحب' في الرئيسية ويّا حرارة الجو"),
            "Safe to drive.", "عادي تسوق.",
            Workshop.ANY, 50, 1200,
        ),
        Fam.ECT to g(
            listOf("Coolant temperature sensor faulty", "Damaged wiring", "Low coolant"),
            listOf("حساس حرارة الماي (الكولانت) خربان", "السلك خربان", "الكولانت ناقص"),
            listOf("With the engine COLD, check the coolant level", "Compare the app's engine temperature with the dashboard gauge"),
            listOf("والمكينة باردة، شيّك مستوى الكولانت", "قارن حرارة المكينة في التطبيق ويّا عداد الطبلون"),
            "Drive carefully and watch the temperature gauge.", "سوق بحذر وعينك على عداد الحرارة.",
            Workshop.ANY, 150, 450,
        ),
        Fam.THERMOSTAT to g(
            listOf("Thermostat stuck open", "Low coolant", "Coolant temperature sensor"),
            listOf("البلف الحراري (الثرموستات) عالق مفتوح", "الكولانت ناقص", "حساس حرارة الماي"),
            listOf("Check coolant level when cold", "Watch engine temp: if it stays below about 80°C on the highway, the thermostat is stuck open"),
            listOf("شيّك الكولانت والمكينة باردة", "شوف حرارة المكينة: لو تظل تحت 80 تقريباً على الشارع، الثرموستات عالق مفتوح"),
            "OK to drive. Fuel use is higher until fixed.", "عادي تسوق. الاستهلاك يزيد لين تصلّحها.",
            Workshop.ANY, 300, 800,
        ),
        Fam.OVERHEAT to g(
            listOf("Low coolant / leak", "Radiator blocked by dust and sand (common in UAE)", "Cooling fan or fan clutch", "Water pump", "Thermostat stuck closed"),
            listOf("الكولانت ناقص أو فيه تهريب", "الرديتر مسدود من الغبار والرمل (وايد يصير في الإمارات)", "المروحة أو كلتش المروحة", "طرمبة الماي", "الثرموستات عالق مسكّر"),
            listOf("Pull over safely, turn A/C OFF", "Let it idle: if temperature drops, drive slowly to a workshop; if not, switch off", "NEVER open the radiator cap hot", "When cold, check coolant level and look for leaks"),
            listOf("وقّف على صوب بأمان، بنّد الكنديشن", "خلها شغّالة: لو الحرارة نزلت سوق على هونك للكراج؛ لو ما نزلت طفّها", "لا تفتح غطا الرديتر وهو حامي أبداً", "لما تبرد، شيّك الكولانت وشوف لو فيه تهريب"),
            "STOP. Driving hot can destroy the engine.", "وقّف. السواقة والمكينة حامية تخرّبها.",
            Workshop.TOW, 200, 3000,
        ),
        Fam.ATF_HOT to g(
            listOf("Heavy load: soft sand, towing, steep dunes in a high gear", "Old or low gearbox oil (ATF)", "Transmission cooler blocked by dust"),
            listOf("حمل ثقيل: رمل ناعم، سحب، طعوس عالية بجير عالي", "زيت الجير (ATF) قديم أو ناقص", "مبرّد الجير مسدود من الغبار"),
            listOf("Stop, put it in P and let the engine idle 5–10 minutes to cool the gearbox", "In soft sand use 4L instead of 4H", "Book a gearbox oil service"),
            listOf("وقّف، حطها على P، وخل المكينة شغّالة 5–10 دقايق لين يبرد الجير", "في الرمل الناعم استخدم 4L بدال 4H", "احجز تبديل زيت الجير"),
            "STOP and cool down before continuing.", "وقّف وخله يبرد قبل لا تكمّل.",
            Workshop.TRANSMISSION, 600, 2500,
        ),
        Fam.CAM_TIMING to g(
            listOf("Low or dirty engine oil (most common)", "Valve timing (VVT) solenoid", "Timing chain stretched (higher mileage)"),
            listOf("زيت المكينة ناقص أو وسخ (أكثر سبب)", "سولونويد التوقيت (VVT)", "سلسلة التوقيت مرتخية (لو الممشى عالي)"),
            listOf("Check the engine oil level and colour; change oil if due", "If it returns after an oil change: VVT solenoid check"),
            listOf("شيّك مستوى زيت المكينة ولونه؛ بدّله لو حان وقته", "لو رجع بعد تبديل الزيت: يفحصون سولونويد التوقيت"),
            "Drive gently. Do not ignore – it can lead to chain damage.", "سوق على هونك. لا تهملها – ممكن تخرّب السلسلة.",
            Workshop.SPECIALIST, 200, 9000,
        ),
        Fam.KNOCK to g(
            listOf("Knock sensor or its wiring (on the VK56 they sit under the intake manifold – labour heavy)", "Wrong fuel grade"),
            listOf("حساس النوك أو سلكه (في VK56 تحت مانيفولد السحب – شغلها وايد)", "نوع البترول مب الصح"),
            listOf("Use the fuel grade written inside the fuel cap", "Workshop checks wiring before replacing sensors"),
            listOf("استخدم نوع البترول المكتوب داخل غطا التانكي", "الكراج يشيّك السلك قبل لا يبدّل الحساسات"),
            "OK to drive gently; power may be lower.", "عادي تسوق على هونك؛ يمكن القوة تكون أقل.",
            Workshop.SPECIALIST, 800, 2500,
        ),
        Fam.CRANK to g(
            listOf("Crankshaft position sensor", "Wiring or connector"),
            listOf("حساس عمود الكرنك", "السلك أو الفيش"),
            listOf("Avoid long trips – the engine can cut out while driving", "Replace the sensor; check the connector"),
            listOf("لا تطلع مشاوير طويلة – المكينة ممكن تطفي وانت تسوق", "بدّل الحساس؛ شيّك الفيش"),
            "Risky: the engine may stall or not start.", "فيها خطر: المكينة ممكن تطفي أو ما تشتغل.",
            Workshop.ANY, 250, 800,
        ),
        Fam.CAM_SENSOR to g(
            listOf("Camshaft position sensor", "Wiring or connector", "Low engine oil"),
            listOf("حساس عمود الكامات", "السلك أو الفيش", "زيت المكينة ناقص"),
            listOf("Check engine oil level", "Replace the sensor on the bank shown"),
            listOf("شيّك زيت المكينة", "بدّل الحساس في الجهة اللي في الكود"),
            "Drive gently; starting may be slow.", "سوق على هونك؛ يمكن التشغيل يتأخر.",
            Workshop.ANY, 200, 700,
        ),
        Fam.OIL_LOW to g(
            listOf("Engine oil very low or leaking", "Oil pump / pickup problem", "Faulty sensor (less likely – assume real until checked)"),
            listOf("زيت المكينة ناقص وايد أو يهرّب", "مشكلة في طرمبة الزيت", "الحساس خربان (أقل احتمال – اعتبرها حقيقية لين تتأكد)"),
            listOf("Switch the engine OFF now", "Wait 5 minutes and check the oil dipstick", "If low: top up with the correct oil. If the level is fine: do NOT start it – tow it"),
            listOf("طفّ المكينة الحين", "انتظر 5 دقايق وشيّك عصا الزيت", "لو ناقص: زوّده بالزيت الصح. لو المستوى زين: لا تشغّلها – سطحة"),
            "STOP immediately. Low oil pressure destroys the engine in minutes.", "وقّف فوراً. ضغط الزيت القليل يخرّب المكينة في دقايق.",
            Workshop.TOW, 0, 5000,
        ),
        Fam.OIL_SENSOR to g(
            listOf("Oil pressure sensor or its wiring"),
            listOf("حساس ضغط الزيت أو سلكه"),
            listOf("Check the oil level to be safe", "Replace the sensor"),
            listOf("شيّك مستوى الزيت عشان تتطمّن", "بدّل الحساس"),
            "OK to drive if the oil level is good.", "عادي تسوق لو مستوى الزيت زين.",
            Workshop.ANY, 150, 450,
        ),
        Fam.VOLT_LOW to g(
            listOf("Weak battery (UAE heat usually kills batteries in 2–3 years)", "Alternator not charging", "Loose or corroded terminals", "Worn drive belt"),
            listOf("البطارية ضعيفة (حر الإمارات عادةً يخرّب البطارية في سنتين ثلاث)", "الداينمو ما يشحن", "أطراف البطارية مرخية أو مصدّية", "السير قديم"),
            listOf("Check the battery terminals are tight and clean", "Look at 'Battery' on the dashboard: engine running should be about 13.8–14.6 V", "Most battery shops test the battery and alternator for free"),
            listOf("شيّك أطراف البطارية مشدودة ونظيفة", "شوف 'البطارية' في الرئيسية: والمكينة شغّالة لازم تكون تقريباً 13.8–14.6 فولت", "أغلب محلات البطاريات يفحصون البطارية والداينمو ببلاش"),
            "OK to drive, but you may not be able to restart.", "عادي تسوق، بس يمكن ما تشتغل لو طفّيتها.",
            Workshop.DIY, 400, 2500,
        ),
        Fam.VOLT_HIGH to g(
            listOf("Alternator voltage regulator faulty"),
            listOf("منظم الشحن في الداينمو خربان"),
            listOf("Check 'Battery' on the dashboard: over 15.2 V with the engine running confirms it"),
            listOf("شوف 'البطارية' في الرئيسية: فوق 15.2 فولت والمكينة شغّالة يأكد المشكلة"),
            "Fix soon – high voltage damages the battery and electronics.", "صلّحها قريب – الشحن العالي يخرّب البطارية والكهرباء.",
            Workshop.ELECTRICIAN, 900, 2500,
        ),
        Fam.ECU_MEMORY to g(
            listOf("Battery was disconnected or went flat"),
            listOf("البطارية انفكّت أو فضت"),
            listOf("Clear the code and watch – usually it does not return"),
            listOf("امسح الكود وراقب – عادةً ما يرجع"),
            "Safe to drive.", "عادي تسوق.",
            Workshop.DIY, 0, 0,
        ),
        Fam.TRANSMISSION to g(
            listOf("Old or low gearbox oil (ATF)", "Shift solenoid or valve body", "Speed or temperature sensor", "Gearbox computer (TCM)"),
            listOf("زيت الجير (ATF) قديم أو ناقص", "سولونويد التبديل أو الـValve body", "حساس السرعة أو الحرارة", "كمبيوتر الجير (TCM)"),
            listOf("Avoid hard acceleration and sand until checked", "The gearbox has its own codes: a dealer or transmission specialist reads them with Nissan CONSULT", "Ask when the gearbox oil was last changed"),
            listOf("خفّف من الدعس القوي والرمل لين يتشيّك", "الجير له أكواد خاصة: الوكالة أو كراج الجيرات يقرونها بكمبيوتر نيسان CONSULT", "اسأل متى آخر مرة تبدّل زيت الجير"),
            "Drive gently to a workshop. If it slips or will not shift, stop.", "سوق على هونك للكراج. لو الجير يزلق أو ما يبدّل، وقّف.",
            Workshop.TRANSMISSION, 600, 12000,
        ),
        Fam.THROTTLE to g(
            listOf("Dirty or faulty electronic throttle body", "Accelerator pedal sensor", "Wiring or connector"),
            listOf("بوابة الهوا (الثروتل) وسخة أو خربانة", "حساس دعّاسة البترول", "السلك أو الفيش"),
            listOf("The car may go into limp mode (low power): stop, switch off for 1 minute and restart", "Throttle body cleaning + Nissan idle relearn often fixes it"),
            listOf("السيارة ممكن تدخل وضع الطوارئ (قوة قليلة): وقّف، طفّها دقيقة وشغّلها", "تنظيف بوابة الهوا + برمجة الدوران (Idle relearn) غالباً تحلها"),
            "Limited power – drive carefully to a workshop.", "القوة محدودة – سوق بحذر للكراج.",
            Workshop.SPECIALIST, 150, 2500,
        ),
        Fam.IDLE to g(
            listOf("Dirty throttle body", "Air leak", "Idle relearn needed after battery or throttle work"),
            listOf("بوابة الهوا وسخة", "تهريب هوا", "يبالها برمجة دوران بعد البطارية أو تنظيف الثروتل"),
            listOf("Throttle body cleaning and idle relearn"),
            listOf("تنظيف بوابة الهوا وبرمجة الدوران"),
            "Safe to drive.", "عادي تسوق.",
            Workshop.ANY, 150, 600,
        ),
        Fam.SPEED_SENSOR to g(
            listOf("Wheel speed sensor dirty or damaged (mud, sand)", "Wiring"),
            listOf("حساس سرعة الكفر وسخ أو خربان (طين، رمل)", "السلك"),
            listOf("After desert trips, clean around the wheel sensors", "Speedometer and gear shifts may act strange until fixed"),
            listOf("بعد طلعات البر نظّف حوالين حساسات الكفرات", "عداد السرعة والتبديل ممكن يتلخبطون لين تصلّحها"),
            "Drive carefully.", "سوق بحذر.",
            Workshop.ANY, 250, 700,
        ),
        Fam.COMMS to g(
            listOf("Weak battery (low voltage confuses the computers)", "Loose connector or damaged CAN wiring", "A control module failing"),
            listOf("البطارية ضعيفة (الجهد القليل يلخبط الكمبيوترات)", "فيش مرخي أو سلك الـCAN خربان", "كمبيوتر من كمبيوترات السيارة خربان"),
            listOf("Check battery voltage first", "Think about recent work or accessories installed (lights, alarms, radios)"),
            listOf("شيّك جهد البطارية أول", "تذكّر لو ركّبت شي جديد مؤخراً (ليتات، إنذار، مسجل)"),
            "Drive carefully; warning lights may come on.", "سوق بحذر؛ ممكن تشتغل ليتات تحذير.",
            Workshop.DEALER, 0, 3000,
        ),
        Fam.IMMOBILIZER to g(
            listOf("Key chip or Intelligent Key battery", "Key antenna", "Communication between the key system and engine computer"),
            listOf("شريحة المفتاح أو بطارية الريموت", "أنتينا المفتاح", "الاتصال بين نظام المفتاح وكمبيوتر المكينة"),
            listOf("Try your spare key", "Replace the key fob battery (usually CR2032)"),
            listOf("جرّب المفتاح الاحتياط", "بدّل بطارية الريموت (عادةً CR2032)"),
            "The car may not start.", "السيارة ممكن ما تشتغل.",
            Workshop.DEALER, 20, 2000,
        ),
        Fam.ABS_WHEEL to g(
            listOf("Wheel speed sensor dirty or damaged (mud, sand)", "Wiring to that wheel", "Damaged tone ring"),
            listOf("حساس سرعة الكفر وسخ أو خربان (طين، رمل)", "سلك هالكفر", "حلقة الحساس خربانة"),
            listOf("Clean around the sensor of that wheel", "Normal brakes still work, but ABS and VDC are off"),
            listOf("نظّف حوالين حساس هالكفر", "البريك العادي شغّال، بس الـABS والـVDC مبندين"),
            "OK to drive carefully – no ABS in emergency braking.", "عادي تسوق بحذر – ما شي ABS لو دعست بريك قوي.",
            Workshop.ANY, 250, 900,
        ),
        Fam.FUEL_LEVEL to g(
            listOf("Fuel level sender in the tank", "Wiring"),
            listOf("عوامة البترول داخل التانكي", "السلك"),
            listOf("Use the trip meter to know when to refuel until fixed"),
            listOf("استخدم عداد الرحلة عشان تعرف متى تعبّي لين تصلّحها"),
            "Safe to drive – but the fuel gauge may be wrong.", "عادي تسوق – بس عداد البترول ممكن يكون غلط.",
            Workshop.ANY, 400, 1500,
        ),
        Fam.GENERIC to g(
            listOf("This code is not in the offline library yet"),
            listOf("هالكود مب موجود في المكتبة بعد"),
            listOf("Tap 'Ask Claude' for the exact causes and steps", "A workshop can read more detail with a Nissan computer"),
            listOf("اضغط 'اسأل Claude' عشان تعرف الأسباب والخطوات بالضبط", "الكراج يقدر يقرا تفاصيل أكثر بكمبيوتر نيسان"),
            "If the car drives normally, it is usually OK to drive to a workshop.", "لو السيارة تمشي طبيعي، عادةً عادي تسوقها للكراج.",
            Workshop.SPECIALIST, 0, 0,
        ),
    )

    fun forCode(code: String): Guide = guides.getValue(DtcLibrary.family(code))

    /** When to fix it, from severity and family. */
    fun whenEn(s: Severity, f: Fam) = when {
        s == Severity.STOP -> "Now – stop safely"
        f in setOf(Fam.EVAP, Fam.ECU_MEMORY, Fam.IAT, Fam.FUEL_LEVEL, Fam.IDLE) -> "At your next service"
        f in setOf(Fam.CATALYST, Fam.O2, Fam.THERMOSTAT, Fam.KNOCK) -> "Within a few weeks"
        else -> "This week"
    }

    fun whenAr(s: Severity, f: Fam) = when {
        s == Severity.STOP -> "الحين – وقّف بأمان"
        f in setOf(Fam.EVAP, Fam.ECU_MEMORY, Fam.IAT, Fam.FUEL_LEVEL, Fam.IDLE) -> "في الصيانة الجاية"
        f in setOf(Fam.CATALYST, Fam.O2, Fam.THERMOSTAT, Fam.KNOCK) -> "خلال كم أسبوع"
        else -> "هالأسبوع"
    }
}
