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
