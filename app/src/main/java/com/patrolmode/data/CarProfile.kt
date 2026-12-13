package com.patrolmode.data

/**
 * This Patrol, from its door-frame labels. The chassis number (VIN) is NOT kept here:
 * it stays only on the phone (Settings → My car) and is never sent anywhere.
 */
object CarProfile {
    const val MODEL_EN = "Nissan Patrol Y62 (GCC spec)"
    const val MODEL_AR = "نيسان باترول Y62 (مواصفات خليجية)"
    const val BUILT = "2014/04"
    const val COUNTRY_EN = "Japan"
    const val COUNTRY_AR = "اليابان"
    const val TYPE_EN = "Multi-purpose passenger car"
    const val TYPE_AR = "سيارة ركوب متعددة الأغراض"
    const val ENGINE = "VK56VD 5.6L V8"
    const val GEARBOX_EN = "7-speed automatic, 4WD"
    const val GEARBOX_AR = "جير أوتوماتيك 7 سرعات، دفع رباعي"
    const val TIRE_SIZE = "275/60R20 115H"
    /** Door sticker: front and rear 2.4 kg/cm² = 35 psi. */
    const val TIRE_PSI = 35f
    const val TIRE_KG_CM2 = 2.4
}
