package com.patrolmode.data

import com.patrolmode.obd.CarData

/**
 * 0–100 km/h and 1/4-mile (402 m) timer from OBD speed.
 * Arms when the car is stopped, starts on the first movement, and interpolates the
 * exact crossing moment between readings. OBD speed is whole km/h and slightly delayed,
 * so results are close but not as exact as a GPS timing box.
 */
class PerfTimer {
    enum class State { WAITING, READY, RUNNING, DONE }

    data class Result(val t100: Double?, val quarter: Double?, val quarterSpeed: Double?, val peakWheelHp: Double?)

    var state = State.WAITING
        private set
    var elapsed = 0.0
        private set
    var distance = 0.0
        private set
    var t100: Double? = null
        private set
    var quarter: Double? = null
        private set
    var quarterSpeed: Double? = null
        private set
    var peakWheelHp: Double? = null
        private set

    private var stoppedSince: Long? = null
    private var startMs = 0L
    private var lastMs = 0L
    private var lastSpeed = 0.0
    private val window = ArrayDeque<Pair<Long, Double>>()

    /** Feed every speed reading. Returns a finished result once, when the run ends. */
    fun update(ms: Long, speed: Double, massKg: Double): Result? {
        when (state) {
            State.WAITING, State.DONE -> {
                if (speed < 1) {
                    if (stoppedSince == null) stoppedSince = ms
                    if (ms - stoppedSince!! >= 1000) reset(State.READY)
                } else stoppedSince = null
            }
            State.READY -> if (speed >= 1) {
                // Movement started somewhere between the last reading (0) and now.
                state = State.RUNNING
                startMs = lastMs.takeIf { it > 0 && ms - it < 1000 } ?: ms
                distance = 0.0
            }
            State.RUNNING -> {
                val dt = (ms - lastMs) / 1000.0
                if (dt <= 0 || dt > 2) { reset(State.WAITING); return null }
                val prevElapsed = (lastMs - startMs) / 1000.0
                val prevDist = distance
                distance += (lastSpeed + speed) / 2 / 3.6 * dt
                elapsed = (ms - startMs) / 1000.0
                if (t100 == null && speed >= 100 && lastSpeed < 100) {
                    t100 = prevElapsed + dt * (100 - lastSpeed) / (speed - lastSpeed)
                }
                if (quarter == null && distance >= QUARTER_M) {
                    val f = (QUARTER_M - prevDist) / (distance - prevDist)
                    quarter = prevElapsed + dt * f
                    quarterSpeed = lastSpeed + (speed - lastSpeed) * f
                }
                wheelHp(ms, speed, massKg)?.let { hp -> if (hp > (peakWheelHp ?: 0.0)) peakWheelHp = hp }
                when {
                    quarter != null && t100 != null -> { state = State.DONE; lastMs = ms; lastSpeed = speed; return result() }
                    speed < lastSpeed - 8 || speed < 1 -> {
                        // Lifted off or braked: keep whatever was reached.
                        state = State.DONE; lastMs = ms; lastSpeed = speed
                        return if (t100 != null) result() else null
                    }
                }
            }
        }
        lastMs = ms
        lastSpeed = speed
        return null
    }

    private fun result() = Result(t100, quarter, quarterSpeed, peakWheelHp)

    /** Power at the wheels from acceleration over the last ~1 s, plus air and rolling drag. */
    private fun wheelHp(ms: Long, speed: Double, mass: Double): Double? {
        window.addLast(ms to speed)
        while (window.size > 2 && ms - window.first().first > 1000) window.removeFirst()
        val (t0, v0) = window.first()
        val dt = (ms - t0) / 1000.0
        if (dt < 0.5) return null
        val v = speed / 3.6
        val a = (speed - v0) / 3.6 / dt
        if (a <= 0) return null
        val watts = mass * a * v + 0.5 * 1.2 * CDA * v * v * v + 0.015 * mass * 9.81 * v
        return watts / 745.7
    }

    private fun reset(to: State) {
        state = to
        elapsed = 0.0; distance = 0.0
        t100 = null; quarter = null; quarterSpeed = null; peakWheelHp = null
        window.clear()
        stoppedSince = null
    }

    companion object {
        const val QUARTER_M = 402.336
        /** Drag area of a Y62 (Cd about 0.37 × frontal area about 3.3 m²). */
        const val CDA = 1.22
        /** Curb weight about 2,750 kg plus driver and fuel. */
        const val DEFAULT_MASS = 2900.0

        /**
         * Rough engine power from the air flow (MAF): fuel burnt ≈ air / 12.5 at full throttle,
         * about 0.069 g of fuel per hp per second. Only meaningful at full throttle.
         */
        fun engineHp(d: CarData): Double? = d.maf?.let { it / 12.5 / 0.069 }
    }
}

/** One reading per second for graphs and the export file. */
data class Sample(
    val t: Long,
    val speed: Double?, val rpm: Double?, val coolant: Double?, val atf: Double?, val oil: Double?,
    val voltage: Double?, val ltftB1: Double?, val ltftB2: Double?, val load: Double?, val maf: Double?,
) {
    companion object {
        fun of(d: CarData, t: Long = System.currentTimeMillis()) =
            Sample(t, d.speed, d.rpm, d.coolant, d.atf, d.oil, d.voltage, d.ltftB1, d.ltftB2, d.load, d.maf)

        const val CSV_HEADER = "time,speed_kmh,rpm,coolant_c,gearbox_c,oil_c,battery_v,fuel_trim_b1,fuel_trim_b2,load_pct,maf_gs"

        fun csv(list: List<Sample>): String = buildString {
            append(CSV_HEADER).append('\n')
            val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
            fun n(x: Double?) = x?.let { "%.1f".format(java.util.Locale.US, it) } ?: ""
            list.forEach { s ->
                append(fmt.format(java.util.Date(s.t))).append(',')
                append(listOf(s.speed, s.rpm, s.coolant, s.atf, s.oil, s.voltage, s.ltftB1, s.ltftB2, s.load, s.maf)
                    .joinToString(",") { n(it) }).append('\n')
            }
        }
    }
}

/** Which value a graph shows, with its normal range for colouring. */
enum class Metric(val en: String, val ar: String, val unit: String, val get: (Sample) -> Double?, val warn: Double?, val danger: Double?) {
    COOLANT("Engine temp", "حرارة المكينة", "°C", { it.coolant }, 103.0, 110.0),
    ATF("Gearbox temp", "حرارة الجير", "°C", { it.atf }, 105.0, 120.0),
    OIL("Oil temp", "حرارة الزيت", "°C", { it.oil }, 125.0, 135.0),
    SPEED("Speed", "السرعة", "km/h", { it.speed }, null, null),
    RPM("RPM", "الدوران", "rpm", { it.rpm }, 5500.0, 6200.0),
    VOLT("Battery", "البطارية", "V", { it.voltage }, null, null),
    TRIM1("Fuel mix bank 1", "خلطة البترول 1", "%", { it.ltftB1 }, 10.0, 15.0),
    TRIM2("Fuel mix bank 2", "خلطة البترول 2", "%", { it.ltftB2 }, 10.0, 15.0),
    LOAD("Engine load", "حمل المكينة", "%", { it.load }, null, null),
}
