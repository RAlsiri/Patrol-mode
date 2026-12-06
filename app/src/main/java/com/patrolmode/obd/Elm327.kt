package com.patrolmode.obd

import java.io.IOException

/**
 * High-level OBD-II client over an ELM327-compatible transport.
 * The app only READS data. The only write command is clearing fault codes,
 * and the UI asks for confirmation first.
 */
class Elm327(private val t: ObdTransport) {

    var isCan = true
        private set
    var protocol: String = "?"
        private set
    private val unsupported = mutableSetOf<Pid>()

    suspend fun init() {
        t.connect()
        t.send("ATZ", 5000)          // reset
        t.send("ATE0")               // echo off
        t.send("ATL0")               // linefeeds off
        t.send("ATS1")               // spaces on (easier parsing)
        t.send("ATH0")               // headers off
        t.send("ATAT1")              // adaptive timing
        t.send("ATSP0")              // auto protocol (Y62 uses ISO 15765-4 CAN)
        // First real request triggers the protocol search.
        val r = t.send("0100", 10000)
        if (ObdParser.pidData(r, 1, 0) == null) throw IOException("Car not responding. Is the ignition ON?")
        protocol = ObdParser.lines(t.send("ATDPN")).firstOrNull()?.removePrefix("A") ?: "?"
        // Protocols 6-9 (and A/B/C user CAN) are CAN.
        isCan = protocol.firstOrNull()?.let { it in "6789ABC" } ?: true
    }

    suspend fun read(pid: Pid): Double? {
        if (pid in unsupported) return null
        val raw = t.send(pid.command)
        val data = ObdParser.pidData(raw, 1, pid.code)
        if (data == null || data.size < pid.minBytes) {
            if (ObdParser.isError(raw)) unsupported += pid
            return null
        }
        return pid.decode(data)
    }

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
    suspend fun raw(header: String, command: String): String {
        t.send("ATSH$header")
        return try { t.send(command, 4000) } finally { t.send("ATSH7DF") }
    }

    fun close() = t.close()
}
