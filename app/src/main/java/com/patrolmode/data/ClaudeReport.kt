package com.patrolmode.data

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import com.patrolmode.obd.CarData
import com.patrolmode.obd.FaultCodes

/**
 * Builds a diagnosis request and hands it to the Claude app (free with the owner's plan).
 * The VIN is NOT included, so no personal identifier leaves the phone.
 */
object ClaudeReport {

    fun build(faults: FaultCodes, d: CarData?, odometer: Int, arabic: Boolean): String {
        fun v(x: Double?, unit: String, fmt: String = "%.0f") = x?.let { fmt.format(it) + unit } ?: "n/a"
        val codes = buildString {
            fun list(title: String, l: List<String>) {
                if (l.isEmpty()) return
                append("$title:\n")
                l.forEach { append("- $it: ${DtcLibrary.lookup(it).en}\n") }
            }
            list("Stored (confirmed) codes", faults.stored)
            list("Pending codes", faults.pending)
            list("Permanent codes", faults.permanent)
            if (isEmpty()) append("No fault codes stored.\n")
        }
        val live = d?.let {
            """
            Live readings now:
            - RPM ${v(it.rpm, "")}, speed ${v(it.speed, " km/h")}, engine load ${v(it.load, "%")}, throttle ${v(it.throttle, "%")}
            - Coolant ${v(it.coolant, "°C")}, oil ${v(it.oil, "°C")}, transmission ${v(it.atf, "°C")}, intake air ${v(it.intake, "°C")}, outside ${v(it.ambient, "°C")}
            - Battery/charging ${v(it.voltage, " V", "%.1f")}, MAF ${v(it.maf, " g/s", "%.1f")}, MAP ${v(it.map, " kPa")}, timing ${v(it.timing, "°")}
            - Fuel trims: Bank1 short ${v(it.stftB1, "%", "%+.1f")} long ${v(it.ltftB1, "%", "%+.1f")} | Bank2 short ${v(it.stftB2, "%", "%+.1f")} long ${v(it.ltftB2, "%", "%+.1f")}
            - Check-engine light: ${when (it.milOn) { true -> "ON"; false -> "off"; null -> "n/a" }}
            """.trimIndent()
        } ?: "Live readings: not available."

        val lang = if (arabic) "Answer in Emirati Arabic dialect (UAE local, simple words), not Saudi or formal Arabic." else "Answer in English."
        return """
            I need a car diagnosis. $lang

            Car: 2014 Nissan Patrol Y62 (GCC spec, built 2014/04 in Japan), VK56VD 5.6L V8 petrol, 7-speed automatic, 4WD. Tyres 275/60R20 115H, recommended 35 psi front and rear. Used in the UAE (hot climate, desert driving).
            Odometer: ${if (odometer > 0) "$odometer km" else "unknown"}

            $codes
            $live

            Please tell me:
            1. WHAT is most likely wrong, in simple words (most likely cause first).
            2. HOW SERIOUS: can I keep driving, book a service soon, or stop now?
            3. HOW to fix it: what to check first, what I can do myself, what needs a workshop.
            4. COST: rough estimate in AED for parts and labour, dealer vs independent workshop.
            5. WHERE: what kind of workshop to go to in the UAE (Nissan dealer or a Patrol specialist).
            6. WHEN: fix today, this week, or at the next service.
        """.trimIndent()
    }

    /** Opens the Claude app with the report; falls back to the share sheet. Also copies it. */
    fun send(context: Context, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Patrol diagnosis", text))

        val base = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val claude = Intent(base).setPackage("com.anthropic.claude")
        try {
            context.startActivity(claude)
        } catch (e: Exception) {
            context.startActivity(Intent.createChooser(base, "Send to Claude").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
