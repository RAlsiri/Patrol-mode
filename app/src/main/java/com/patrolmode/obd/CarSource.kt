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
    suspend fun raw(header: String, command: String, session: String? = null): String?
    suspend fun vin(): String?
    /** Readings stored with the fault code (mode 02). */
    suspend fun freezeFrame(): FreezeFrame?
    /** Misfire counters per cylinder (mode 06). */
    suspend fun misfires(): List<Misfire>?
    fun stop()
}

/** Nissan engine readings polled on every refresh (confirmed ones only). */
val NISSAN_FAST = listOf("221201")

/** Nissan engine readings that changed between idle and 2,000 rpm: watched in the Lab to name them. */
val NISSAN_WATCH = listOf(
    "221103", "221106", "221107", "221108", "221110", "221117", "22111A", "22111B", "22111E",
    "221123", "221124", "221126", "221135", "22113C", "22114E", "22114F", "221162", "221163",
    "221178", "221182", "221201", "221204", "221206", "221207", "221208", "221209", "22120D",
    "22120E", "22120F", "221210", "221218", "221219", "221223", "221225", "221246", "221265",
    "221302", "221307", "22130B",
)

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
        if (elm.noStandardData) return nissanPoll()
        // Fast values every poll; slow values every 5th poll to keep the refresh rate high.
        val slow = tick % 5 == 1
        val fast = listOf(Pid.RPM, Pid.SPEED, Pid.COOLANT_TEMP, Pid.ENGINE_LOAD, Pid.THROTTLE, Pid.MAF)
        val slowList = listOf(Pid.INTAKE_TEMP, Pid.OIL_TEMP, Pid.MAP, Pid.TIMING, Pid.FUEL_LEVEL, Pid.MODULE_VOLTAGE,
            Pid.AMBIENT_TEMP, Pid.STFT_B1, Pid.LTFT_B1, Pid.STFT_B2, Pid.LTFT_B2)
        // One request carries up to 6 readings, so the gauges refresh several times faster.
        val v = elm.readMany(if (slow) fast + slowList else fast)
        return CarData(
            rpm = v[Pid.RPM], speed = v[Pid.SPEED], coolant = v[Pid.COOLANT_TEMP],
            load = v[Pid.ENGINE_LOAD], throttle = v[Pid.THROTTLE], maf = v[Pid.MAF],
            intake = v[Pid.INTAKE_TEMP], oil = v[Pid.OIL_TEMP], map = v[Pid.MAP], timing = v[Pid.TIMING],
            fuelLevel = v[Pid.FUEL_LEVEL], voltage = v[Pid.MODULE_VOLTAGE], ambient = v[Pid.AMBIENT_TEMP],
            stftB1 = v[Pid.STFT_B1], ltftB1 = v[Pid.LTFT_B1], stftB2 = v[Pid.STFT_B2], ltftB2 = v[Pid.LTFT_B2],
            atf = if (slow && atfPid.enabled) readAtf() else null,
            tires = if (tick % 25 == 1 && tirePid.enabled) readTires() else null,
            milOn = if (slow) elm.milOn() else null,
        )
    }

    /**
     * GCC Patrol: the engine computer gives no standard data, only Nissan's own (session C0, service 22).
     * Found in the car: 22 1201 = engine speed × 12.5 rpm (675 at idle, 1825 revved).
     * More readings are added here once they are confirmed in the car.
     */
    private suspend fun nissanPoll(): CarData {
        // The car's own network, as the dashboard hears it (found in the car):
        //   180 bytes 0-1 = engine speed × 1/8 rpm, 354 bytes 0-1 = vehicle speed × 0.01 km/h.
        val heard = runCatching { elm.listen(350, listOf("180", "354")) }.getOrDefault(emptyMap())
        fun word(id: String) = heard[id]?.lastOrNull()?.split(' ')?.takeIf { it.size >= 2 }
            ?.let { it[0].toInt(16) * 256 + it[1].toInt(16) }
        var rpm = word("180")?.let { it / 8.0 }
        var maf: Double? = null
        // Ask the engine computer (Nissan session C0) for: engine speed if the network gave none
        // (22 1201 × 12.5 rpm), and every 3rd refresh the air flow (22 1209 × 0.01 g/s: 5.3 at idle).
        val ask = buildList { if (rpm == null) add("221201"); if (tick % 3 == 1) add("221209") }
        if (ask.isNotEmpty()) elm.rawMany("7E0", ask, "10C0") { c, r ->
            ObdParser.messages(r.replace("|", "\r")).firstOrNull()?.let { b ->
                if (b.size >= 5 && b[0] == 0x62) {
                    val w = b[3] * 256 + b[4]
                    if (c == "221201") rpm = w * 12.5 else maf = w / 100.0
                }
            }
        }
        return CarData(
            rpm = rpm,
            maf = maf,
            speed = word("354")?.let { it / 100.0 },
            tires = if (tick % 25 == 1 && tirePid.enabled) readTires() else null,
        )
    }

    private suspend fun readTires(): List<Double?>? = try {
        val raw = elm.raw(tirePid.header, tirePid.command)
        // Whole reply, with multi-frame pieces joined in order (length line skipped).
        val bytes = ObdParser.messages(raw.replace("|", "\r")).firstOrNull().orEmpty()
        tirePid.bytes.map { i -> bytes.getOrNull(i)?.let { it * tirePid.scale + tirePid.offset } }
    } catch (e: Exception) { null }

    private suspend fun readAtf(): Double? = try {
        val raw = elm.raw(atfPid.header, atfPid.command)
        // Whole reply, with multi-frame pieces joined in order (length line skipped).
        val bytes = ObdParser.messages(raw.replace("|", "\r")).firstOrNull().orEmpty()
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
    override suspend fun raw(header: String, command: String, session: String?): String? =
        runCatching { elm.raw(header, command, session) }.getOrElse { "ERROR: ${it.message}" }
    override suspend fun vin() = elm.vin()
    override suspend fun freezeFrame() = runCatching { elm.freezeFrame() }.getOrNull()
    val noStandardData get() = elm.noStandardData
    suspend fun fastTimeout(on: Boolean) = elm.fastTimeout(on)
    suspend fun listen(ms: Long) = elm.listen(ms)
    suspend fun rawMany(header: String, commands: List<String>, session: String? = null, onReply: suspend (String, String) -> Unit) =
        elm.rawMany(header, commands, session, onReply)
    override suspend fun misfires() = runCatching { elm.misfires() }.getOrNull()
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
        // Includes short stops, so the 0–100 timer can be tried in the demo.
        val speed = max(0.0, 60 + 80 * sin(t / 25))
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
    override suspend fun freezeFrame() = if (cleared) null else FreezeFrame("P0174",
        CarData(rpm = 2350.0, speed = 104.0, coolant = 96.0, load = 61.0, throttle = 24.0, intake = 52.0, map = 58.0,
            stftB1 = 3.1, ltftB1 = 4.7, stftB2 = 11.7, ltftB2 = 18.8))
    // Cylinder 3 misfires, matching the demo P0303 code.
    override suspend fun misfires() = (1..8).map { c ->
        if (cleared) Misfire(c, 0, 0) else Misfire(c, if (c == 3) 46 else listOf(0, 0, 1, 0, 0, 2, 0, 0)[c - 1], if (c == 3) 31 else 0)
    }
    override suspend fun odometer(): Double? = null
    override suspend fun raw(header: String, command: String, session: String?): String? = null
    override fun stop() {}
}
