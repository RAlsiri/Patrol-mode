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
}
