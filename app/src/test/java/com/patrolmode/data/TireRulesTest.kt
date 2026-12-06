package com.patrolmode.data

import com.patrolmode.obd.CarData
import org.junit.Assert.assertEquals
import org.junit.Test

class TireRulesTest {
    private fun car(vararg p: Double, speed: Double = 50.0) = CarData(tires = p.toList(), speed = speed)

    @Test fun normal() = assertEquals(0, Rules.tires(car(36.0, 36.0, 36.0, 36.0), 36f, 36f, false, false).size)

    @Test fun lowAndVeryLow() {
        val a = Rules.tires(car(36.0, 31.0, 36.0, 25.0), 36f, 36f, false, false)
        assertEquals(listOf(Severity.WATCH, Severity.STOP), a.map { it.severity })
    }

    @Test fun sandModeOnlyWarnsOnSpeed() {
        assertEquals(0, Rules.tires(car(18.0, 18.0, 18.0, 18.0, speed = 40.0), 36f, 36f, true, false).size)
        assertEquals(1, Rules.tires(car(18.0, 18.0, 18.0, 18.0, speed = 95.0), 36f, 36f, true, false).size)
    }

    @Test fun barText() = assertEquals("2.5 bar", Rules.psiText(36.0, true))
}
