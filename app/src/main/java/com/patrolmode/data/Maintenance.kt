package com.patrolmode.data

/**
 * Service items. Intervals are suggested defaults for hot/dusty (severe) use;
 * the owner should check the Nissan service booklet and edit them in the app.
 */
data class ServiceItem(
    val id: String,
    val en: String,
    val ar: String,
    val intervalKm: Int,
    val lastDoneKm: Int = 0,
) {
    fun dueAtKm(): Int = lastDoneKm + intervalKm
    fun remainingKm(odometer: Int): Int = dueAtKm() - odometer
}

object Maintenance {
    val defaults = listOf(
        ServiceItem("oil", "Engine oil + filter", "زيت المحرك + الفلتر", 5000),
        ServiceItem("air", "Air filter (check often in dust)", "فلتر الهوا (شيّك عليه وايد مع الغبار)", 10000),
        ServiceItem("cabin", "A/C cabin filter", "فلتر الكنديشن", 10000),
        ServiceItem("rotate", "Tyre rotation", "تدوير التواير", 10000),
        ServiceItem("brake", "Brake pads and fluid check", "فحص فحمات البريك وزيت البريك", 20000),
        ServiceItem("atf", "Transmission fluid (ATF)", "زيت الجير (ATF)", 40000),
        ServiceItem("diff", "Front/rear differential and transfer oil", "زيت الدفرنس الأمامي والخلفي والترانسفير", 40000),
        ServiceItem("coolant", "Coolant", "ماء الرديتر (كولانت)", 60000),
        ServiceItem("plugs", "Spark plugs (8)", "البواجي (8)", 100000),
    )
}
