package com.patrolmode

import com.patrolmode.data.CarSystem
import com.patrolmode.data.Health
import com.patrolmode.data.Maintenance
import com.patrolmode.data.Rules
import com.patrolmode.data.Severity
import com.patrolmode.obd.CarData
import com.patrolmode.obd.FaultCodes
import com.patrolmode.obd.Monitor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthTest {
    private val healthy = CarData(rpm = 750.0, coolant = 90.0, voltage = 14.1, ltftB1 = 2.0, ltftB2 = -1.0,
        tires = listOf(35.0, 35.0, 35.0, 35.0), milOn = false)

    private fun eval(d: CarData, f: FaultCodes = FaultCodes(), odo: Int = 0) =
        Health.evaluate(d, f, null, Rules.check(d, 0) + Rules.tires(d, 35f, 35f, false, false), Maintenance.defaults, odo, false)

    @Test fun allGreen() {
        val r = eval(healthy)
        assertEquals(Severity.OK, r.overall)
        assertTrue(r.summary(true).contains("سليمة"))
    }

    @Test fun overheatingIsRedOnEngine() {
        val r = eval(healthy.copy(coolant = 112.0))
        assertEquals(Severity.STOP, r.of(CarSystem.ENGINE).severity)
        assertEquals(Severity.STOP, r.overall)
    }

    @Test fun codesGoToTheirSystem() {
        val r = eval(healthy, FaultCodes(stored = listOf("P0303"), pending = listOf("P0174")))
        assertTrue("P0303" in r.of(CarSystem.ENGINE).codes)
        assertTrue("P0174" in r.of(CarSystem.FUEL).codes)
        assertEquals(Severity.WATCH, r.of(CarSystem.FUEL).severity) // pending = yellow at most
        assertEquals(CarSystem.GEARBOX, Health.systemOf("P0700"))
        assertEquals(CarSystem.ELECTRONICS, Health.systemOf("U0100"))
    }

    @Test fun lowTyreIsYellow() {
        val r = eval(healthy.copy(tires = listOf(35.0, 35.0, 35.0, 29.0)))
        assertEquals(Severity.WATCH, r.of(CarSystem.TYRES).severity)
    }

    @Test fun checkEngineLightAloneIsYellow() {
        assertEquals(Severity.WATCH, eval(healthy.copy(milOn = true)).of(CarSystem.ENGINE).severity)
    }

    @Test fun serviceOverdueIsYellow() {
        assertEquals(Severity.WATCH, eval(healthy, odo = 6000).of(CarSystem.SERVICE).severity)
    }

    @Test fun unfinishedSelfTestsAreNotAFault() {
        val m = listOf(Monitor(Monitor.Kind.MISFIRE, true), Monitor(Monitor.Kind.CATALYST, false),
            Monitor(Monitor.Kind.EVAP, false), Monitor(Monitor.Kind.O2_SENSOR, false))
        val r = Health.evaluate(healthy, FaultCodes(), m, emptyList(), Maintenance.defaults, 0, false)
        assertEquals(Severity.OK, r.of(CarSystem.EMISSIONS).severity)
    }
}
