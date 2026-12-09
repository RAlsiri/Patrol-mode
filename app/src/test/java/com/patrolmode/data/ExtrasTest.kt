package com.patrolmode.data

import com.patrolmode.obd.CarData
import com.patrolmode.obd.FaultCodes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ExtrasTest {
    private val cam = SpeedCamera(24.0045, 55.0, 100) // ~500 m north of (24.0, 55.0)

    @Test fun cameraAheadIsAnnounced() {
        assertNotNull(CameraAlert.ahead(listOf(cam), 24.0, 55.0, heading = 0.0, distance = 600))
    }

    @Test fun cameraBehindOrTooFarIsSkipped() {
        assertNull(CameraAlert.ahead(listOf(cam), 24.0, 55.0, heading = 180.0, distance = 600))
        assertNull(CameraAlert.ahead(listOf(cam), 24.0, 55.0, heading = 0.0, distance = 300))
    }

    @Test fun reminderDaysLeft() {
        val now = System.currentTimeMillis()
        assertEquals(10, DateReminder("x", "x", "x", now + 10 * 86_400_000L).daysLeft(now))
        assertEquals(-3, DateReminder("x", "x", "x", now - 3 * 86_400_000L).daysLeft(now))
        assertNull(DateReminder("x", "x", "x").daysLeft(now))
    }

    @Test fun reminderSoonTurnsServiceYellow() {
        val d = CarData(coolant = 90.0, voltage = 14.0, milOn = false)
        val r = DateReminder("insurance", "Insurance expiry", "انتهاء التأمين", System.currentTimeMillis() + 5 * 86_400_000L)
        val h = Health.evaluate(d, FaultCodes(), null, emptyList(), Maintenance.defaults, 0, false, listOf(r))
        assertEquals(Severity.WATCH, h.of(CarSystem.SERVICE).severity)
        val far = r.copy(date = System.currentTimeMillis() + 60 * 86_400_000L)
        assertEquals(Severity.OK, Health.evaluate(d, FaultCodes(), null, emptyList(), Maintenance.defaults, 0, false, listOf(far)).of(CarSystem.SERVICE).severity)
    }
}
