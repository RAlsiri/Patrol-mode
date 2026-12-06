package com.patrolmode

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.patrolmode.data.Alert
import com.patrolmode.data.DtcLibrary
import com.patrolmode.data.Rules
import com.patrolmode.data.ServiceItem
import com.patrolmode.data.Settings
import com.patrolmode.data.Severity
import com.patrolmode.data.Speaker
import com.patrolmode.obd.BluetoothTransport
import com.patrolmode.obd.CarData
import com.patrolmode.obd.CarSource
import com.patrolmode.obd.DemoCarSource
import com.patrolmode.obd.Elm327
import com.patrolmode.obd.FaultCodes
import com.patrolmode.obd.RealCarSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

sealed interface Conn {
    data object Off : Conn
    data object Connecting : Conn
    data class On(val label: String) : Conn
    data class Failed(val message: String) : Conn
}

data class Trip(
    val startedAt: Long = System.currentTimeMillis(),
    val km: Double = 0.0,
    val litres: Double = 0.0,
    val maxCoolant: Double? = null,
    val maxAtf: Double? = null,
    val maxSpeed: Double = 0.0,
) {
    val lPer100: Double? get() = if (km > 1) litres / km * 100 else null
}

class CarViewModel(app: Application) : AndroidViewModel(app) {

    val settings = Settings(app)
    private val speaker = Speaker(app)

    private val _conn = MutableStateFlow<Conn>(Conn.Off)
    val conn: StateFlow<Conn> = _conn.asStateFlow()

    private val _data = MutableStateFlow<CarData?>(null)
    val data: StateFlow<CarData?> = _data.asStateFlow()

    private val _faults = MutableStateFlow(FaultCodes())
    val faults: StateFlow<FaultCodes> = _faults.asStateFlow()

    private val _alerts = MutableStateFlow<List<Alert>>(emptyList())
    val alerts: StateFlow<List<Alert>> = _alerts.asStateFlow()

    private val _trip = MutableStateFlow(Trip())
    val trip: StateFlow<Trip> = _trip.asStateFlow()

    private val _arabic = MutableStateFlow(settings.arabic)
    val arabic: StateFlow<Boolean> = _arabic.asStateFlow()

    private val _services = MutableStateFlow(settings.serviceItems())
    val services: StateFlow<List<ServiceItem>> = _services.asStateFlow()

    private val _odometer = MutableStateFlow(settings.odometer)
    val odometer: StateFlow<Int> = _odometer.asStateFlow()

    /** Price per litre used for trip cost; changes when prices refresh or settings change. */
    private val _fuelPrice = MutableStateFlow(settings.effectiveFuelPrice)
    val fuelPrice: StateFlow<Float> = _fuelPrice.asStateFlow()

    private val _fuelStatus = MutableStateFlow<String?>(null)
    val fuelStatus: StateFlow<String?> = _fuelStatus.asStateFlow()

    init {
        // Official prices change on the 1st of each month; checking once a day is plenty.
        if (settings.fuelPriceAuto && System.currentTimeMillis() - settings.fuelPricesFetchedAt > 24 * 3600_000L) {
            refreshFuelPrices()
        }
    }

    fun refreshFuelPrices() {
        viewModelScope.launch {
            _fuelStatus.value = "…"
            _fuelStatus.value = try {
                settings.saveOfficialPrices(com.patrolmode.data.FuelPrices.fetch())
                null
            } catch (e: Exception) {
                e.message ?: "error"
            }
            fuelSettingsChanged()
        }
    }

    fun fuelSettingsChanged() { _fuelPrice.value = settings.effectiveFuelPrice }

    private var source: CarSource? = null
    private var loop: Job? = null
    private val lastSpoken = mutableMapOf<String, Long>()

    fun setArabic(v: Boolean) { settings.arabic = v; _arabic.value = v }

    fun setOdometer(km: Int) { settings.odometer = km; _odometer.value = km }

    fun markServiceDone(item: ServiceItem) {
        val updated = item.copy(lastDoneKm = _odometer.value)
        settings.saveService(updated)
        _services.value = settings.serviceItems()
    }

    fun setServiceInterval(item: ServiceItem, km: Int) {
        settings.saveService(item.copy(intervalKm = km))
        _services.value = settings.serviceItems()
    }

    fun resetTrip() { _trip.value = Trip() }

    fun connectDemo() = start(DemoCarSource())

    fun connectAdapter() {
        val addr = settings.adapterAddress ?: run {
            _conn.value = Conn.Failed(if (_arabic.value) "اختر جهاز OBD من الإعدادات أولاً" else "Choose your OBD adapter in Settings first")
            return
        }
        start(RealCarSource(Elm327(BluetoothTransport(addr)), settings.atfPid))
    }

    fun disconnect() {
        loop?.cancel()
        source?.stop()
        source = null
        _conn.value = Conn.Off
    }

    private fun start(s: CarSource) {
        disconnect()
        source = s
        _conn.value = Conn.Connecting
        loop = viewModelScope.launch {
            try {
                s.start()
                _conn.value = Conn.On(s.label)
                var lastPoll = System.currentTimeMillis()
                var lastFaultCheck = 0L
                while (isActive) {
                    val d = s.poll()
                    val now = System.currentTimeMillis()
                    merge(d)
                    accumulateTrip(d, (now - lastPoll) / 1000.0)
                    lastPoll = now
                    evaluate()
                    if (now - lastFaultCheck > 30_000) {
                        lastFaultCheck = now
                        checkFaults(s)
                    }
                    delay(if (s is DemoCarSource) 1000 else 150)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                s.stop()
                _conn.value = Conn.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    /** Slow values are only read every few polls, so keep the last known value. */
    private fun merge(n: CarData) {
        val o = _data.value
        _data.value = if (o == null) n else CarData(
            rpm = n.rpm ?: o.rpm, speed = n.speed ?: o.speed, coolant = n.coolant ?: o.coolant,
            intake = n.intake ?: o.intake, oil = n.oil ?: o.oil, atf = n.atf ?: o.atf,
            load = n.load ?: o.load, throttle = n.throttle ?: o.throttle, maf = n.maf ?: o.maf,
            map = n.map ?: o.map, timing = n.timing ?: o.timing, fuelLevel = n.fuelLevel ?: o.fuelLevel,
            voltage = n.voltage ?: o.voltage, ambient = n.ambient ?: o.ambient,
            stftB1 = n.stftB1 ?: o.stftB1, ltftB1 = n.ltftB1 ?: o.ltftB1,
            stftB2 = n.stftB2 ?: o.stftB2, ltftB2 = n.ltftB2 ?: o.ltftB2,
            milOn = n.milOn ?: o.milOn,
        )
    }

    private fun accumulateTrip(d: CarData, dtSec: Double) {
        if (dtSec <= 0 || dtSec > 10) return
        _trip.update { t ->
            t.copy(
                km = t.km + (d.speed ?: 0.0) * dtSec / 3600.0,
                litres = t.litres + (d.fuelLph ?: 0.0) * dtSec / 3600.0,
                maxCoolant = maxOf(t.maxCoolant ?: -99.0, d.coolant ?: -99.0).takeIf { it > -99 },
                maxAtf = maxOf(t.maxAtf ?: -99.0, d.atf ?: -99.0).takeIf { it > -99 },
                maxSpeed = maxOf(t.maxSpeed, d.speed ?: 0.0),
            )
        }
    }

    private fun evaluate() {
        val d = _data.value ?: return
        val list = Rules.check(d, settings.speedLimit)
        _alerts.value = list
        val now = System.currentTimeMillis()
        list.forEach { a ->
            val gap = if (a.severity == Severity.STOP) 30_000 else 120_000
            if (now - (lastSpoken[a.id] ?: 0) > gap) {
                lastSpoken[a.id] = now
                speak(if (_arabic.value) a.ar else a.en)
            }
        }
    }

    private suspend fun checkFaults(s: CarSource) {
        val f = runCatching { s.faults() }.getOrNull() ?: return
        val new = f.all - _faults.value.all.toSet()
        _faults.value = f
        if (new.isNotEmpty()) {
            val ar = _arabic.value
            val first = DtcLibrary.lookup(new.first())
            speak(
                if (ar) "تنبيه: كود عطل جديد ${new.first()}. ${first.ar}"
                else "Warning: new fault code ${new.first()}. ${first.en}"
            )
        }
    }

    fun refreshFaults() {
        val s = source ?: return
        viewModelScope.launch { checkFaults(s) }
    }

    fun clearFaults(onDone: (Boolean) -> Unit) {
        val s = source ?: return onDone(false)
        viewModelScope.launch {
            val ok = runCatching { s.clearFaults() }.getOrDefault(false)
            checkFaults(s)
            onDone(ok)
        }
    }

    private fun speak(text: String) {
        if (settings.voiceAlerts) speaker.say(text, _arabic.value)
    }

    override fun onCleared() {
        disconnect()
        speaker.shutdown()
    }
}
