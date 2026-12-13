package com.patrolmode.data

import android.content.Context
import com.patrolmode.obd.CustomPid

class Settings(context: Context) {
    private val p = context.getSharedPreferences("patrol", Context.MODE_PRIVATE)

    var arabic: Boolean
        get() = p.getBoolean("arabic", true)
        set(v) = p.edit().putBoolean("arabic", v).apply()

    var adapterAddress: String?
        get() = p.getString("adapter", null)
        set(v) = p.edit().putString("adapter", v).apply()

    var adapterName: String?
        get() = p.getString("adapterName", null)
        set(v) = p.edit().putString("adapterName", v).apply()

    var speedLimit: Int
        get() = p.getInt("speedLimit", 140)
        set(v) = p.edit().putInt("speedLimit", v).apply()

    /** Manual AED per litre, used when auto price is off or before the first update. */
    var fuelPrice: Float
        get() = p.getFloat("fuelPrice", 3.28f)
        set(v) = p.edit().putFloat("fuelPrice", v).apply()

    var fuelGrade: FuelGrade
        get() = runCatching { FuelGrade.valueOf(p.getString("fuelGrade", "SUPER_98")!!) }.getOrDefault(FuelGrade.SUPER_98)
        set(v) = p.edit().putString("fuelGrade", v.name).apply()

    /** Use the official monthly price instead of a manual one. */
    var fuelPriceAuto: Boolean
        get() = p.getBoolean("fuelAuto", true)
        set(v) = p.edit().putBoolean("fuelAuto", v).apply()

    var fuelPricesFetchedAt: Long
        get() = p.getLong("fuelFetchedAt", 0)
        set(v) = p.edit().putLong("fuelFetchedAt", v).apply()

    fun officialPrice(g: FuelGrade): Float? = p.getFloat("fuel_${g.name}", -1f).takeIf { it > 0 }

    fun saveOfficialPrices(prices: Map<FuelGrade, Double>) {
        val e = p.edit()
        prices.forEach { (g, v) -> e.putFloat("fuel_${g.name}", v.toFloat()) }
        e.putLong("fuelFetchedAt", System.currentTimeMillis()).apply()
    }

    /** The price used for trip cost. */
    val effectiveFuelPrice: Float
        get() = (if (fuelPriceAuto) officialPrice(fuelGrade) else null) ?: fuelPrice

    var prayerAlerts: Boolean
        get() = p.getBoolean("prayerAlerts", true)
        set(v) = p.edit().putBoolean("prayerAlerts", v).apply()

    /** Recommended pressures (PSI) from the sticker on the driver's door frame. */
    /** Chassis number typed by the owner. Kept on this phone only; never sent anywhere. */
    var vin: String
        get() = p.getString("vin", "") ?: ""
        set(v) = p.edit().putString("vin", v).apply()

    var tireFront: Float
        get() = p.getFloat("tireFront", CarProfile.TIRE_PSI)
        set(v) = p.edit().putFloat("tireFront", v).apply()

    var tireRear: Float
        get() = p.getFloat("tireRear", CarProfile.TIRE_PSI)
        set(v) = p.edit().putFloat("tireRear", v).apply()

    /** Show bar instead of PSI. */
    var tireUnitBar: Boolean
        get() = p.getBoolean("tireBar", false)
        set(v) = p.edit().putBoolean("tireBar", v).apply()

    /** Tyres deliberately lowered for sand: no low-pressure warnings, but warn on speed. */
    /** Keep waiting in the background and connect + scan by itself each time the car starts. */
    var autoWatch: Boolean
        get() = p.getBoolean("autoWatch", true)
        set(v) = p.edit().putBoolean("autoWatch", v).apply()

    /** Optional: the car's own Bluetooth (radio / hands-free). When the phone joins it, the app wakes up. */
    var carBtAddress: String?
        get() = p.getString("carBt", null)
        set(v) = p.edit().putString("carBt", v).apply()

    var carBtName: String?
        get() = p.getString("carBtName", null)
        set(v) = p.edit().putString("carBtName", v).apply()

    var sandMode: Boolean
        get() = p.getBoolean("sandMode", false)
        set(v) = p.edit().putBoolean("sandMode", v).apply()

    var tirePid: com.patrolmode.obd.TireConfig
        get() = com.patrolmode.obd.TireConfig(
            header = p.getString("tpmsHeader", "")!!,
            command = p.getString("tpmsCommand", "")!!,
            bytes = p.getString("tpmsBytes", "0,1,2,3")!!.split(",").mapNotNull { it.trim().toIntOrNull() }.let { if (it.size == 4) it else listOf(0, 1, 2, 3) },
            scale = p.getFloat("tpmsScale", 1f).toDouble(),
            offset = p.getFloat("tpmsOffset", 0f).toDouble(),
        )
        set(v) = p.edit().putString("tpmsHeader", v.header).putString("tpmsCommand", v.command)
            .putString("tpmsBytes", v.bytes.joinToString(",")).putFloat("tpmsScale", v.scale.toFloat())
            .putFloat("tpmsOffset", v.offset.toFloat()).apply()

    var voiceAlerts: Boolean
        get() = p.getBoolean("voice", true)
        set(v) = p.edit().putBoolean("voice", v).apply()

    /** Odometer the owner entered (or the car reported), and the app's km counter at that moment. */
    var odometer: Int
        get() = p.getInt("odometer", 0)
        set(v) = p.edit().putInt("odometer", v).apply()

    var odometerAtKm: Float
        get() = p.getFloat("odometerAtKm", 0f)
        set(v) = p.edit().putFloat("odometerAtKm", v).apply()

    var atfPid: CustomPid
        get() = CustomPid(
            header = p.getString("atfHeader", "7E1")!!,
            command = p.getString("atfCommand", "")!!,
            byteIndex = p.getInt("atfByte", 0),
            scale = p.getFloat("atfScale", 1f).toDouble(),
            offset = p.getFloat("atfOffset", -40f).toDouble(),
        )
        set(v) = p.edit()
            .putString("atfHeader", v.header).putString("atfCommand", v.command)
            .putInt("atfByte", v.byteIndex).putFloat("atfScale", v.scale.toFloat())
            .putFloat("atfOffset", v.offset.toFloat()).apply()

    /** Theme: "auto" (day theme from sunrise to maghrib), "dark" or "light". */
    var themeMode: String
        get() = p.getString("themeMode", "auto") ?: "auto"
        set(v) = p.edit().putString("themeMode", v).apply()
    var darkTheme: String
        get() = p.getString("darkTheme", "GOLD") ?: "GOLD"
        set(v) = p.edit().putString("darkTheme", v).apply()
    var lightTheme: String
        get() = p.getString("lightTheme", "SAND") ?: "SAND"
        set(v) = p.edit().putString("lightTheme", v).apply()

    /** One-time clean-up of data the demo saved in older versions. */
    var demoDataCleaned: Boolean
        get() = p.getBoolean("demoCleaned1", false)
        set(v) = p.edit().putBoolean("demoCleaned1", v).apply()

    /** Best performance results (0 = none yet). */
    var bestT100: Float
        get() = p.getFloat("best100", 0f)
        set(v) = p.edit().putFloat("best100", v).apply()
    var bestQuarter: Float
        get() = p.getFloat("bestQ", 0f)
        set(v) = p.edit().putFloat("bestQ", v).apply()
    var bestQuarterSpeed: Float
        get() = p.getFloat("bestQS", 0f)
        set(v) = p.edit().putFloat("bestQS", v).apply()
    var bestWheelHp: Float
        get() = p.getFloat("bestHp", 0f)
        set(v) = p.edit().putFloat("bestHp", v).apply()

    fun savedTrips(): List<SavedTrip> = runCatching {
        val a = org.json.JSONArray(p.getString("trips", "[]"))
        (0 until a.length()).map { i ->
            a.getJSONObject(i).let { o ->
                SavedTrip(o.getLong("s"), o.getLong("e"), o.getDouble("k"), o.getDouble("l"), o.getDouble("c"), o.getDouble("m"))
            }
        }
    }.getOrDefault(emptyList())

    fun saveTrips(list: List<SavedTrip>) {
        val a = org.json.JSONArray()
        list.forEach {
            a.put(org.json.JSONObject().put("s", it.start).put("e", it.end).put("k", it.km)
                .put("l", it.litres).put("c", it.costAed).put("m", it.maxSpeed))
        }
        p.edit().putString("trips", a.toString()).apply()
    }

    fun serviceItems(): List<ServiceItem> = Maintenance.defaults.map {
        it.copy(
            intervalKm = p.getInt("svc_int_${it.id}", it.intervalKm),
            lastDoneKm = p.getInt("svc_last_${it.id}", 0),
        )
    }

    fun saveService(item: ServiceItem) = p.edit()
        .putInt("svc_int_${item.id}", item.intervalKm)
        .putInt("svc_last_${item.id}", item.lastDoneKm).apply()
}

data class SavedTrip(
    val start: Long,
    val end: Long,
    val km: Double,
    val litres: Double,
    val costAed: Double,
    val maxSpeed: Double,
)
