package com.patrolmode

import com.patrolmode.obd.ObdParser
import org.junit.Assert.assertEquals
import org.junit.Test

class NissanTest {
    @Test fun engineSpeedFromNissanReply() {
        // Seen in the car: idle and about 2,000 rpm.
        fun rpm(r: String): Double {
            val b = ObdParser.messages(r.replace("|", "\r")).first()
            assertEquals(0x62, b[0])
            val d = b.drop(3)
            return (d[0] * 256 + d[1]) * 12.5
        }
        assertEquals(675.0, rpm("62 12 01 00 36"), 0.1)
        assertEquals(1825.0, rpm("62 12 01 00 92"), 0.1)
    }
}

class NissanBroadcastTest {
    @Test fun speedAndRpmFromCarNetwork() {
        // Heard in the car at about 80 km/h (GPS 81).
        val m = ObdParser.monitor("180 2D E6 2B 13 0D 00 37 01\r354 1E CD 00 00 00 10 04 00\r\r>junk\r284 30")
        val rpm = m["180"]!!.last().split(' ').let { (it[0].toInt(16) * 256 + it[1].toInt(16)) / 8.0 }
        val kmh = m["354"]!!.last().split(' ').let { (it[0].toInt(16) * 256 + it[1].toInt(16)) / 100.0 }
        assertEquals(1468.0, rpm, 1.0)
        assertEquals(78.85, kmh, 0.01)
        assertEquals(setOf("180", "354", "284"), m.keys)
    }
}
