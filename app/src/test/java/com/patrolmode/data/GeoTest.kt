package com.patrolmode.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoTest {
    @Test fun distanceAndBearing() {
        // Abu Dhabi to Dubai, about 120–130 km, roughly north-east
        val d = Geo.distance(24.4539, 54.3773, 25.2048, 55.2708)
        assertTrue(d in 115_000.0..130_000.0)
        val b = Geo.bearing(24.4539, 54.3773, 25.2048, 55.2708)
        assertTrue(b in 40.0..55.0)
        assertEquals(0.0, Geo.bearing(24.0, 54.0, 24.1, 54.0), 0.01)
    }

    @Test fun dmsFormat() {
        assertEquals("24°27'14.0\"N", Geo.dms(24.4539, true))
        assertEquals("54°22'38.3\"E", Geo.dms(54.3773, false))
    }

    // A trail going north 1 km then east 1 km (points every ~100 m).
    private val trail = (0..10).map { TrackPoint(24.0 + it * 0.0009, 55.0) } +
        (1..10).map { TrackPoint(24.009, 55.0 + it * 0.000985) }

    @Test fun retraceAimsBackAlongTheTrail() {
        val end = trail.last()
        val st = TrailGuide.step(trail, end.lat, end.lon, forward = false)!!
        assertFalse(st.arrived)
        // Next target is west of us (back along the east leg), not straight to the start (south-west).
        assertEquals(end.lat, st.target.lat, 1e-9)
        assertTrue(st.target.lon < end.lon)
        assertEquals(2000.0, st.remaining, 60.0)
    }

    @Test fun offTrackGoesBackToNearestPoint() {
        val st = TrailGuide.step(trail, 24.0045, 55.004, forward = false)!! // ~400 m east of the north leg
        assertTrue(st.offTrack > TrailGuide.OFF_TRACK_M)
    }

    @Test fun arrivedAtStart() {
        assertTrue(TrailGuide.step(trail, 24.0001, 55.0, forward = false)!!.arrived)
    }

    @Test fun recorderSkipsTinyMovesAndBadFixes() {
        val last = TrackPoint(24.0, 55.0)
        assertFalse(TrailRecorder.shouldAdd(last, 24.00005, 55.0, 5f))   // ~5 m
        assertTrue(TrailRecorder.shouldAdd(last, 24.0002, 55.0, 5f))     // ~22 m
        assertFalse(TrailRecorder.shouldAdd(last, 24.001, 55.0, 80f))    // poor accuracy
    }

    @Test fun gpxRoundTrip() {
        val xml = Gpx.write("Liwa & dunes", trail, listOf(Place("مخيّم", 24.1, 55.1), Place("Fuel", 24.2, 55.2)))
        val g = Gpx.parse(xml)!!
        assertEquals(trail.size, g.track.size)
        assertEquals(2, g.waypoints.size)
        assertEquals("مخيّم", g.waypoints[0].name)
        assertEquals("Liwa & dunes", g.name)
    }

    @Test fun gpxFromOtherAppsWithRoutePoints() {
        val xml = """<gpx><rte><name>Club route</name><rtept lat='23.1' lon='53.7'/><rtept lat="23.2" lon="53.8"></rtept></rte>
            <wpt lat="23.3" lon="53.9"><ele>120</ele><name><![CDATA[Big Red]]></name></wpt></gpx>"""
        val g = Gpx.parse(xml)
        assertNotNull(g)
        assertEquals(2, g!!.track.size)
        assertEquals("Big Red", g.waypoints.single().name)
        assertEquals("Club route", g.name)
    }
}
