package com.patrolmode.obd

/** Standard SAE J1979 mode-01 PIDs used by the app, with their formulas. */
enum class Pid(val code: Int, val decode: (List<Int>) -> Double) {
    ENGINE_LOAD(0x04, { d -> d[0] * 100.0 / 255 }),
    COOLANT_TEMP(0x05, { d -> d[0] - 40.0 }),
    STFT_B1(0x06, { d -> (d[0] - 128) * 100.0 / 128 }),
    LTFT_B1(0x07, { d -> (d[0] - 128) * 100.0 / 128 }),
    STFT_B2(0x08, { d -> (d[0] - 128) * 100.0 / 128 }),
    LTFT_B2(0x09, { d -> (d[0] - 128) * 100.0 / 128 }),
    MAP(0x0B, { d -> d[0].toDouble() }),
    RPM(0x0C, { d -> (d[0] * 256 + d[1]) / 4.0 }),
    SPEED(0x0D, { d -> d[0].toDouble() }),
    TIMING(0x0E, { d -> d[0] / 2.0 - 64 }),
    INTAKE_TEMP(0x0F, { d -> d[0] - 40.0 }),
    MAF(0x10, { d -> (d[0] * 256 + d[1]) / 100.0 }),
    THROTTLE(0x11, { d -> d[0] * 100.0 / 255 }),
    FUEL_LEVEL(0x2F, { d -> d[0] * 100.0 / 255 }),
    MODULE_VOLTAGE(0x42, { d -> (d[0] * 256 + d[1]) / 1000.0 }),
    AMBIENT_TEMP(0x46, { d -> d[0] - 40.0 }),
    OIL_TEMP(0x5C, { d -> d[0] - 40.0 }),
    /** Odometer, newer cars only (2019+ standard); most 2014 cars do not answer. */
    ODOMETER(0xA6, { d -> ((d[0].toLong() shl 24) or (d[1].toLong() shl 16) or (d[2].toLong() shl 8) or d[3].toLong()) / 10.0 });

    val command: String get() = "01%02X".format(code)
    val minBytes: Int get() = when (this) { RPM, MAF, MODULE_VOLTAGE -> 2; ODOMETER -> 4; else -> 1 }
}

/** Snapshot of everything the dashboard shows. Null = not read / not supported. */
data class CarData(
    val rpm: Double? = null,
    val speed: Double? = null,
    val coolant: Double? = null,
    val intake: Double? = null,
    val oil: Double? = null,
    val atf: Double? = null,
    /** Tyre pressures in PSI: front-left, front-right, rear-left, rear-right. */
    val tires: List<Double?>? = null,
    val load: Double? = null,
    val throttle: Double? = null,
    val maf: Double? = null,
    val map: Double? = null,
    val timing: Double? = null,
    val fuelLevel: Double? = null,
    val voltage: Double? = null,
    val ambient: Double? = null,
    val stftB1: Double? = null,
    val ltftB1: Double? = null,
    val stftB2: Double? = null,
    val ltftB2: Double? = null,
    val milOn: Boolean? = null,
    val timestamp: Long = System.currentTimeMillis(),
) {
    /**
     * Fuel flow in litres/hour, from MAF assuming petrol stoichiometric 14.7:1 and density 0.74 kg/L.
     * This is an estimate; the Y62 runs richer under heavy load.
     */
    val fuelLph: Double? get() = maf?.let { it / 14.7 / 740.0 * 3600.0 }
}
