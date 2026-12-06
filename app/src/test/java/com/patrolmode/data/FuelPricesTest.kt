package com.patrolmode.data

import org.junit.Assert.assertEquals
import org.junit.Test

class FuelPricesTest {
    @Test fun parsesSavedAdnocPage() {
        val html = javaClass.classLoader!!.getResource("adnoc-consumer-fuel.html").readText()
        val p = FuelPrices.parse(html)
        assertEquals(3.28, p[FuelGrade.SUPER_98]!!, 0.001)
        assertEquals(3.16, p[FuelGrade.SPECIAL_95]!!, 0.001)
        assertEquals(3.09, p[FuelGrade.E_PLUS_91]!!, 0.001)
    }

    @Test fun parsesPlainTextFallback() {
        val p = FuelPrices.parse("<div>Fuel 2.61 ممتاز Super 98 Fuel 2.50 خصوصي Special 95</div>")
        assertEquals(2.61, p[FuelGrade.SUPER_98]!!, 0.001)
        assertEquals(2.50, p[FuelGrade.SPECIAL_95]!!, 0.001)
    }

    @Test fun emptyWhenMissing() {
        assertEquals(emptyMap<FuelGrade, Double>(), FuelPrices.parse("<html>maintenance</html>"))
    }
}
