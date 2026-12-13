package com.patrolmode.obd

import java.io.IOException

/**
 * High-level OBD-II client over an ELM327-compatible transport.
 * The app only READS data. The only write command is clearing fault codes,
 * and the UI asks for confirmation first.
 */
class Elm327(private val t: ObdTransport, private val log: (String) -> Unit = {}) {

    var isCan = true
        private set
    var protocol: String = "?"
        private set
    private val unsupported = mutableSetOf<Pid>()
    /** PIDs the car says it supports (from the 0100/0120/… bitmaps); null = unknown. */
    private var supported: Set<Int>? = null
    /** Several PIDs per request (CAN only); switched off if the car does not answer that way. */
    var multiOk = true
        private set

    suspend fun init() {
        log("Bluetooth: connecting…")
        t.connect()
        log("Bluetooth: connected")
        // The MX+ sometimes misses the first command right after the link opens: wake it, then retry once.
        runCatching { t.send("ATI", 1500) }
        val z = try { t.send("ATZ", 5000) } catch (e: IOException) {
            if (e.message?.startsWith("Timeout") != true) throw e
            log("ATZ timeout → retry"); t.send("ATZ", 6000)
        }
        log("ATZ → " + ObdParser.lines(z).joinToString(" "))          // reset
        t.send("ATE0")               // echo off
        t.send("ATL0")               // linefeeds off
        t.send("ATS1")               // spaces on (easier parsing)
        t.send("ATH0")               // headers off
        t.send("ATAT1")              // adaptive timing
        // The Y62 is CAN 11-bit 500k (protocol 6): ask for it directly (no slow search);
        // fall back to auto-search if that fails.
        t.send("ATSP6")
        var r = try { t.send("0100", 6000) } catch (e: IOException) {
            if (e.message?.startsWith("Timeout") != true) throw e
            "TIMEOUT"
        }
        if (ObdParser.pidData(r, 1, 0) == null) {
            log("0100 (CAN 6) → " + ObdParser.lines(r).joinToString(" ") + " → auto search")
            t.send("ATSP0")
            r = try { t.send("0100", 12000) } catch (e: IOException) {
                if (e.message?.startsWith("Timeout") != true) throw e
                log("0100 timeout → retry"); t.send("0100", 12000)
            }
        }
        log("0100 → " + ObdParser.lines(r).joinToString(" "))
        if (ObdParser.pidData(r, 1, 0) == null) throw IOException("NO_CAR: " + ObdParser.lines(r).joinToString(" "))
        protocol = ObdParser.lines(t.send("ATDPN")).firstOrNull()?.removePrefix("A") ?: "?"
        log("Protocol: $protocol")
        // Protocols 6-9 (and A/B/C user CAN) are CAN.
        isCan = protocol.firstOrNull()?.let { it in "6789ABC" } ?: true
        // Who answers? (headers on, for the connection log only)
        runCatching {
            t.send("ATH1")
            log("0100 with headers → " + ObdParser.lines(t.send("0100", 5000)).joinToString(" | "))
            t.send("ATH0")
        }
        // Ask which PIDs exist. Several computers can answer: combine all their lists.
        val sup = ObdParser.supportedAll(r, 0).toMutableSet()
        if (sup.isNotEmpty()) {
            var base = 0
            while ((base + 0x20) in sup && base < 0xC0) {
                base += 0x20
                val more = ObdParser.supportedAll(t.send("01%02X".format(base), 5000), base)
                if (more.isEmpty()) break
                sup += more
            }
            supported = sup
            log("Supported PIDs: " + sup.sorted().joinToString(" ") { "%02X".format(it) })
        } else {
            // An empty list cannot be right for a running car: ignore it and try each reading.
            supported = null
            log("Supported list empty → trying every reading")
        }
        // Quick test of the main readings, for the log.
        for (p in listOf(Pid.RPM, Pid.COOLANT_TEMP, Pid.SPEED, Pid.MODULE_VOLTAGE)) {
            val raw = runCatching { t.send(p.command, 3000) }.getOrDefault("ERR")
            log("${p.command} → " + ObdParser.lines(raw).joinToString(" "))
        }
        multiOk = isCan
    }

    private fun usable(p: Pid) = p !in unsupported && supported?.contains(p.code) != false

    /**
     * Reads many PIDs fast: up to 6 per request on CAN instead of one by one.
     * Falls back to single requests if the car does not answer multi-PID requests.
     */
    suspend fun readMany(pids: List<Pid>): Map<Pid, Double> {
        val want = pids.filter(::usable)
        if (!multiOk) return want.mapNotNull { p -> read(p)?.let { p to it } }.toMap()
        val out = mutableMapOf<Pid, Double>()
        for (chunk in want.chunked(6)) {
            val raw = try { t.send("01" + chunk.joinToString("") { "%02X".format(it.code) }) } catch (e: IOException) {
            if (e.message?.startsWith("Timeout") != true) throw e
            "NO DATA"
        }
            val got = ObdParser.multiPid(raw, chunk.associate { it.code to it.minBytes })
            if (got.isEmpty() && chunk.size > 1) {
                // Car did not like it: go back to one at a time from now on.
                multiOk = false
                want.filter { it !in out }.forEach { p -> read(p)?.let { out[p] = it } }
                return out
            }
            chunk.forEach { p -> got[p.code]?.let { out[p] = p.decode(it) } }
        }
        return out
    }

    /** Mode 02 freeze frame: the code that stored it and the readings at that moment. */
    suspend fun freezeFrame(): FreezeFrame? {
        val dtc = ObdParser.freezeData(t.send("020200"), 2)?.takeIf { it.size >= 2 } ?: return null
        if (dtc[0] == 0 && dtc[1] == 0) return null
        suspend fun f(p: Pid): Double? = ObdParser.freezeData(t.send("02%02X00".format(p.code)), p.code)
            ?.takeIf { it.size >= p.minBytes }?.let(p.decode)
        return FreezeFrame(ObdParser.decodeDtc(dtc[0], dtc[1]), CarData(
            rpm = f(Pid.RPM), speed = f(Pid.SPEED), coolant = f(Pid.COOLANT_TEMP), load = f(Pid.ENGINE_LOAD),
            throttle = f(Pid.THROTTLE), intake = f(Pid.INTAKE_TEMP), map = f(Pid.MAP),
            stftB1 = f(Pid.STFT_B1), ltftB1 = f(Pid.LTFT_B1), stftB2 = f(Pid.STFT_B2), ltftB2 = f(Pid.LTFT_B2),
        ))
    }

    /** Mode 06 misfire counters for cylinders 1–8 (CAN cars). Null if the car does not report them. */
    suspend fun misfires(): List<Misfire>? {
        if (!isCan) return null
        val out = (1..8).map { cyl ->
            val r = ObdParser.mode06(t.send("06%02X".format(0xA1 + cyl), 3000), 0xA1 + cyl)
            Misfire(cyl, r.firstOrNull { it.tid == 0x0C }?.value, r.firstOrNull { it.tid == 0x0B }?.value)
        }
        return out.takeIf { l -> l.any { it.recent != null || it.average != null } }
    }

    private var timeoutsInRow = 0

    suspend fun read(pid: Pid): Double? {
        if (!usable(pid)) return null
        // A slow "NO DATA" must not drop the whole connection: count it as unsupported.
        // Only several timeouts in a row mean the adapter is really gone.
        val raw = try { t.send(pid.command).also { timeoutsInRow = 0 } } catch (e: IOException) {
            if (e.message?.startsWith("Timeout") == true && ++timeoutsInRow < 3) { unsupported += pid; return null }
            throw e
        }
        val data = ObdParser.pidData(raw, 1, pid.code)
        if (data == null || data.size < pid.minBytes) {
            if (ObdParser.isError(raw)) unsupported += pid
            return null
        }
        return pid.decode(data)
    }

    /** True when the engine computer answers no standard live data (some GCC cars). */
    val noStandardData: Boolean get() = supported == null && listOf(Pid.RPM, Pid.SPEED, Pid.COOLANT_TEMP).all { it in unsupported }

    /** Lower reply timeout for long lab scans (ATST × 4 ms). */
    suspend fun fastTimeout(on: Boolean) { runCatching { t.send(if (on) "ATST19" else "ATST32") } }

    /** Mode 01 PID 01: check-engine light status. */
    suspend fun milOn(): Boolean {
        val d = ObdParser.pidData(t.send("0101"), 1, 1) ?: return false
        return (d[0] and 0x80) != 0
    }

    /** Self-test (readiness monitor) status. Null if unreadable. */
    suspend fun readiness(): List<Monitor>? =
        ObdParser.pidData(t.send("0101"), 1, 1)?.let { ObdParser.readiness(it) }

    suspend fun storedDtcs(): List<String> = ObdParser.dtcs(t.send("03", 5000), 3, isCan)
    suspend fun pendingDtcs(): List<String> = ObdParser.dtcs(t.send("07", 5000), 7, isCan)
    suspend fun permanentDtcs(): List<String> = ObdParser.dtcs(t.send("0A", 5000), 0x0A, isCan)

    suspend fun vin(): String? = ObdParser.vin(t.send("0902", 5000))

    /** Mode 04: clears codes and turns off the check-engine light. User-confirmed only. */
    suspend fun clearDtcs(): Boolean = ObdParser.lines(t.send("04", 5000)).any { it.startsWith("44") }

    /**
     * Raw request for manufacturer-specific data (e.g. Nissan transmission temperature).
     * [header] sets the CAN request ID (e.g. "7E1" for the transmission module).
     */
    /** Many requests to one computer with the header set once (fast lab scans). */
    suspend fun rawMany(
        header: String, commands: List<String>, session: String? = null,
        onReply: suspend (String, String) -> Unit,
    ) {
        // Headers off first: a listen that was cut short can leave them on, and then no reply would parse.
        t.send("ATH0"); t.send("ATSH$header"); t.send("ATFCSH$header"); t.send("ATFCSD300000"); t.send("ATFCSM1")
        try {
            for ((i, c) in commands.withIndex()) {
                // Keep the Nissan diagnostic session open: it closes by itself after a few seconds of quiet.
                if (session != null && i % 16 == 0) runCatching { t.send(session, 2000) }
                val r = try { ObdParser.lines(t.send(c, 3000)).joinToString(" | ") } catch (e: IOException) {
                    if (e.message?.startsWith("Timeout") == true) "TIMEOUT" else throw e
                }
                onReply(c, r)
            }
        } finally { t.send("ATFCSM0"); t.send("ATSH7DF") }
    }

    suspend fun raw(header: String, command: String, session: String? = null): String {
        t.send("ATH0")
        if (header == "7DF") return ObdParser.lines(t.send(command, 5000)).joinToString(" | ")
        t.send("ATSH$header")
        // Long replies come in pieces; the adapter must ask this computer for the rest ("flow control").
        // For non-engine addresses it does not know where to send that, so tell it.
        t.send("ATFCSH$header")
        t.send("ATFCSD300000")
        t.send("ATFCSM1")
        return try {
            val pre = session?.let { "[$it → " + ObdParser.lines(t.send(it, 3000)).joinToString(" ") + "] " } ?: ""
            pre + ObdParser.lines(t.send(command, 5000)).joinToString(" | ")
        } finally {
            t.send("ATFCSM0")
            t.send("ATSH7DF")
        }
    }

    /**
     * Listens to everything the car's computers broadcast to each other for [ms]
     * (speed, temperatures, tyre pressures… are often sent this way). Returns ID → payloads in order.
     */
    suspend fun listen(ms: Long, only: List<String> = emptyList()): Map<String, List<String>> {
        t.send("ATH1")
        val raw = try {
            if (only.isEmpty()) {
                var r = t.monitor("STMA", ms)
                if (r.trim().startsWith("?")) r = t.monitor("ATMA", ms)
                r
            } else listenOnly(ms, only)
        } finally {
            runCatching { t.send("ATH0") }
        }
        return ObdParser.monitor(raw)
    }

    /** null = not known yet; the MX+ (STN chip) can filter several IDs at once, a plain ELM327 one at a time. */
    private var stn: Boolean? = null

    private suspend fun listenOnly(ms: Long, ids: List<String>): String {
        if (stn != false) {
            val ok = !t.send("STFCP").contains("?")
            stn = ok
            if (ok) {
                try {
                    for (id in ids) t.send("STFAP $id,7FF")
                    return t.monitor("STMA", ms)
                } finally { runCatching { t.send("STFCP") } }
            }
        }
        val sb = StringBuilder()
        try {
            for (id in ids) { t.send("ATCRA$id"); sb.append(t.monitor("ATMA", ms / ids.size)).append('\r') }
        } finally { runCatching { t.send("ATAR") } }
        return sb.toString()
    }

    fun close() = t.close()
}
