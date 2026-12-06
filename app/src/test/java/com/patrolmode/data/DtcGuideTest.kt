package com.patrolmode.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DtcGuideTest {
    @Test fun everyFamilyHasAGuideInBothLanguages() {
        Fam.entries.forEach { f ->
            val g = DtcGuide.guides[f] ?: error("no guide for $f")
            assertTrue("$f causes", g.causesEn.isNotEmpty() && g.causesEn.size == g.causesAr.size)
            assertTrue("$f steps", g.doEn.isNotEmpty() && g.doEn.size == g.doAr.size)
            assertTrue("$f cost", g.costMin <= g.costMax)
        }
    }

    @Test fun mapping() {
        assertEquals(Fam.MISFIRE, DtcLibrary.family("P0303"))
        assertEquals(Fam.LEAN, DtcLibrary.family("P0174"))
        assertEquals(Fam.TRANSMISSION, DtcLibrary.family("P0755"))
        assertEquals(Fam.IMMOBILIZER, DtcLibrary.family("P1612"))
        assertEquals(Fam.GENERIC, DtcLibrary.family("B1234"))
    }

    @Test fun stopCodesSayStop() {
        assertEquals(Severity.STOP, DtcLibrary.lookup("P0524").severity)
        assertEquals(Workshop.TOW, DtcGuide.forCode("P0524").workshop)
    }
}
