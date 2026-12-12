package com.patrolmode.obd

/**
 * Pure parsing helpers for ELM327 / STN (OBDLink) responses.
 * No Android dependencies so they can be unit tested.
 */
object ObdParser {

    private val frameIndex = Regex("^[0-9A-F]:")
    private val lengthLine = Regex("^[0-9A-F]{3}$")

    /** Clean a raw adapter reply into non-empty upper-case lines without the prompt. */
    fun lines(raw: String): List<String> =
        raw.replace(">", "")
            .split('\r', '\n')
            .map { it.trim().uppercase() }
            .filter { it.isNotEmpty() && it != "SEARCHING..." && !it.startsWith("BUS INIT") }

    fun isError(raw: String): Boolean {
        val r = raw.uppercase()
        return listOf("NO DATA", "UNABLE TO CONNECT", "CAN ERROR", "BUS ERROR", "STOPPED", "ERROR", "?")
            .any { r.contains(it) }
    }

    fun hexBytes(line: String): List<Int> {
        val compact = line.replace(" ", "")
        if (!compact.all { it.isDigit() || it in 'A'..'F' }) return emptyList()
        return compact
            .chunked(2)
            .filter { it.length == 2 && it.all { c -> c.isDigit() || c in 'A'..'F' } }
            .map { it.toInt(16) }
    }

    /**
     * Returns the data bytes (A, B, C...) for a mode-01 PID reply such as "41 0C 1A F8".
     * When several ECUs answer, the first valid reply is used.
     */
    fun pidData(raw: String, mode: Int, pid: Int): List<Int>? {
        val respMode = mode + 0x40
        for (line in lines(raw)) {
            val bytes = hexBytes(line.replace(frameIndex, ""))
            val i = bytes.indexOfFirstPair(respMode, pid)
            if (i >= 0) return bytes.drop(i + 2)
        }
        return null
    }

    private fun List<Int>.indexOfFirstPair(a: Int, b: Int): Int {
        for (i in 0 until size - 1) if (this[i] == a && this[i + 1] == b) return i
        return -1
    }

    /**
     * Parses a mode 03 / 07 / 0A reply into DTC strings like "P0300".
     * Handles CAN single-frame, CAN multi-frame ("0: ..", "1: .."), multiple ECUs,
     * and legacy (non-CAN) replies without a count byte.
     */
    fun dtcs(raw: String, mode: Int, isCan: Boolean): List<String> {
        val respMode = mode + 0x40
        val all = lines(raw).filterNot { lengthLine.matches(it) }
        val payloads = mutableListOf<List<Int>>()

        if (all.any { frameIndex.containsMatchIn(it) }) {
            // ISO-TP multi frame (single ECU): concatenate frames in order.
            payloads += all.filter { frameIndex.containsMatchIn(it) }
                .sortedBy { it[0].digitToInt(16) }
                .flatMap { hexBytes(it.replace(frameIndex, "")) }
        } else {
            all.forEach { payloads += hexBytes(it) }
        }

        val result = linkedSetOf<String>()
        for (p in payloads) {
            val start = p.indexOf(respMode)
            if (start < 0) continue
            var body = p.drop(start + 1)
            if (isCan && body.isNotEmpty()) {
                val count = body[0]
                body = body.drop(1).take(count * 2)
            }
            body.chunked(2).filter { it.size == 2 }.forEach { (a, b) ->
                if (a != 0 || b != 0) result += decodeDtc(a, b)
            }
        }
        return result.toList()
    }

    fun decodeDtc(a: Int, b: Int): String {
        val letter = "PCBU"[(a shr 6) and 0x03]
        val d1 = (a shr 4) and 0x03
        val d2 = a and 0x0F
        return "%c%d%X%02X".format(letter, d1, d2, b)
    }

    /** Mode 09 PID 02 VIN: ASCII bytes after "49 02 01" (CAN) frames. */
    fun vin(raw: String): String? {
        val bytes = lines(raw).filterNot { lengthLine.matches(it) }
            .flatMap { hexBytes(it.replace(frameIndex, "")) }
        val chars = bytes.filter { it in 0x30..0x5A }.map { it.toChar() }.joinToString("")
        // VIN is the last 17 alphanumeric chars (header bytes 49 02 01 fall outside the range or precede it).
        val clean = chars.filter { it.isLetterOrDigit() }
        return if (clean.length >= 17) clean.takeLast(17) else null
    }

    /**
     * Mode 01 PID 01 readiness monitors for a spark-ignition engine.
     * Byte B bits 0-2 = supported (misfire, fuel, components), bits 4-6 = NOT complete.
     * Byte C = supported, byte D = NOT complete (catalyst … EGR).
     * Returns null for a diesel (B bit 3) or an unreadable reply.
     */
    fun readiness(data: List<Int>): List<Monitor>? {
        if (data.size < 4) return null
        val (_, b, c, d) = data
        if ((b and 0x08) != 0) return null
        val out = mutableListOf<Monitor>()
        listOf(Monitor.Kind.MISFIRE, Monitor.Kind.FUEL, Monitor.Kind.COMPONENTS).forEachIndexed { i, k ->
            if ((b shr i) and 1 == 1) out += Monitor(k, complete = (b shr (i + 4)) and 1 == 0)
        }
        listOf(
            Monitor.Kind.CATALYST, Monitor.Kind.HEATED_CATALYST, Monitor.Kind.EVAP, Monitor.Kind.SECONDARY_AIR,
            Monitor.Kind.AC, Monitor.Kind.O2_SENSOR, Monitor.Kind.O2_HEATER, Monitor.Kind.EGR,
        ).forEachIndexed { i, k ->
            if ((c shr i) and 1 == 1) out += Monitor(k, complete = (d shr i) and 1 == 0)
        }
        return out
    }

    /**
     * Splits a reply into messages: an ISO-TP multi-frame reply ("00E", "0: ..", "1: ..")
     * becomes one byte list; every other line is its own single-frame message (one per ECU).
     */
    /** Lines heard in monitor mode ("ID b0 b1 …", headers on) → ID → payloads in order. */
    fun monitor(raw: String): Map<String, List<String>> {
        val out = sortedMapOf<String, MutableList<String>>()
        for (line in raw.split('\r', '\n')) {
            val p = line.trim().split(' ').filter { it.isNotEmpty() }
            if (p.size < 2 || !p[0].matches(Regex("[0-9A-F]{3}"))) continue
            if (!p.drop(1).all { it.matches(Regex("[0-9A-F]{2}")) }) continue
            out.getOrPut(p[0]) { mutableListOf() }.add(p.drop(1).joinToString(" "))
        }
        return out
    }

    fun messages(raw: String): List<List<Int>> {
        val out = mutableListOf<List<Int>>()
        var frames: MutableList<Pair<Int, List<Int>>>? = null
        fun flush() { frames?.let { f -> out += f.sortedBy { it.first }.flatMap { it.second } }; frames = null }
        for (line in lines(raw)) {
            when {
                lengthLine.matches(line) -> { flush(); frames = mutableListOf() }
                frameIndex.containsMatchIn(line) -> {
                    val f = frames ?: mutableListOf<Pair<Int, List<Int>>>().also { frames = it }
                    f += line[0].digitToInt(16) to hexBytes(line.replace(frameIndex, ""))
                }
                else -> { flush(); hexBytes(line).takeIf { it.isNotEmpty() }?.let { out += it } }
            }
        }
        flush()
        return out
    }

    /**
     * Reply to a multi-PID request like "01 0C 0D 05" (CAN allows up to 6 PIDs at once):
     * "41 0C 1A F8 0D 32 05 7B". [lengths] gives the data length of each requested PID.
     * The first ECU that answers a PID wins.
     */
    fun multiPid(raw: String, lengths: Map<Int, Int>): Map<Int, List<Int>> {
        val out = mutableMapOf<Int, List<Int>>()
        for (m in messages(raw)) {
            var i = m.indexOf(0x41)
            if (i < 0) continue
            i++
            while (i < m.size) {
                val pid = m[i]
                val n = lengths[pid] ?: break
                if (i + 1 + n > m.size) break
                if (pid !in out) out[pid] = m.subList(i + 1, i + 1 + n)
                i += 1 + n
            }
        }
        return out
    }

    /** Support bitmaps from every computer that answered (union). */
    fun supportedAll(raw: String, base: Int): Set<Int> {
        val out = mutableSetOf<Int>()
        for (line in lines(raw)) {
            val b = hexBytes(line.replace(frameIndex, ""))
            val i = (0 until b.size - 1).firstOrNull { b[it] == 0x41 && b[it + 1] == base } ?: continue
            out += supportedPids(base, b.drop(i + 2))
        }
        return out
    }

    /** Mode 01 support bitmaps (PIDs 00, 20, 40 …): which PIDs the car answers. */
    fun supportedPids(base: Int, data: List<Int>): Set<Int> {
        val out = mutableSetOf<Int>()
        data.take(4).forEachIndexed { byte, v ->
            for (bit in 0..7) if ((v shr (7 - bit)) and 1 == 1) out += base + byte * 8 + bit + 1
        }
        return out
    }

    /** Mode 02 freeze-frame reply "42 PID 00 A B": data bytes after the frame number. */
    fun freezeData(raw: String, pid: Int): List<Int>? = pidData(raw, 2, pid)?.drop(1)?.takeIf { it.isNotEmpty() }

    /**
     * Mode 06 (CAN) on-board test results for one monitor ID, e.g. 0xA2 = misfire cylinder 1.
     * Each record: MID, TID, unit, value(2), min(2), max(2).
     */
    fun mode06(raw: String, mid: Int): List<TestResult> {
        val out = mutableListOf<TestResult>()
        for (m in messages(raw)) {
            var i = m.indexOf(0x46)
            if (i < 0) continue
            i++
            while (i + 9 <= m.size) {
                if (m[i] == mid) out += TestResult(m[i + 1], m[i + 2],
                    m[i + 3] * 256 + m[i + 4], m[i + 5] * 256 + m[i + 6], m[i + 7] * 256 + m[i + 8])
                i += 9
            }
        }
        return out
    }
}

data class Monitor(val kind: Kind, val complete: Boolean) {
    enum class Kind(val en: String, val ar: String) {
        MISFIRE("Misfire", "التقطيع"),
        FUEL("Fuel system", "نظام الوقود"),
        COMPONENTS("Components", "القطع والحساسات"),
        CATALYST("Catalyst", "دبة التلوث"),
        HEATED_CATALYST("Heated catalyst", "تسخين دبة التلوث"),
        EVAP("EVAP (fuel vapour)", "أبخرة الوقود"),
        SECONDARY_AIR("Secondary air", "الهوا الثانوي"),
        AC("A/C refrigerant", "غاز الكنديشن"),
        O2_SENSOR("Oxygen sensors", "حساسات الأكسجين"),
        O2_HEATER("O2 sensor heaters", "سخانات حساسات الأكسجين"),
        EGR("EGR / VVT", "EGR / VVT"),
    }
}

data class TestResult(val tid: Int, val unit: Int, val value: Int, val min: Int, val max: Int)

/** Misfire counts for one cylinder: [recent] = this/last drive, [average] = average over the last 10 drives. */
data class Misfire(val cylinder: Int, val recent: Int?, val average: Int?)

/** What the car was doing at the moment a fault code was stored (mode 02). */
data class FreezeFrame(val code: String, val data: CarData)
