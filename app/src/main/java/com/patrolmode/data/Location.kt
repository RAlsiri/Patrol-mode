package com.patrolmode.data

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Phone GPS. Satellite positioning works with no internet, so prayer times and the
 * back-to-start arrow keep working in the desert. (The car's own GPS is not available
 * over OBD-II.)
 */
class LocationTracker(context: Context) : LocationListener {
    private val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val prefs = context.getSharedPreferences("location", Context.MODE_PRIVATE)
    private val _location = MutableStateFlow<Location?>(null)
    val location: StateFlow<Location?> = _location.asStateFlow()
    private var running = false

    /** Last fix saved from a previous run, so prayer times show instantly. */
    val lastSaved: Pair<Double, Double>?
        get() = if (prefs.contains("lat")) prefs.getFloat("lat", 0f).toDouble() to prefs.getFloat("lon", 0f).toDouble() else null

    @SuppressLint("MissingPermission") // caller checks permission
    fun start() {
        if (running) return
        running = true
        listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).forEach { p ->
            runCatching {
                lm.getLastKnownLocation(p)?.let { if (_location.value == null) onLocationChanged(it) }
                lm.requestLocationUpdates(p, 2000L, 5f, this, Looper.getMainLooper())
            }
        }
    }

    fun stop() {
        running = false
        lm.removeUpdates(this)
    }

    override fun onLocationChanged(l: Location) {
        val cur = _location.value
        // Prefer GPS; accept network only when no recent GPS fix.
        if (cur != null && l.provider == LocationManager.NETWORK_PROVIDER &&
            cur.provider == LocationManager.GPS_PROVIDER && l.time - cur.time < 30_000) return
        _location.value = l
        prefs.edit().putFloat("lat", l.latitude.toFloat()).putFloat("lon", l.longitude.toFloat()).apply()
    }

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}
}

data class Place(val name: String, val lat: Double, val lon: Double)

class Places(context: Context) {
    private val p = context.getSharedPreferences("places", Context.MODE_PRIVATE)

    fun load(): List<Place> = runCatching {
        val a = JSONArray(p.getString("list", "[]"))
        (0 until a.length()).map { a.getJSONObject(it).let { o -> Place(o.getString("n"), o.getDouble("a"), o.getDouble("o")) } }
    }.getOrDefault(emptyList())

    fun save(list: List<Place>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("n", it.name).put("a", it.lat).put("o", it.lon)) }
        p.edit().putString("list", a.toString()).apply()
    }

    var startPoint: Place?
        get() = if (p.contains("sLat")) Place("start", p.getFloat("sLat", 0f).toDouble(), p.getFloat("sLon", 0f).toDouble()) else null
        set(v) {
            if (v == null) p.edit().remove("sLat").remove("sLon").apply()
            else p.edit().putFloat("sLat", v.lat.toFloat()).putFloat("sLon", v.lon.toFloat()).apply()
        }
}

/** Opens Google Maps or Waze. Both use their own offline data when there is no signal. */
object Navigator {
    const val GOOGLE_MAPS = "com.google.android.apps.maps"
    const val WAZE = "com.waze"

    fun installed(context: Context, pkg: String) =
        context.packageManager.getLaunchIntentForPackage(pkg) != null

    fun googleMaps(context: Context, place: Place?) {
        val i = if (place == null) context.packageManager.getLaunchIntentForPackage(GOOGLE_MAPS)
        else Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${place.lat},${place.lon}")).setPackage(GOOGLE_MAPS)
        launch(context, i, "https://play.google.com/store/apps/details?id=$GOOGLE_MAPS")
    }

    fun waze(context: Context, place: Place?) {
        val i = if (place == null) context.packageManager.getLaunchIntentForPackage(WAZE)
        else Intent(Intent.ACTION_VIEW, Uri.parse("https://waze.com/ul?ll=${place.lat},${place.lon}&navigate=yes")).setPackage(WAZE)
        launch(context, i, "https://play.google.com/store/apps/details?id=$WAZE")
    }

    private fun launch(context: Context, i: Intent?, store: String) {
        try {
            context.startActivity((i ?: Intent(Intent.ACTION_VIEW, Uri.parse(store))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(store)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

/** Keeps the recorded trail and an imported route on the phone (survives app restarts). */
class TrailStore(private val context: Context) {
    private val trailFile get() = java.io.File(context.filesDir, "trail.csv")
    private val routeFile get() = java.io.File(context.filesDir, "route.csv")
    private val p = context.getSharedPreferences("trail", Context.MODE_PRIVATE)

    var recording: Boolean
        get() = p.getBoolean("rec", false)
        set(v) = p.edit().putBoolean("rec", v).apply()

    var routeName: String?
        get() = p.getString("routeName", null)
        set(v) = p.edit().putString("routeName", v).apply()

    private fun read(f: java.io.File): List<TrackPoint> = runCatching {
        if (!f.exists()) return emptyList()
        f.readLines().mapNotNull { l ->
            val c = l.split(',')
            if (c.size < 2) null else TrackPoint(c[0].toDouble(), c[1].toDouble(), c.getOrNull(2)?.toLongOrNull() ?: 0)
        }
    }.getOrDefault(emptyList())

    private fun write(f: java.io.File, list: List<TrackPoint>) =
        f.writeText(list.joinToString("\n") { "%.6f,%.6f,%d".format(java.util.Locale.US, it.lat, it.lon, it.t) })

    fun loadTrail() = read(trailFile)
    fun appendTrail(pt: TrackPoint) = runCatching {
        trailFile.appendText((if (trailFile.exists() && trailFile.length() > 0) "\n" else "") +
            "%.6f,%.6f,%d".format(java.util.Locale.US, pt.lat, pt.lon, pt.t))
    }
    fun clearTrail() { trailFile.delete() }

    fun loadRoute() = read(routeFile)
    fun saveRoute(list: List<TrackPoint>) = write(routeFile, list)
    fun clearRoute() { routeFile.delete(); routeName = null }
}
