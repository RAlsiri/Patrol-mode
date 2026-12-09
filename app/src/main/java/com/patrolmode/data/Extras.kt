package com.patrolmode.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Where the car was parked: saved by itself when the car is switched off, or by hand. */
data class ParkSpot(val lat: Double, val lon: Double, val time: Long, val auto: Boolean)

/** Reminder by date (registration, insurance, tyres, battery, or your own). date = 0 means not set yet. */
data class DateReminder(val id: String, val en: String, val ar: String, val date: Long = 0, val custom: Boolean = false) {
    /** Whole days until the date (negative = overdue), or null if not set. */
    fun daysLeft(now: Long = System.currentTimeMillis()): Int? {
        if (date == 0L) return null
        val day = 86_400_000L
        val tz = java.util.TimeZone.getDefault()
        return (((date + tz.getOffset(date)) / day) - ((now + tz.getOffset(now)) / day)).toInt()
    }

    companion object {
        /** Warn from this many days before. */
        const val WARN_DAYS = 30
        val defaults = listOf(
            DateReminder("mulkiya", "Registration (mulkiya) renewal", "تجديد الملكية"),
            DateReminder("insurance", "Insurance expiry", "انتهاء التأمين"),
            DateReminder("tyres", "Replace tyres (about 5 years from the date on the tyre)", "تبديل التواير (تقريباً 5 سنين من تاريخ التاير)"),
            DateReminder("battery", "Battery check / replace (2–3 years in UAE heat)", "فحص أو تبديل البطارية (سنتين لثلاث مع الحر)"),
        )
    }
}

/** A speed camera the owner added (there is no official public list). */
data class SpeedCamera(val lat: Double, val lon: Double, val limit: Int)

/** Small JSON store for the extras. */
class ExtrasStore(context: Context) {
    private val p = context.getSharedPreferences("extras", Context.MODE_PRIVATE)

    var parking: ParkSpot?
        get() = runCatching {
            p.getString("park", null)?.let { JSONObject(it) }?.let { ParkSpot(it.getDouble("a"), it.getDouble("o"), it.getLong("t"), it.optBoolean("auto")) }
        }.getOrNull()
        set(v) = p.edit().putString("park", v?.let { JSONObject().put("a", it.lat).put("o", it.lon).put("t", it.time).put("auto", it.auto).toString() }).apply()

    fun reminders(): List<DateReminder> {
        val saved = runCatching {
            val a = JSONArray(p.getString("rem", "[]"))
            (0 until a.length()).map { a.getJSONObject(it) }.map {
                DateReminder(it.getString("id"), it.getString("en"), it.getString("ar"), it.optLong("d"), it.optBoolean("c"))
            }
        }.getOrDefault(emptyList())
        // Built-in ones keep their current wording; only the date is stored.
        val builtIn = DateReminder.defaults.map { d -> saved.firstOrNull { it.id == d.id }?.let { d.copy(date = it.date) } ?: d }
        return builtIn + saved.filter { it.custom }
    }

    fun saveReminders(list: List<DateReminder>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("id", it.id).put("en", it.en).put("ar", it.ar).put("d", it.date).put("c", it.custom)) }
        p.edit().putString("rem", a.toString()).apply()
    }

    /** Last day (epoch day) a reminder was announced, so it speaks at most once a day. */
    fun lastNotified(id: String) = p.getLong("n_$id", -1)
    fun setNotified(id: String, day: Long) = p.edit().putLong("n_$id", day).apply()

    fun cameras(): List<SpeedCamera> = runCatching {
        val a = JSONArray(p.getString("cams", "[]"))
        (0 until a.length()).map { a.getJSONObject(it) }.map { SpeedCamera(it.getDouble("a"), it.getDouble("o"), it.getInt("l")) }
    }.getOrDefault(emptyList())

    fun saveCameras(list: List<SpeedCamera>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("a", it.lat).put("o", it.lon).put("l", it.limit)) }
        p.edit().putString("cams", a.toString()).apply()
    }

    var cameraAlerts: Boolean
        get() = p.getBoolean("camAlerts", true)
        set(v) = p.edit().putBoolean("camAlerts", v).apply()

    var cameraDistance: Int
        get() = p.getInt("camDist", 500)
        set(v) = p.edit().putInt("camDist", v).apply()
}

/** Pure logic for camera alerts, so it can be tested. */
object CameraAlert {
    /**
     * The camera to announce now, if any: within [distance] m and, when moving, roughly ahead
     * (within 50° of the driving direction), so cameras on the opposite side are skipped.
     */
    fun ahead(cams: List<SpeedCamera>, lat: Double, lon: Double, heading: Double?, distance: Int): Pair<SpeedCamera, Double>? =
        cams.mapNotNull { c ->
            val d = Geo.distance(lat, lon, c.lat, c.lon)
            if (d > distance) return@mapNotNull null
            if (heading != null && d > 60) {
                val diff = Math.abs(((Geo.bearing(lat, lon, c.lat, c.lon) - heading + 540) % 360) - 180)
                if (diff > 50) return@mapNotNull null
            }
            c to d
        }.minByOrNull { it.second }
}
