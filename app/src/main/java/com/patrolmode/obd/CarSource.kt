package com.patrolmode.obd

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

data class FaultCodes(
    val stored: List<String> = emptyList(),
    val pending: List<String> = emptyList(),
    val permanent: List<String> = emptyList(),
) {
    val all: List<String> get() = (stored + pending + permanent).distinct()
}

/**
 * Manufacturer-specific request for transmission (ATF) temperature.
 * Nissan does not publish these, so they are user-configurable and found by testing on the car.
 * value = reply byte at [byteIndex] * [scale] + [offset]
 */
data class CustomPid(
    val header: String = "7E1",
    val command: String = "",
    val byteIndex: Int = 0,
    val scale: Double = 1.0,
    val offset: Double = -40.0,
) {
    val enabled: Boolean get() = command.isNotBlank()
}

/**
 * Nissan TPMS request (tyre pressure, from the body computer). Not published by Nissan,
 * so it is configured after finding it in the car with the Lab.
 * psi = reply byte * [scale] + [offset]; [bytes] are the reply positions for FL, FR, RL, RR.
 */
data class TireConfig(
    val header: String = "",
    val command: String = "",
    val bytes: List<Int> = listOf(0, 1, 2, 3),
    val scale: Double = 1.0,
    val offset: Double = 0.0,
) {
    val enabled: Boolean get() = header.isNotBlank() && command.isNotBlank()
}

interface CarSource {
    val label: String
    suspend fun start()
    suspend fun poll(): CarData
    suspend fun faults(): FaultCodes
    suspend fun clearFaults(): Boolean
    suspend fun readiness(): List<Monitor>?
    /** Odometer in km if the car reports it over OBD, else null. */
    suspend fun odometer(): Double?
    /** Raw request to one module, for finding manufacturer data. Null when not supported (demo). */
    suspend fun raw(header: String, command: String): String?
    suspend fun vin(): String?
    fun stop()
}

class RealCarSource(
    private val elm: Elm327,
    private val atfPid: CustomPid,
    private val tirePid: TireConfig = TireConfig(),
) : CarSource {
    override val label = "OBD"
    private var tick = 0

    override suspend fun start() = elm.init()

    override suspend fun poll(): CarData {
        tick++
        // Fast values every poll; slow values every 5th poll to keep the refresh rate high.
        val slow = tick % 5 == 1
        return CarData(
            rpm = elm.read(Pid.RPM),
            speed = elm.read(Pid.SPEED),
            coolant = elm.read(Pid.COOLANT_TEMP),
            load = elm.read(Pid.ENGINE_LOAD),
            throttle = elm.read(Pid.THROTTLE),
            maf = elm.read(Pid.MAF),
            intake = if (slow) elm.read(Pid.INTAKE_TEMP) else null,
            oil = if (slow) elm.read(Pid.OIL_TEMP) else null,
            map = if (slow) elm.read(Pid.MAP) else null,
            timing = if (slow) elm.read(Pid.TIMING) else null,
            fuelLevel = if (slow) elm.read(Pid.FUEL_LEVEL) else null,
            voltage = if (slow) elm.read(Pid.MODULE_VOLTAGE) else null,
            ambient = if (slow) elm.read(Pid.AMBIENT_TEMP) else null,
            stftB1 = if (slow) elm.read(Pid.STFT_B1) else null,
            ltftB1 = if (slow) elm.read(Pid.LTFT_B1) else null,
            stftB2 = if (slow) elm.read(Pid.STFT_B2) else null,
            ltftB2 = if (slow) elm.read(Pid.LTFT_B2) else null,
            atf = if (slow && atfPid.enabled) readAtf() else null,
            tires = if (tick % 25 == 1 && tirePid.enabled) readTires() else null,
            milOn = if (slow) elm.milOn() else null,
        )
    }

    private suspend fun readTires(): List<Double?>? = try {
        val raw = elm.raw(tirePid.header, tirePid.command)
        val bytes = ObdParser.lines(raw).flatMap { ObdParser.hexBytes(it.replace(Regex("^[0-9A-F]:"), "")) }
        tirePid.bytes.map { i -> bytes.getOrNull(i)?.let { it * tirePid.scale + tirePid.offset } }
    } catch (e: Exception) { null }

    private suspend fun readAtf(): Double? = try {
        val raw = elm.raw(atfPid.header, atfPid.command)
        val bytes = ObdParser.lines(raw).flatMap { ObdParser.hexBytes(it.replace(Regex("^[0-9A-F]:"), "")) }
        bytes.getOrNull(atfPid.byteIndex)?.let { it * atfPid.scale + atfPid.offset }
    } catch (e: Exception) { null }

    override suspend fun faults() = FaultCodes(
        stored = elm.storedDtcs(),
        pending = elm.pendingDtcs(),
        permanent = runCatching { elm.permanentDtcs() }.getOrDefault(emptyList()),
    )

    override suspend fun clearFaults() = elm.clearDtcs()
    override suspend fun readiness() = runCatching { elm.readiness() }.getOrNull()
    override suspend fun odometer() = runCatching { elm.read(Pid.ODOMETER) }.getOrNull()
    override suspend fun raw(header: String, command: String): String? =
        runCatching { elm.raw(header, command) }.getOrElse { "ERROR: ${it.message}" }
    override suspend fun vin() = elm.vin()
    override fun stop() = elm.close()
}

/** Simulated Patrol so the app can be tried before the adapter arrives. */
class DemoCarSource : CarSource {
    override val label = "DEMO"
    private var t = 0.0
    private var coolant = 70.0
    private var atf = 55.0
    private var cleared = false

    override suspend fun start() {}

    override suspend fun poll(): CarData {
        t += 1
        val speed = max(0.0, 70 + 50 * sin(t / 25))
        val rpm = 750 + speed * 22 + Random.nextDouble(-40.0, 40.0)
        coolant = min(92.0, coolant + 0.4)
        atf = min(88.0, atf + 0.25)
        val maf = 4 + rpm / 120
        return CarData(
            rpm = rpm, speed = speed, coolant = coolant + Random.nextDouble(-0.5, 0.5),
            intake = 47.0, oil = coolant + 6, atf = atf,
            load = 22 + speed / 4, throttle = 14 + speed / 6, maf = maf, map = 40.0, timing = 14.0,
            fuelLevel = 63.0, voltage = 14.1 + Random.nextDouble(-0.1, 0.1), ambient = 41.0,
            stftB1 = Random.nextDouble(-3.0, 3.0), ltftB1 = 2.3,
            stftB2 = Random.nextDouble(-3.0, 3.0), ltftB2 = 9.4,
            milOn = !cleared,
            // Rear-right is low to show the warning in the demo.
            tires = listOf(35.0, 35.0, 34.0, 27.0),
        )
    }

    override suspend fun faults() =
        if (cleared) FaultCodes() else FaultCodes(stored = listOf("P0174"), pending = listOf("P0303"))

    override suspend fun clearFaults(): Boolean { cleared = true; clearedAt = t; return true }

    /** After clearing, self-tests complete one by one as the demo "drives". */
    private var clearedAt = 0.0
    override suspend fun readiness(): List<Monitor> {
        val kinds = listOf(Monitor.Kind.MISFIRE, Monitor.Kind.FUEL, Monitor.Kind.COMPONENTS, Monitor.Kind.CATALYST,
            Monitor.Kind.EVAP, Monitor.Kind.O2_SENSOR, Monitor.Kind.O2_HEATER)
        val done = if (!cleared) kinds.size else ((t - clearedAt) / 20).toInt()
        return kinds.mapIndexed { i, k -> Monitor(k, complete = i < done) }
    }
    override suspend fun vin() = "DEMO0000000000000"
    override suspend fun odometer(): Double? = null
    override suspend fun raw(header: String, command: String): String? = null
    override fun stop() {}
}
