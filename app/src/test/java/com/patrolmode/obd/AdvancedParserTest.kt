package com.patrolmode.obd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdvancedParserTest {
    private val len = mapOf(0x0C to 2, 0x0D to 1, 0x05 to 1, 0x04 to 1, 0x11 to 1, 0x10 to 2)

    @Test fun multiPidSingleFrame() {
        val r = ObdParser.multiPid("41 0C 1A F8 0D 32 05 7B\r\r>", len)
        assertEquals(listOf(0x1A, 0xF8), r[0x0C])
        assertEquals(listOf(0x32), r[0x0D])
        assertEquals(listOf(0x7B), r[0x05])
    }

    @Test fun multiPidMultiFrame() {
        val raw = "00C\r0: 41 0C 1A F8 0D 32\r1: 05 7B 04 40 11 22 10\r2: 01 F4 00 00 00 00 00\r\r>"
        val r = ObdParser.multiPid(raw, len)
        assertEquals(6, r.size)
        assertEquals(listOf(0x01, 0xF4), r[0x10])
        assertEquals(1726.0, Pid.RPM.decode(r[0x0C]!!), 0.01)
    }

    @Test fun multiPidSkipsSecondEcuDuplicates() {
        val r = ObdParser.multiPid("41 0D 32 05 7B\r41 0D 33\r>", len)
        assertEquals(listOf(0x32), r[0x0D])
    }

    @Test fun supportedBitmap() {
        // BE 1F A8 13 = typical: 01,03-07,0C-10 …, bit 32 → 0x20 supported
        val s = ObdParser.supportedPids(0, listOf(0xBE, 0x1F, 0xA8, 0x13))
        assertTrue(0x01 in s && 0x0C in s && 0x0D in s && 0x20 in s)
        assertTrue(0x02 !in s)
    }

    @Test fun freezeFrameDtcAndValue() {
        val dtc = ObdParser.freezeData("42 02 00 01 74\r>", 2)!!
        assertEquals("P0174", ObdParser.decodeDtc(dtc[0], dtc[1]))
        assertEquals(96.0, Pid.COOLANT_TEMP.decode(ObdParser.freezeData("42 05 00 88\r>", 5)!!), 0.01)
        assertNull(ObdParser.freezeData("NO DATA\r>", 5))
    }

    @Test fun mode06Misfire() {
        val raw = "013\r0: 46 A4 0B 24 00 1F\r1: 00 00 FF FF A4 0C 24\r2: 00 2E 00 00 FF FF 00\r>"
        val r = ObdParser.mode06(raw, 0xA4)
        assertEquals(2, r.size)
        assertEquals(31, r.first { it.tid == 0x0B }.value)
        assertEquals(46, r.first { it.tid == 0x0C }.value)
        assertTrue(ObdParser.mode06("NO DATA\r>", 0xA4).isEmpty())
    }

    @Test fun supportedUnionOfSeveralComputers() {
        // One computer says "none", the engine computer lists its PIDs.
        val s = ObdParser.supportedAll("41 00 00 00 00 00\r41 00 BE 3F A8 13\r>", 0)
        assertTrue(0x0C in s && 0x05 in s && 0x20 in s)
        assertTrue(ObdParser.supportedAll("41 00 00 00 00 00\r>", 0).isEmpty())
    }
}
