package com.patrolmode.data

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class TrackPoint(val lat: Double, val lon: Double, val t: Long = 0)

/** Plain geometry, no Android, so it can be unit tested. Works fully offline. */
object Geo {
    private const val R = 6_371_000.0

    fun distance(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
        val dLat = Math.toRadians(bLat - aLat)
        val dLon = Math.toRadians(bLon - aLon)
        val h = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(aLat)) * cos(Math.toRadians(bLat)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * R * atan2(sqrt(h), sqrt(1 - h))
    }

    fun distance(a: TrackPoint, b: TrackPoint) = distance(a.lat, a.lon, b.lat, b.lon)

    /** Compass bearing from a to b, 0 = north, clockwise, 0..360. */
    fun bearing(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
        val p1 = Math.toRadians(aLat); val p2 = Math.toRadians(bLat)
        val dl = Math.toRadians(bLon - aLon)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return (Math.toDegrees(atan2(y, x)) + 360) % 360
    }

    fun length(points: List<TrackPoint>): Double = points.zipWithNext { a, b -> distance(a, b) }.sum()

    /** 24.4539° → 24°27'14.0"N, the format read out to rescue or other drivers. */
    fun dms(value: Double, isLat: Boolean): String {
        val hemi = if (isLat) (if (value >= 0) "N" else "S") else (if (value >= 0) "E" else "W")
        val a = abs(value)
        val d = a.toInt()
        val mFull = (a - d) * 60
        val m = mFull.toInt()
        val s = (mFull - m) * 60
        return "%d°%02d'%04.1f\"%s".format(java.util.Locale.US, d, m, s, hemi)
    }

    fun distanceText(m: Double, arabic: Boolean): String =
        if (m >= 1000) "%.1f %s".format(m / 1000, if (arabic) "كم" else "km") else "${m.roundToInt()} ${if (arabic) "م" else "m"}"
}

/**
 * Follows a recorded line of points: back along your own tracks to the start
 * ([forward] = false) or along an imported route to its end ([forward] = true).
 * Aims at a point a little ahead on the line, so you stay on tracks that are known to be drivable.
 */
object TrailGuide {
    data class Step(
        /** Point to drive to now. */
        val target: TrackPoint,
        /** Straight-line distance from you to the nearest point of the line. */
        val offTrack: Double,
        /** Distance left along the line to its end (start of your trail, or end of the route). */
        val remaining: Double,
        val arrived: Boolean,
    )

    const val LOOK_AHEAD_M = 80.0
    const val OFF_TRACK_M = 150.0
    const val ARRIVED_M = 40.0

    fun step(line: List<TrackPoint>, lat: Double, lon: Double, forward: Boolean): Step? {
        if (line.isEmpty()) return null
        val pts = if (forward) line else line.asReversed()
        // Nearest point on the line.
        var best = 0
        var bestD = Double.MAX_VALUE
        pts.forEachIndexed { i, p ->
            val d = Geo.distance(lat, lon, p.lat, p.lon)
            if (d < bestD) { bestD = d; best = i }
        }
        val end = pts.last()
        val toEnd = Geo.distance(lat, lon, end.lat, end.lon)
        if (toEnd <= ARRIVED_M) return Step(end, bestD, toEnd, true)
        // Walk forward along the line from the nearest point until LOOK_AHEAD_M is covered.
        var i = best
        var ahead = 0.0
        while (i < pts.lastIndex && ahead < LOOK_AHEAD_M) {
            ahead += Geo.distance(pts[i], pts[i + 1]); i++
        }
        // If you are well off the line, first go back to the nearest point of it.
        val target = if (bestD > OFF_TRACK_M) pts[best] else pts[i]
        var remaining = bestD
        for (k in best until pts.lastIndex) remaining += Geo.distance(pts[k], pts[k + 1])
        return Step(target, bestD, remaining, false)
    }
}

/** Records the trail: one point every [minMeters], ignoring poor GPS fixes. */
object TrailRecorder {
    const val MIN_METERS = 15.0
    const val MAX_ACCURACY_M = 40f
    const val MAX_POINTS = 20_000

    fun shouldAdd(last: TrackPoint?, lat: Double, lon: Double, accuracy: Float?): Boolean {
        if (accuracy != null && accuracy > MAX_ACCURACY_M) return false
        return last == null || Geo.distance(last.lat, last.lon, lat, lon) >= MIN_METERS
    }
}

/** GPX: the standard file desert GPS devices, apps and clubs use to share routes. */
object Gpx {
    data class Data(val name: String?, val track: List<TrackPoint>, val waypoints: List<Place>)

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    fun write(name: String, track: List<TrackPoint>, waypoints: List<Place>): String = buildString {
        val iso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US)
            .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        append("<gpx version=\"1.1\" creator=\"Patrol Mode\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        waypoints.forEach { w ->
            append("  <wpt lat=\"%.6f\" lon=\"%.6f\"><name>%s</name></wpt>\n".format(java.util.Locale.US, w.lat, w.lon, esc(w.name)))
        }
        append("  <trk><name>${esc(name)}</name><trkseg>\n")
        track.forEach { p ->
            append("    <trkpt lat=\"%.6f\" lon=\"%.6f\">".format(java.util.Locale.US, p.lat, p.lon))
            if (p.t > 0) append("<time>${iso.format(java.util.Date(p.t))}</time>")
            append("</trkpt>\n")
        }
        append("  </trkseg></trk>\n</gpx>\n")
    }

    private val pointTag = Regex("""<(trkpt|rtept|wpt)\b([^>]*?)(/>|>(.*?)</\1>)""", RegexOption.DOT_MATCHES_ALL)
    private val latAttr = Regex("""\blat\s*=\s*["']([-0-9.]+)["']""")
    private val lonAttr = Regex("""\blon\s*=\s*["']([-0-9.]+)["']""")
    private val nameTag = Regex("""<name>(.*?)</name>""", RegexOption.DOT_MATCHES_ALL)

    private fun unesc(s: String) = s.replace("<![CDATA[", "").replace("]]>", "")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&amp;", "&").trim()

    /** Reads tracks (trkpt), routes (rtept) and waypoints (wpt). Returns null if nothing usable is found. */
    fun parse(xml: String): Data? {
        val track = mutableListOf<TrackPoint>()
        val wpts = mutableListOf<Place>()
        pointTag.findAll(xml).forEach { m ->
            val attrs = m.groupValues[2]
            val lat = latAttr.find(attrs)?.groupValues?.get(1)?.toDoubleOrNull() ?: return@forEach
            val lon = lonAttr.find(attrs)?.groupValues?.get(1)?.toDoubleOrNull() ?: return@forEach
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return@forEach
            if (m.groupValues[1] == "wpt") {
                val n = nameTag.find(m.groupValues[4])?.groupValues?.get(1)?.let(::unesc)
                wpts += Place(n?.takeIf { it.isNotBlank() } ?: "WPT ${wpts.size + 1}", lat, lon)
            } else track += TrackPoint(lat, lon)
        }
        if (track.isEmpty() && wpts.isEmpty()) return null
        // The first <name> outside a point is the file/track name.
        val name = nameTag.find(xml.replace(pointTag, ""))?.groupValues?.get(1)?.let(::unesc)
        return Data(name, track, wpts)
    }
}
