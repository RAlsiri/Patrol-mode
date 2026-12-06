package com.patrolmode.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

enum class FuelGrade(val label: String, val ar: String, val key: String) {
    SUPER_98("Super 98", "سوبر 98", "Super 98"),
    SPECIAL_95("Special 95", "خصوصي 95", "Special 95"),
    E_PLUS_91("E-Plus 91", "إي-بلس 91", "E-Plus 91"),
}

/**
 * Official UAE monthly fuel prices (set by the UAE Fuel Price Committee, effective on the 1st).
 * Read from ADNOC Distribution's public consumer fuel page. No API key and no personal data is sent.
 */
object FuelPrices {
    const val SOURCE_URL = "https://www.adnocdistribution.ae/en/consumer-fuel"

    private val cardPattern = Regex(
        """featured-tabs-card__price">\s*([0-9]+\.[0-9]+)\s*</h4>[\s\S]{0,400}?featured-tabs-card__fuel-text">\s*([^<]+?)\s*<"""
    )
    private val textPattern = Regex("""([0-9]+\.[0-9]{2})\s+\S+\s+(Super 98|Special 95|E-Plus 91)""")

    /** Pure parser, unit tested. Returns grade -> AED per litre. */
    fun parse(html: String): Map<FuelGrade, Double> {
        val found = mutableMapOf<FuelGrade, Double>()
        fun put(name: String, price: String) {
            val g = FuelGrade.entries.firstOrNull { it.key.equals(name.trim(), ignoreCase = true) } ?: return
            val p = price.toDoubleOrNull() ?: return
            if (p in 1.0..10.0 && g !in found) found[g] = p  // sanity range
        }
        cardPattern.findAll(html).forEach { put(it.groupValues[2], it.groupValues[1]) }
        if (found.size < FuelGrade.entries.size) {
            val text = html.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ")
            textPattern.findAll(text).forEach { put(it.groupValues[2], it.groupValues[1]) }
        }
        return found
    }

    suspend fun fetch(): Map<FuelGrade, Double> = withContext(Dispatchers.IO) {
        val conn = URL(SOURCE_URL).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 15_000
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) PatrolMode")
            if (conn.responseCode != 200) error("HTTP ${conn.responseCode}")
            val html = conn.inputStream.bufferedReader().use { it.readText() }
            parse(html).also { if (it.isEmpty()) error("Prices not found on page") }
        } finally {
            conn.disconnect()
        }
    }
}
