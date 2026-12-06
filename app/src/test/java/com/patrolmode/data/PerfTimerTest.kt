package com.patrolmode.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class PerfTimerTest {
    @Test fun constantAccelerationGivesExpectedTimes() {
        val p = PerfTimer()
        var t = 0L
        repeat(15) { p.update(t, 0.0, 2900.0); t += 100 } // stopped 1.5 s → READY
        assertEquals(PerfTimer.State.READY, p.state)
        // 12.5 km/h per second (0–100 in 8.0 s), sampled every 100 ms
        var result: PerfTimer.Result? = null
        var v = 0.0
        while (result == null && t < 60_000) {
            t += 100; v += 1.25
            result = p.update(t, v, 2900.0)
        }
        assertNotNull(result)
        assertEquals(8.0, result!!.t100!!, 0.15)
        // 402 m at a = 3.47 m/s² → t = sqrt(2·402/3.47) ≈ 15.2 s
        assertEquals(15.2, result.quarter!!, 0.3)
        assertNotNull(result.peakWheelHp)
    }

    @Test fun liftingOffBefore100KeepsNothing() {
        val p = PerfTimer()
        var t = 0L
        repeat(15) { p.update(t, 0.0, 2900.0); t += 100 }
        listOf(10.0, 20.0, 30.0, 15.0).forEach { t += 500; p.update(t, it, 2900.0) }
        assertEquals(PerfTimer.State.DONE, p.state)
    }
}
