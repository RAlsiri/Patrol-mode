package com.patrolmode.obd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ObdParserTest {

    @Test fun rpm() {
        val d = ObdParser.pidData("41 0C 1A F8 \r\r>", 1, 0x0C)!!
        assertEquals(1726.0, Pid.RPM.decode(d), 0.01)
    }

    @Test fun coolantWithSearching() {
        val d = ObdParser.pidData("SEARCHING...\r41 05 7B\r\r>", 1, 0x05)!!
        assertEquals(83.0, Pid.COOLANT_TEMP.decode(d), 0.01)
    }

    @Test fun noData() {
        assertNull(ObdParser.pidData("NO DATA\r\r>", 1, 0x5C))
        assert(ObdParser.isError("NO DATA\r\r>"))
    }

    @Test fun multipleEcusFirstWins() {
        val d = ObdParser.pidData("41 0D 32\r41 0D 32\r>", 1, 0x0D)!!
        assertEquals(50.0, Pid.SPEED.decode(d), 0.01)
    }

    @Test fun dtcCanSingleFrame() {
        // 2 codes: P0174, P0303
        assertEquals(listOf("P0174", "P0303"), ObdParser.dtcs("43 02 01 74 03 03\r>", 3, isCan = true))
    }

    @Test fun dtcCanNone() {
        assertEquals(emptyList<String>(), ObdParser.dtcs("43 00\r>", 3, isCan = true))
    }

    @Test fun dtcCanMultiFrame() {
        val raw = "00A\r0: 43 04 01 71 01 74\r1: 03 00 07 00 00 00 00\r>"
        assertEquals(listOf("P0171", "P0174", "P0300", "P0700"), ObdParser.dtcs(raw, 3, isCan = true))
    }

    @Test fun dtcLegacy() {
        assertEquals(listOf("P0133", "U0100"), ObdParser.dtcs("43 01 33 C1 00 00 00\r>", 3, isCan = false))
    }

    @Test fun dtcLetters() {
        assertEquals("C1234", ObdParser.decodeDtc(0x52, 0x34))
        assertEquals("B0001", ObdParser.decodeDtc(0x80, 0x01))
    }

    @Test fun vin() {
        val raw = "014\r0: 49 02 01 4A 4E 38\r1: 41 59 32 4E 59 33 45\r2: 39 30 37 39 30 30 32\r>"
        assertEquals("JN8AY2NY3E9079002", ObdParser.vin(raw))
    }

    @Test fun readinessAfterClear() {
        // MIL off, B=0x07 (3 continuous supported, all complete), C=0x65 supported, D=0x25 incomplete
        val m = ObdParser.readiness(listOf(0x00, 0x07, 0x65, 0x25))!!
        val incomplete = m.filterNot { it.complete }.map { it.kind }
        assertEquals(listOf(Monitor.Kind.CATALYST, Monitor.Kind.EVAP, Monitor.Kind.O2_SENSOR), incomplete)
        assertEquals(7, m.size)
    }

    @Test fun readinessDieselIsNull() {
        assertNull(ObdParser.readiness(listOf(0x00, 0x08, 0x00, 0x00)))
    }
}
