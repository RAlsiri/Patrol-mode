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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.patrolmode.data.FaultRecord
import com.patrolmode.data.RepairCheck
import com.patrolmode.data.RepairStore

sealed interface Conn {
    data object Off : Conn
    data object Connecting : Conn
    /** Car is off: the app waits in the background and connects by itself when the car starts. */
    data object Waiting : Conn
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

    /** True when the car itself reports the odometer over OBD. */
    private val _odometerFromCar = MutableStateFlow(false)
    val odometerFromCar: StateFlow<Boolean> = _odometerFromCar.asStateFlow()

    /** Price per litre used for trip cost; changes when prices refresh or settings change. */
    private val _fuelPrice = MutableStateFlow(settings.effectiveFuelPrice)
    val fuelPrice: StateFlow<Float> = _fuelPrice.asStateFlow()

    /** Car self-tests (readiness monitors), read at every start-up scan. */
    private val _monitors = MutableStateFlow<List<com.patrolmode.obd.Monitor>?>(null)

    /** Green / yellow / red per system, recomputed on every poll. */
    private val _health = MutableStateFlow<com.patrolmode.data.HealthReport?>(null)
    val health: StateFlow<com.patrolmode.data.HealthReport?> = _health.asStateFlow()

    /** Start-up scan progress: step index (0..SCAN_STEPS), or null when no scan is running. */
    private val _scanStep = MutableStateFlow<Int?>(null)
    val scanStep: StateFlow<Int?> = _scanStep.asStateFlow()

    /** Result of the last full scan (kept until the next one). */
    private val _lastScan = MutableStateFlow<com.patrolmode.data.HealthReport?>(null)
    val lastScan: StateFlow<com.patrolmode.data.HealthReport?> = _lastScan.asStateFlow()

    /* ---------- Freeze frame, misfires, graphs, performance ---------- */

    private val _freeze = MutableStateFlow<com.patrolmode.obd.FreezeFrame?>(null)
    val freeze: StateFlow<com.patrolmode.obd.FreezeFrame?> = _freeze.asStateFlow()

    private val _misfires = MutableStateFlow<List<com.patrolmode.obd.Misfire>?>(null)
    val misfires: StateFlow<List<com.patrolmode.obd.Misfire>?> = _misfires.asStateFlow()

    /** Last hour, one reading per second. */
    private val _samples = MutableStateFlow<List<com.patrolmode.data.Sample>>(emptyList())
    val samples: StateFlow<List<com.patrolmode.data.Sample>> = _samples.asStateFlow()

    data class PerfView(
        val state: com.patrolmode.data.PerfTimer.State = com.patrolmode.data.PerfTimer.State.WAITING,
        val elapsed: Double = 0.0, val distance: Double = 0.0,
        val t100: Double? = null, val quarter: Double? = null, val quarterSpeed: Double? = null,
        val wheelHp: Double? = null, val engineHp: Double? = null, val peakEngineHp: Double? = null,
        val last: com.patrolmode.data.PerfTimer.Result? = null, val newBest: Boolean = false,
    )
    private val perfTimer = com.patrolmode.data.PerfTimer()
    private val _perf = MutableStateFlow(PerfView())
    val perf: StateFlow<PerfView> = _perf.asStateFlow()

    private fun updatePerf(d: CarData, now: Long) {
        val speed = d.speed ?: return
        val finished = perfTimer.update(now, speed, com.patrolmode.data.PerfTimer.DEFAULT_MASS)
        val eng = com.patrolmode.data.PerfTimer.engineHp(d)
        val p = _perf.value
        // Peak engine power only counts at (nearly) full throttle.
        val peak = if (eng != null && (d.throttle ?: 0.0) > 70) maxOf(p.peakEngineHp ?: 0.0, eng) else p.peakEngineHp
        var newBest = p.newBest && perfTimer.state == com.patrolmode.data.PerfTimer.State.DONE
        if (finished != null && !demo) {
            newBest = false
            val s = settings
            finished.t100?.let { if (s.bestT100 == 0f || it < s.bestT100) { s.bestT100 = it.toFloat(); newBest = true } }
            finished.quarter?.let { if (s.bestQuarter == 0f || it < s.bestQuarter) {
                s.bestQuarter = it.toFloat(); s.bestQuarterSpeed = (finished.quarterSpeed ?: 0.0).toFloat(); newBest = true } }
            finished.peakWheelHp?.let { if (it > s.bestWheelHp) s.bestWheelHp = it.toFloat() }
            finished.t100?.let { t ->
                speak(if (_arabic.value) "صفر لمية في ${"%.1f".format(t)} ثانية" + (if (newBest) "، رقم قياسي جديد!" else "")
                    else "Zero to one hundred in ${"%.1f".format(t)} seconds" + (if (newBest) ", new best!" else ""))
            }
        }
        _perf.value = PerfView(perfTimer.state, perfTimer.elapsed, perfTimer.distance, perfTimer.t100, perfTimer.quarter,
            perfTimer.quarterSpeed, perfTimer.peakWheelHp, eng, peak, finished ?: p.last, newBest)
    }

    fun resetPeakPower() { _perf.value = _perf.value.copy(peakEngineHp = null) }

    private var lastSampleAt = 0L
    private fun record(d: CarData, now: Long) {
        if (now - lastSampleAt < 1000) return
        lastSampleAt = now
        _samples.value = (_samples.value + com.patrolmode.data.Sample.of(d, now)).takeLast(3600)
    }

    /** Writes the recorded readings to a CSV file and opens the share sheet (WhatsApp, email…). */
    fun exportRecording(ctx: android.content.Context): Boolean {
        val list = _samples.value
        if (list.isEmpty()) return false
        val dir = java.io.File(ctx.cacheDir, "exports").apply { mkdirs() }
        val name = "patrol-" + java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date()) + ".csv"
        val f = java.io.File(dir, name)
        f.writeText(com.patrolmode.data.Sample.csv(list))
        val uri = androidx.core.content.FileProvider.getUriForFile(ctx, "com.patrolmode.files", f)
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(android.content.Intent.EXTRA_STREAM, uri)
            putExtra(android.content.Intent.EXTRA_SUBJECT, "Patrol Y62 data $name")
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(android.content.Intent.createChooser(send, name).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }

    fun clearRecording() { _samples.value = emptyList() }

    /** Re-read misfire counters (button on the Faults page). */
    fun refreshMisfires() {
        val s = source ?: return
        viewModelScope.launch { _misfires.value = adapterLock.withLock { s.misfires() } ?: _misfires.value }
    }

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

    private val repairStore = RepairStore(app)

    private val _history = MutableStateFlow(repairStore.loadHistory())
    val history: StateFlow<List<FaultRecord>> = _history.asStateFlow()

    private val _repair = MutableStateFlow(repairStore.loadCheck()?.let { it.copy(kmDriven = repairStore.totalKm - it.startKm) })
    val repair: StateFlow<RepairCheck?> = _repair.asStateFlow()

    private var totalKm = repairStore.totalKm
    private var savedKm = totalKm

    /** The demo must never write to the real car's history, odometer, trips or best times. */
    private val demo: Boolean get() = source is DemoCarSource
    /** Km driven in the demo (kept apart from the real odometer). */
    private var demoKm = 0.0
    private fun kmNow() = if (demo) demoKm else totalKm

    init {
        // Older versions let the demo save into the fault history, trips, odometer and best times.
        // No real car has been connected yet, so clear that once.
        if (!settings.demoDataCleaned) {
            repairStore.saveHistory(emptyList()); _history.value = emptyList()
            repairStore.saveCheck(null); _repair.value = null
            settings.saveTrips(emptyList())
            settings.bestT100 = 0f; settings.bestQuarter = 0f; settings.bestQuarterSpeed = 0f; settings.bestWheelHp = 0f
            settings.odometerAtKm = totalKm.toFloat()
            settings.demoDataCleaned = true
        }
    }

    /** Leaving the demo: throw away everything it showed and go back to the real saved data. */
    private fun leaveDemo() {
        _history.value = repairStore.loadHistory()
        _repair.value = repairStore.loadCheck()?.let { it.copy(kmDriven = totalKm - it.startKm) }
        _faults.value = FaultCodes(); _freeze.value = null; _misfires.value = null; _monitors.value = null
        _data.value = null; _alerts.value = emptyList(); _health.value = null; _lastScan.value = null
        _samples.value = emptyList(); _perf.value = PerfView(); _trip.value = Trip()
        demoKm = 0.0
    }

    init { refreshOdometer() }

    /* ---------- Location, places, prayer ---------- */

    val locationTracker = com.patrolmode.data.LocationTracker(app)
    private val placesStore = com.patrolmode.data.Places(app)

    private val _places = MutableStateFlow(placesStore.load())
    val places: StateFlow<List<com.patrolmode.data.Place>> = _places.asStateFlow()

    private val _startPoint = MutableStateFlow(placesStore.startPoint)
    val startPoint: StateFlow<com.patrolmode.data.Place?> = _startPoint.asStateFlow()

    /** Current coordinates: live GPS, or the last saved fix. */
    fun coords(): Pair<Double, Double>? =
        locationTracker.location.value?.let { it.latitude to it.longitude } ?: locationTracker.lastSaved

    fun startLocation() = locationTracker.start()

    fun saveCurrentPlace(name: String): Boolean {
        val (lat, lon) = coords() ?: return false
        val list = _places.value + com.patrolmode.data.Place(name.ifBlank { "📍" }, lat, lon)
        _places.value = list; placesStore.save(list)
        return true
    }

    fun deletePlace(place: com.patrolmode.data.Place) {
        val list = _places.value - place
        _places.value = list; placesStore.save(list)
    }

    fun markStartPoint(): Boolean {
        val (lat, lon) = coords() ?: return false
        val pl = com.patrolmode.data.Place("start", lat, lon)
        placesStore.startPoint = pl; _startPoint.value = pl
        return true
    }

    fun clearStartPoint() { placesStore.startPoint = null; _startPoint.value = null }

    /* ---------- Theme: day colours between sunrise and maghrib (from the prayer times) ---------- */

    private val _daylight = MutableStateFlow(isDaylight())
    val daylight: StateFlow<Boolean> = _daylight.asStateFlow()
    private val _themeTick = MutableStateFlow(0)
    val themeTick: StateFlow<Int> = _themeTick.asStateFlow()

    private fun isDaylight(): Boolean {
        val now = java.util.Date()
        val c = coords()
        if (c == null) { val h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY); return h in 6..17 }
        val t = com.patrolmode.data.Prayer.forDay(c.first, c.second).times.toMap()
        val rise = t[com.patrolmode.data.PrayerName.SUNRISE] ?: return true
        val set = t[com.patrolmode.data.PrayerName.MAGHRIB] ?: return true
        return now.after(rise) && now.before(set)
    }

    /** The theme to show right now. */
    fun currentTheme(): com.patrolmode.ui.AppTheme {
        val dark = runCatching { com.patrolmode.ui.AppTheme.valueOf(settings.darkTheme) }.getOrDefault(com.patrolmode.ui.AppTheme.GOLD)
        val light = runCatching { com.patrolmode.ui.AppTheme.valueOf(settings.lightTheme) }.getOrDefault(com.patrolmode.ui.AppTheme.SAND)
        return when (settings.themeMode) {
            "dark" -> dark
            "light" -> light
            else -> if (_daylight.value) light else dark
        }
    }

    fun themeChanged() { _themeTick.value++ }

    /* ---------- Parking, date reminders, speed cameras, GPS speed, car photo ---------- */

    private val extras = com.patrolmode.data.ExtrasStore(app)

    private val _parking = MutableStateFlow(extras.parking)
    val parking: StateFlow<com.patrolmode.data.ParkSpot?> = _parking.asStateFlow()

    /** Saves where the car is. Auto = called when the car is switched off. */
    fun saveParking(auto: Boolean): Boolean {
        if (auto && demo) return false
        val l = locationTracker.location.value
        val fresh = l != null && System.currentTimeMillis() - l.time < 3 * 60_000
        val (lat, lon) = if (fresh) l!!.latitude to l.longitude else if (auto) return false else coords() ?: return false
        val prev = _parking.value
        // Ignore repeats within a few minutes (adapter reconnecting).
        if (auto && prev != null && prev.auto && System.currentTimeMillis() - prev.time < 5 * 60_000) return false
        val spot = com.patrolmode.data.ParkSpot(lat, lon, System.currentTimeMillis(), auto)
        _parking.value = spot; extras.parking = spot
        return true
    }

    fun clearParking() { _parking.value = null; extras.parking = null }

    private val _reminders = MutableStateFlow(extras.reminders())
    val reminders: StateFlow<List<com.patrolmode.data.DateReminder>> = _reminders.asStateFlow()

    fun setReminderDate(r: com.patrolmode.data.DateReminder, date: Long) {
        val l = _reminders.value.map { if (it.id == r.id) it.copy(date = date) else it }
        _reminders.value = l; extras.saveReminders(l); _health.value = computeHealth()
    }

    fun addReminder(title: String, date: Long) {
        val r = com.patrolmode.data.DateReminder("c" + System.currentTimeMillis(), title, title, date, custom = true)
        val l = _reminders.value + r
        _reminders.value = l; extras.saveReminders(l); _health.value = computeHealth()
    }

    fun deleteReminder(r: com.patrolmode.data.DateReminder) {
        val l = _reminders.value - r
        _reminders.value = l; extras.saveReminders(l); _health.value = computeHealth()
    }

    /** Spoken + notification once a day for reminders that are close or overdue. */
    private fun checkReminders() {
        val today = System.currentTimeMillis() / 86_400_000L
        val ar = _arabic.value
        _reminders.value.forEach { r ->
            val left = r.daysLeft() ?: return@forEach
            if (left > com.patrolmode.data.DateReminder.WARN_DAYS || extras.lastNotified(r.id) == today) return@forEach
            if (left in 1..com.patrolmode.data.DateReminder.WARN_DAYS && left !in setOf(30, 14, 7, 3, 1)) return@forEach
            extras.setNotified(r.id, today)
            val msg = when {
                left < 0 -> if (ar) "${r.ar}: متأخر ${-left} يوم" else "${r.en}: overdue by ${-left} days"
                left == 0 -> if (ar) "${r.ar}: اليوم" else "${r.en}: today"
                else -> if (ar) "${r.ar}: باقي $left يوم" else "${r.en}: in $left days"
            }
            DriveService.alert(getApplication(), if (ar) "🗓️ تذكير السيارة" else "🗓️ Car reminder", msg)
        }
    }

    init {
        viewModelScope.launch { while (isActive) { checkReminders(); delay(6 * 3600_000L) } }
    }

    private val _cameras = MutableStateFlow(extras.cameras())
    val cameras: StateFlow<List<com.patrolmode.data.SpeedCamera>> = _cameras.asStateFlow()
    var cameraAlerts: Boolean
        get() = extras.cameraAlerts
        set(v) { extras.cameraAlerts = v }
    var cameraDistance: Int
        get() = extras.cameraDistance
        set(v) { extras.cameraDistance = v }

    fun addCameraHere(limit: Int): Boolean {
        val l = locationTracker.location.value ?: return false
        val list = _cameras.value + com.patrolmode.data.SpeedCamera(l.latitude, l.longitude, limit)
        _cameras.value = list; extras.saveCameras(list)
        return true
    }

    fun deleteCamera(c: com.patrolmode.data.SpeedCamera) {
        val list = _cameras.value - c
        _cameras.value = list; extras.saveCameras(list)
    }

    /** Speed from the phone's GPS (km/h), used when the OBD adapter is not connected. */
    private val _gpsSpeed = MutableStateFlow<Double?>(null)
    val gpsSpeed: StateFlow<Double?> = _gpsSpeed.asStateFlow()

    private val cameraSpoken = mutableMapOf<com.patrolmode.data.SpeedCamera, Long>()
    private var lastGpsSpeedAlert = 0L

    init {
        viewModelScope.launch {
            locationTracker.location.collect { l ->
                if (l == null) return@collect
                val now = System.currentTimeMillis()
                _gpsSpeed.value = if (l.hasSpeed() && now - l.time < 10_000) l.speed * 3.6 else null
                val obdOn = _conn.value is Conn.On
                val speed = (if (obdOn) _data.value?.speed else null) ?: _gpsSpeed.value
                val ar = _arabic.value
                // Speed limit alert from GPS when the car is not connected (OBD does it otherwise).
                if (!obdOn && speed != null && settings.speedLimit > 0 && speed > settings.speedLimit && now - lastGpsSpeedAlert > 120_000) {
                    lastGpsSpeedAlert = now
                    speak(if (ar) "سرعتك ${speed.toInt()}، فوق الحد ${settings.speedLimit}" else "Speed ${speed.toInt()}, over your limit of ${settings.speedLimit}")
                }
                // Speed cameras the owner added.
                if (extras.cameraAlerts && (speed ?: 0.0) > 20) {
                    val heading = if (l.hasBearing() && l.speed > 3) l.bearing.toDouble() else null
                    com.patrolmode.data.CameraAlert.ahead(_cameras.value, l.latitude, l.longitude, heading, extras.cameraDistance)?.let { (cam, d) ->
                        if (now - (cameraSpoken[cam] ?: 0) > 180_000) {
                            cameraSpoken[cam] = now
                            val over = (speed ?: 0.0) > cam.limit
                            val m = (d / 50).toInt() * 50
                            speak(if (ar) "كاميرا بعد $m متر، السرعة ${cam.limit}" + (if (over) ". خفّف" else "")
                                else "Camera in $m metres, limit ${cam.limit}" + (if (over) ". Slow down" else ""))
                        }
                    }
                }
            }
        }
    }

    private val photoFile get() = java.io.File(getApplication<android.app.Application>().filesDir, "car.jpg")
    private val _carPhoto = MutableStateFlow(loadPhoto())
    val carPhoto: StateFlow<android.graphics.Bitmap?> = _carPhoto.asStateFlow()

    private fun loadPhoto(): android.graphics.Bitmap? = runCatching {
        if (photoFile.exists()) android.graphics.BitmapFactory.decodeFile(photoFile.path) else null
    }.getOrNull()

    /** Saves a picked photo, scaled down, on the phone only. */
    fun setCarPhoto(ctx: android.content.Context, uri: android.net.Uri): Boolean = runCatching {
        val src = ctx.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it) } ?: return false
        val scale = minOf(1f, 1280f / maxOf(src.width, src.height))
        val bmp = if (scale < 1f) android.graphics.Bitmap.createScaledBitmap(src, (src.width * scale).toInt(), (src.height * scale).toInt(), true) else src
        photoFile.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }
        _carPhoto.value = bmp
        true
    }.getOrDefault(false)

    fun removeCarPhoto() { photoFile.delete(); _carPhoto.value = null }

    init {
        viewModelScope.launch { while (isActive) { _daylight.value = isDaylight(); delay(60_000) } }
    }

    /* ---------- Desert navigator: trail, retrace, imported route (all offline) ---------- */

    private val trailStore = com.patrolmode.data.TrailStore(app)

    private val _trail = MutableStateFlow(trailStore.loadTrail())
    val trail: StateFlow<List<com.patrolmode.data.TrackPoint>> = _trail.asStateFlow()

    private val _recording = MutableStateFlow(false)
    val recording: StateFlow<Boolean> = _recording.asStateFlow()

    private val _route = MutableStateFlow(trailStore.loadRoute())
    val route: StateFlow<List<com.patrolmode.data.TrackPoint>> = _route.asStateFlow()
    val routeName: String? get() = trailStore.routeName

    init {
        // Add a point to the trail on every good GPS fix while recording.
        viewModelScope.launch {
            locationTracker.location.collect { l ->
                if (l == null || !_recording.value) return@collect
                val acc = if (l.hasAccuracy()) l.accuracy else null
                if (com.patrolmode.data.TrailRecorder.shouldAdd(_trail.value.lastOrNull(), l.latitude, l.longitude, acc)) {
                    val pt = com.patrolmode.data.TrackPoint(l.latitude, l.longitude, l.time)
                    _trail.value = (_trail.value + pt).takeLast(com.patrolmode.data.TrailRecorder.MAX_POINTS)
                    trailStore.appendTrail(pt)
                }
            }
        }
        // Recording was on when the app was closed: carry on.
        if (trailStore.recording) startTrail()
    }

    fun startTrail() {
        locationTracker.start()
        _recording.value = true
        trailStore.recording = true
        DriveService.startTrail(getApplication(), if (_arabic.value) "قاعد أسجّل درب البر" else "Recording desert trail")
    }

    fun stopTrail() {
        _recording.value = false
        trailStore.recording = false
        DriveService.stopTrail(getApplication())
    }

    fun clearTrail() { _trail.value = emptyList(); trailStore.clearTrail() }

    fun clearRoute() { _route.value = emptyList(); trailStore.clearRoute() }

    /** Saves the trail and waypoints as a GPX file and opens the share sheet. */
    fun exportGpx(ctx: android.content.Context): Boolean {
        if (_trail.value.isEmpty() && _places.value.isEmpty()) return false
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date())
        val dir = java.io.File(ctx.cacheDir, "exports").apply { mkdirs() }
        val f = java.io.File(dir, "patrol-trail-$stamp.gpx")
        f.writeText(com.patrolmode.data.Gpx.write("Patrol trail $stamp", _trail.value, _places.value))
        val uri = androidx.core.content.FileProvider.getUriForFile(ctx, "com.patrolmode.files", f)
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "application/gpx+xml"
            putExtra(android.content.Intent.EXTRA_STREAM, uri)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(android.content.Intent.createChooser(send, f.name).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }

    /** Imports a GPX route (from a friend or a desert club) and its waypoints. Returns a short result text. */
    fun importGpx(ctx: android.content.Context, uri: android.net.Uri): String {
        val ar = _arabic.value
        val text = runCatching {
            ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
        }.getOrNull() ?: return if (ar) "ما قدرت أفتح الملف" else "Could not open the file"
        val g = com.patrolmode.data.Gpx.parse(text) ?: return if (ar) "الملف ما فيه مسار ولا نقاط" else "No route or waypoints in this file"
        if (g.track.isNotEmpty()) {
            _route.value = g.track
            trailStore.saveRoute(g.track)
            trailStore.routeName = g.name ?: uri.lastPathSegment
        }
        val newPlaces = g.waypoints.filter { w -> _places.value.none { it.name == w.name && it.lat == w.lat && it.lon == w.lon } }
        if (newPlaces.isNotEmpty()) { val l = _places.value + newPlaces; _places.value = l; placesStore.save(l) }
        val km = com.patrolmode.data.Geo.length(g.track) / 1000
        return if (ar) "تم: مسار %.1f كم و %d نقطة".format(km, newPlaces.size) else "Imported: %.1f km route and %d waypoints".format(km, newPlaces.size)
    }

    private var announcedPrayer: Long = 0

    init {
        // Spoken reminder at each prayer time while the app is open.
        viewModelScope.launch {
            while (isActive) {
                val c = coords()
                if (c != null && settings.prayerAlerts) {
                    val now = java.util.Date()
                    com.patrolmode.data.Prayer.forDay(c.first, c.second).times
                        .filter { it.first != com.patrolmode.data.PrayerName.SUNRISE }
                        .firstOrNull { now.time - it.second.time in 0..90_000 }
                        ?.let { (name, time) ->
                            if (announcedPrayer != time.time) {
                                announcedPrayer = time.time
                                speak(if (_arabic.value) "حان الحين وقت صلاة ${name.ar}" else "It is time for ${name.en} prayer")
                            }
                        }
                }
                delay(20_000)
            }
        }
    }

    /** One request at a time on the adapter: polling, scans and clearing share it. */
    private val adapterLock = Mutex()

    private var source: CarSource? = null
    private var loop: Job? = null
    private val lastSpoken = mutableMapOf<String, Long>()

    fun setArabic(v: Boolean) { settings.arabic = v; _arabic.value = v }

    /** Owner enters the dashboard reading once; afterwards km driven are added automatically. */
    fun setOdometer(km: Int) {
        settings.odometer = km
        settings.odometerAtKm = totalKm.toFloat()
        _odometer.value = km
    }

    private fun refreshOdometer() {
        if (settings.odometer > 0) _odometer.value = settings.odometer + (totalKm - settings.odometerAtKm).toInt().coerceAtLeast(0)
    }

    companion object {
        /** Steps shown in the start-up scan: codes, self-tests, sensors, battery, tyres, summary. */
        const val SCAN_STEPS = 6
        private const val SCAN_POLLS = 6 // the first poll reads everything (slow values + tyres); a few more to settle
    }

    fun markServiceDone(item: ServiceItem) {
        val updated = item.copy(lastDoneKm = _odometer.value)
        settings.saveService(updated)
        _services.value = settings.serviceItems()
    }

    fun setServiceInterval(item: ServiceItem, km: Int) {
        settings.saveService(item.copy(intervalKm = km))
        _services.value = settings.serviceItems()
    }

    private val _savedTrips = MutableStateFlow(settings.savedTrips())
    val savedTrips: StateFlow<List<com.patrolmode.data.SavedTrip>> = _savedTrips.asStateFlow()

    /** Saves the current trip to the log (if it is more than a short hop) and starts a new one. */
    fun resetTrip() {
        val t = _trip.value
        if (t.km >= 0.5 && !demo) {
            val list = (_savedTrips.value + com.patrolmode.data.SavedTrip(
                t.startedAt, System.currentTimeMillis(), t.km, t.litres, t.litres * _fuelPrice.value, t.maxSpeed,
            )).takeLast(30)
            _savedTrips.value = list
            settings.saveTrips(list)
        }
        _trip.value = Trip()
    }

    private var reconnectTries = 0

    /** Why the last connection attempt failed, in plain words (shown on the connection bar). */
    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private fun friendlyError(e: Exception): String {
        val m = e.message ?: ""
        val ar = _arabic.value
        return when {
            m.startsWith("BT_OFF") -> if (ar) "البلوتوث مبنّد في التيلفون. شغّله." else "Bluetooth is off. Turn it on."
            m.startsWith("NO_BT") -> if (ar) "التيلفون ما فيه بلوتوث" else "No Bluetooth on this phone"
            m.startsWith("BT_CONNECT") -> if (ar)
                "ما قدرت أتصل بالقطعة. لو تطبيق OBDLink مفتوح سكّره (القطعة تتصل بتطبيق واحد بس)، وتأكد إن السيارة شغّالة."
                else "Could not reach the adapter. If the OBDLink app is open, close it (the adapter talks to one app at a time), and make sure the car is on."
            m.startsWith("NO_CAR") -> if (ar) "القطعة متصلة بس السيارة ما ترد. شغّل السويتش أو المكينة." else "Adapter connected but the car does not answer. Turn the ignition on."
            m.startsWith("Timeout") -> if (ar) "القطعة ما ردّت. سكّر تطبيق OBDLink وحاول مرة ثانية." else "The adapter did not answer. Close the OBDLink app and try again."
            e is SecurityException -> if (ar) "التطبيق يبا إذن البلوتوث (الأجهزة القريبة)." else "The app needs the Bluetooth (Nearby devices) permission."
            else -> m.ifBlank { e.javaClass.simpleName }
        }
    }

    /**
     * If the adapter drops or the car is off: keep trying quietly. With auto-watch on
     * it never gives up, so the app connects and scans by itself every time the car starts.
     */
    private fun scheduleReconnect(failed: CarSource) {
        if (failed !is RealCarSource) return
        if (!settings.autoWatch && reconnectTries >= 20) return
        reconnectTries++
        if (settings.autoWatch) {
            _conn.value = Conn.Waiting
            DriveService.start(getApplication(),
                if (_arabic.value) "بانتظار تشغيل السيارة… بفحصها أول ما تشتغل" else "Waiting for the car… will scan when it starts")
        }
        viewModelScope.launch {
            // Every 15 s for the first 5 minutes, then every minute (low battery use).
            delay(if (reconnectTries <= 20) 15_000 else 60_000)
            val c = _conn.value
            if ((c is Conn.Failed || c is Conn.Waiting) && source === failed && !attempting) connectAdapter(retry = true)
        }
    }

    /** The car's own Bluetooth just connected (car switched on): connect straight away. */
    fun carBluetoothConnected() {
        val c = _conn.value
        if (c == Conn.Off || c is Conn.Failed || (c == Conn.Waiting && !attempting)) connectAdapter()
    }

    /** Called when the app opens: connect straight away if an adapter was chosen before. */
    fun autoConnect() {
        if (settings.adapterAddress != null && _conn.value == Conn.Off) connectAdapter()
    }

    fun connectDemo() = start(DemoCarSource())

    /** True while a Bluetooth connect is in progress: automatic retries wait for it instead of starting a second one. */
    @Volatile private var attempting = false

    fun connectAdapter(retry: Boolean = false) {
        if (!retry) reconnectTries = 0
        val addr = settings.adapterAddress ?: run {
            _conn.value = Conn.Failed(if (_arabic.value) "اختر جهاز OBD من الإعدادات أولاً" else "Choose your OBD adapter in Settings first")
            return
        }
        if (!retry) log("— " + java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date()) + " connect to ${settings.adapterName ?: addr}")
        start(RealCarSource(Elm327(BluetoothTransport(addr)) { if (!retry) log(it) }, settings.atfPid, settings.tirePid), quiet = retry)
    }

    fun disconnect() {
        if (demo) leaveDemo()
        DriveService.stop(getApplication())
        loop?.cancel()
        source?.stop()
        source = null
        _conn.value = Conn.Off
    }

    private fun start(s: CarSource, quiet: Boolean = false) {
        val waiting = quiet && _conn.value == Conn.Waiting
        if (demo) leaveDemo()
        if (s is DemoCarSource) _trip.value = Trip()
        // Only one connection at a time: stop the old attempt (this also aborts a Bluetooth
        // connect still in progress) and wait until it has really let go of the adapter.
        val old = loop
        old?.cancel()
        source?.stop()
        if (!waiting) DriveService.stop(getApplication())
        source = s
        // While waiting for the car, stay on "waiting" instead of flashing "connecting" every minute.
        if (!waiting) _conn.value = Conn.Connecting
        loop = viewModelScope.launch {
            old?.join()
            if (source !== s) return@launch
            try {
                attempting = true
                try { s.start() } finally { attempting = false }
                _conn.value = Conn.On(s.label)
                _lastError.value = null
                reconnectTries = 0
                if (s is RealCarSource) DriveService.start(getApplication(),
                    if (_arabic.value) "متصل بالسيارة – التنبيهات شغّالة" else "Connected to car – alerts active")
                adapterLock.withLock { s.odometer() }?.let { km ->
                    if (km > 0) { setOdometer(km.toInt()); _odometerFromCar.value = true }
                }
                runScan(s)
                var lastPoll = System.currentTimeMillis()
                var lastFaultCheck = System.currentTimeMillis()
                var engineOffSince: Long? = null
                var lastMisfireCheck = System.currentTimeMillis()
                while (isActive) {
                    val polled = adapterLock.withLock { s.poll() }
                    // GCC Patrol gives no standard speed: use the phone's GPS speed until the Nissan one is found.
                    val d = if (polled.speed == null && s is RealCarSource) polled.copy(speed = _gpsSpeed.value) else polled
                    val now = System.currentTimeMillis()
                    merge(d)
                    accumulateTrip(d, (now - lastPoll) / 1000.0)
                    lastPoll = now
                    evaluate()
                    _data.value?.let { record(it, now); updatePerf(it, now) }
                    if (now - lastMisfireCheck > 300_000) {
                        lastMisfireCheck = now
                        adapterLock.withLock { s.misfires() }?.let { _misfires.value = it }
                    }
                    // Engine stopped and started again while the adapter stayed connected: new full scan.
                    val rpm = d.rpm
                    if (rpm != null && rpm < 100) { if (engineOffSince == null) engineOffSince = now }
                    else if (rpm != null && rpm > 400) {
                        val off = engineOffSince
                        engineOffSince = null
                        if (off != null && now - off > 60_000) { runScan(s); lastFaultCheck = now }
                    }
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
                if (source !== s) return@launch // replaced by a newer attempt: nothing to report
                _scanStep.value = null
                val err = friendlyError(e)
                // Log each different error once, not on every retry.
                if (err != _lastError.value) log("✗ " + (e.message ?: e.javaClass.simpleName))
                _lastError.value = err
                // Adapter dropped after a real connection = car switched off: remember where it is parked.
                if (s is RealCarSource && _conn.value is Conn.On) saveParking(auto = true)
                if (s is RealCarSource && settings.autoWatch) {
                    scheduleReconnect(s) // shows "waiting for the car" and keeps the service alive
                } else {
                    DriveService.stop(getApplication())
                    _conn.value = Conn.Failed(e.message ?: e.javaClass.simpleName)
                    scheduleReconnect(s)
                }
            }
        }
    }

    /** Slow values are only read every few polls, so keep the last known value. */
    private fun merge(n: CarData) {
        val o = _data.value
        _data.value = if (o == null) n else CarData(
            rpm = n.rpm ?: o.rpm, speed = n.speed, coolant = n.coolant ?: o.coolant,
            intake = n.intake ?: o.intake, oil = n.oil ?: o.oil, atf = n.atf ?: o.atf,
            load = n.load ?: o.load, throttle = n.throttle ?: o.throttle, maf = n.maf ?: o.maf,
            map = n.map ?: o.map, timing = n.timing ?: o.timing, fuelLevel = n.fuelLevel ?: o.fuelLevel,
            voltage = n.voltage ?: o.voltage, ambient = n.ambient ?: o.ambient,
            stftB1 = n.stftB1 ?: o.stftB1, ltftB1 = n.ltftB1 ?: o.ltftB1,
            stftB2 = n.stftB2 ?: o.stftB2, ltftB2 = n.ltftB2 ?: o.ltftB2,
            tires = n.tires ?: o.tires,
            milOn = n.milOn ?: o.milOn,
        )
    }

    private fun accumulateTrip(d: CarData, dtSec: Double) {
        if (dtSec <= 0 || dtSec > 10) return
        if (demo) demoKm += (d.speed ?: 0.0) * dtSec / 3600.0
        else totalKm += (d.speed ?: 0.0) * dtSec / 3600.0
        if (!demo && totalKm - savedKm > 0.1) { repairStore.totalKm = totalKm; savedKm = totalKm; refreshOdometer() }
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

    private fun computeHealth() = com.patrolmode.data.Health.evaluate(
        _data.value, _faults.value, _monitors.value, _alerts.value, _services.value, _odometer.value, settings.tireUnitBar,
        _reminders.value,
    )

    /**
     * Full check, like a workshop scan: fault codes (stored, pending, permanent), the car's
     * self-tests, live sensors, battery, tyres and service. Runs on every car start.
     */
    private suspend fun runScan(s: CarSource) {
        val ar = _arabic.value
        _scanStep.value = 0
        speak(if (ar) "هلا. قاعد أفحص السيارة." else "Hello. Scanning the car.")
        // 1. Fault codes in the engine and gearbox computer
        checkFaults(s, announce = false)
        if (s is DemoCarSource) delay(900)
        _scanStep.value = 1
        // 2. Self-tests (readiness monitors)
        _monitors.value = adapterLock.withLock { runCatching { s.readiness() }.getOrNull() } ?: _monitors.value
        // Freeze frame (what the car was doing when the code was stored) and misfires per cylinder
        adapterLock.withLock {
            _freeze.value = if (_faults.value.stored.isNotEmpty() || _faults.value.permanent.isNotEmpty()) s.freezeFrame() else null
            s.misfires()?.let { _misfires.value = it }
        }
        _scanStep.value = 2
        // 3–5. Live sensors, battery, fuel mix, tyres: a few polls so slow values are filled in
        repeat(SCAN_POLLS) { i ->
            val d = adapterLock.withLock { s.poll() }
            merge(d)
            evaluate(speakAlerts = false)
            _scanStep.value = 2 + (i + 1) * 3 / SCAN_POLLS
            if (s is DemoCarSource) delay(700)
        }
        // 6. Service and summary
        val report = computeHealth()
        _health.value = report
        _lastScan.value = report
        _scanStep.value = SCAN_STEPS
        speak(report.summary(ar))
        if (report.overall != Severity.OK) DriveService.alert(getApplication(),
            if (report.overall == Severity.STOP) (if (ar) "⛔ نتيجة الفحص" else "⛔ Scan result") else (if (ar) "🟡 نتيجة الفحص" else "🟡 Scan result"),
            report.summary(ar))
        delay(4000)
        _scanStep.value = null
    }

    /** Re-run the full scan on demand (button on the dashboard). */
    fun rescan() {
        val s = source ?: return
        if (_scanStep.value != null || _conn.value !is Conn.On) return
        viewModelScope.launch { runCatching { runScan(s) } }
    }

    private fun evaluate(speakAlerts: Boolean = true) {
        val d = _data.value ?: return
        val list = Rules.check(d, settings.speedLimit) + Rules.tires(d, settings.tireFront, settings.tireRear, settings.sandMode, settings.tireUnitBar)
        _alerts.value = list
        val before = _health.value
        val now0 = computeHealth()
        _health.value = now0
        // A system turning worse while driving that has no spoken alert of its own (e.g. check-engine light).
        if (speakAlerts && before != null && _scanStep.value == null) {
            now0.items.forEach { h ->
                val was = before.of(h.system).severity
                if (h.severity > was && list.none { it.severity == h.severity && it.ar == h.ar } && h.codes.isEmpty()) {
                    speak(if (_arabic.value) "${h.system.ar}: ${h.ar}" else "${h.system.en}: ${h.en}")
                }
            }
        }
        if (!speakAlerts) return
        val now = System.currentTimeMillis()
        list.forEach { a ->
            val gap = if (a.severity == Severity.STOP) 30_000 else 120_000
            if (now - (lastSpoken[a.id] ?: 0) > gap) {
                lastSpoken[a.id] = now
                speak(if (_arabic.value) a.ar else a.en)
                if (a.severity == Severity.STOP) DriveService.alert(getApplication(),
                    if (_arabic.value) "⛔ وقّف بأمان" else "⛔ Stop safely", if (_arabic.value) a.ar else a.en)
            }
        }
    }

    private suspend fun checkFaults(s: CarSource, announce: Boolean = true) {
        val (f, monitors) = adapterLock.withLock {
            val faults = runCatching { s.faults() }.getOrNull() ?: return
            faults to (if (_repair.value?.result == RepairCheck.Result.CHECKING) s.readiness() else null)
        }
        val new = f.all - _faults.value.all.toSet()
        val storedChanged = f.stored != _faults.value.stored
        _faults.value = f
        if (f.stored.isEmpty() && f.permanent.isEmpty()) _freeze.value = null
        else if (storedChanged) _freeze.value = adapterLock.withLock { runCatching { s.freezeFrame() }.getOrNull() }
        updateHistory(f.all)
        updateRepair(f.all, monitors)
        if (monitors != null) _monitors.value = monitors
        _health.value = computeHealth()
        if (new.isNotEmpty() && announce) {
            val ar = _arabic.value
            val first = DtcLibrary.lookup(new.first())
            val msg = if (ar) "تنبيه: كود عطل جديد ${new.first()}. ${first.ar}"
                else "Warning: new fault code ${new.first()}. ${first.en}"
            speak(msg)
            DriveService.alert(getApplication(), if (ar) "⚠️ كود عطل جديد" else "⚠️ New fault code", msg)
        }
    }

    private fun updateHistory(seen: List<String>) {
        val now = System.currentTimeMillis()
        val list = _history.value.toMutableList()
        seen.forEach { code ->
            val i = list.indexOfLast { it.code == code }
            val r = list.getOrNull(i)
            when {
                r == null || r.status == FaultRecord.Status.FIXED -> list += FaultRecord(code, now, now, FaultRecord.Status.ACTIVE)
                r.status == FaultRecord.Status.VERIFYING -> list[i] = r.copy(lastSeen = now, status = FaultRecord.Status.RETURNED)
                else -> list[i] = r.copy(lastSeen = now)
            }
        }
        if (list != _history.value) { _history.value = list; if (!demo) repairStore.saveHistory(list) }
    }

    private fun setHistoryStatus(codes: Collection<String>, from: Set<FaultRecord.Status>, to: FaultRecord.Status) {
        val list = _history.value.map { if (it.code in codes && it.status in from) it.copy(status = to) else it }
        _history.value = list
        if (!demo) repairStore.saveHistory(list)
    }

    private fun updateRepair(seen: List<String>, monitors: List<com.patrolmode.obd.Monitor>?) {
        val r = _repair.value ?: return
        if (r.result != RepairCheck.Result.CHECKING) return
        val came = seen.filter { it in r.codes }
        var next = r.copy(kmDriven = kmNow() - r.startKm, monitors = monitors ?: r.monitors, cameBack = came)
        val ar = _arabic.value
        if (came.isNotEmpty()) {
            next = next.copy(result = RepairCheck.Result.FAILED)
            speak(if (ar) "العطل ${came.first()} رجع. التصليح ما نفع." else "Fault ${came.first()} came back. The repair did not work.")
        } else if (next.allMonitorsDone && next.kmDriven >= RepairCheck.MIN_KM && seen.isEmpty()) {
            next = next.copy(result = RepairCheck.Result.FIXED)
            setHistoryStatus(r.codes, setOf(FaultRecord.Status.VERIFYING), FaultRecord.Status.FIXED)
            speak(if (ar) "مبروك، التصليح تأكد. كل الفحوصات سليمة." else "Repair confirmed. All self-tests passed.")
        }
        _repair.value = next
        if (!demo) repairStore.saveCheck(next)
    }

    /**
     * "I fixed it": clear the codes, then keep re-scanning while driving until the
     * car's self-tests finish. Confirms the repair or reports the code came back.
     */
    fun startRepairCheck(onDone: (Boolean) -> Unit) {
        val s = source ?: return onDone(false)
        val codes = _faults.value.all
        viewModelScope.launch {
            val ok = adapterLock.withLock { runCatching { s.clearFaults() }.getOrDefault(false) }
            if (ok) {
                setHistoryStatus(codes, setOf(FaultRecord.Status.ACTIVE, FaultRecord.Status.RETURNED), FaultRecord.Status.VERIFYING)
                val check = RepairCheck(codes = codes, startedAt = System.currentTimeMillis(), startKm = kmNow())
                _repair.value = check
                if (!demo) repairStore.saveCheck(check)
            }
            checkFaults(s)
            onDone(ok)
        }
    }

    /* ---------- Lab: find Nissan-specific data (gearbox temperature) in the car ---------- */

    private val _labLog = MutableStateFlow("")
    val labLog: StateFlow<String> = _labLog.asStateFlow()

    private fun log(line: String) { _labLog.value = (_labLog.value + line + "\n").takeLast(20_000) }

    fun labSend(header: String, command: String) {
        val s = source?.takeIf { _conn.value is Conn.On } ?: return log(if (_arabic.value) "✗ مب متصل بالسيارة. اتصل أول." else "✗ Not connected to the car. Connect first.")
        viewModelScope.launch {
            val r = adapterLock.withLock { s.raw(header, command) } ?: "Demo mode: connect the real adapter"
            log("$header $command → ${r.replace("\r", " ").trim()}")
        }
    }

    /**
     * Tries common Nissan transmission (TCM) requests and logs every reply, with the
     * current engine temperature, so the gearbox temperature byte can be found by
     * comparing a cold run with a warm run.
     */
    fun labScanTransmission() {
        val s = source?.takeIf { _conn.value is Conn.On } ?: return log(if (_arabic.value) "✗ مب متصل بالسيارة. اتصل أول." else "✗ Not connected to the car. Connect first.")
        viewModelScope.launch {
            log("=== Scan TCM v2  ${java.util.Date()}  coolant=${_data.value?.coolant?.toInt()}°C ===")
            // Nissan gearbox computers often answer only after a diagnostic session is opened (10C0 / 1081 / 1003).
            for (session in listOf<String?>(null, "10C0", "1081", "1003")) {
                for (c in listOf("2101", "2102", "2103", "2104", "2110", "2120", "221101", "221940")) {
                    val r = adapterLock.withLock { s.raw("7E1", c, session) } ?: run { log("Demo mode: connect the real adapter"); return@launch }
                    if (session == null || !r.endsWith("NO DATA")) log("7E1 ${session ?: "-"} $c → $r")
                }
            }
            log("=== done ===")
        }
    }

    /**
     * The engine computer of some GCC Patrols gives no standard OBD live data, so look for Nissan's own
     * data blocks (service 21 / 22 on 7E0). Run once at idle and once at about 2,000 rpm: the values that
     * change show which bytes are RPM, temperature, speed and so on.
     */
    fun labScanEngine() {
        val s = (source as? RealCarSource)?.takeIf { _conn.value is Conn.On }
            ?: return log(if (_arabic.value) "✗ مب متصل بالسيارة. اتصل أول." else "✗ Not connected to the car. Connect first.")
        viewModelScope.launch {
            log("=== Scan ECM v2  ${java.util.Date()}  rpm=${_data.value?.rpm?.toInt()} ===")
            // Standard things that may still work: faults, check-engine status, VIN.
            for (c in listOf("0101", "03", "07", "0A", "0902", "0900")) {
                val r = adapterLock.withLock { s.raw("7DF", c) } ?: return@launch
                log("7DF $c → $r")
            }
            adapterLock.withLock { s.fastTimeout(true) }
            try {
                for (session in listOf("10C0", "1081", "1003")) {
                    val r = adapterLock.withLock { s.raw("7E0", "3E00", session) } ?: return@launch
                    log("7E0 session $session → $r")
                }
                val cmds = (0x01..0xFF).map { "21%02X".format(it) } +
                    (0x1100..0x13FF).map { "22%04X".format(it) } + listOf("22F190", "22F187", "22F18C")
                var found = 0
                // The engine computer accepted Nissan sessions C0 and 81: ask inside each one.
                for (session in listOf("10C0", "1081")) {
                    log("--- 7E0 in session $session ---")
                    val refusals = sortedMapOf<String, Int>()
                    var silent = 0
                    // In chunks, so normal polling can carry on between them.
                    cmds.chunked(64).forEachIndexed { k, chunk ->
                        if (k % 4 == 0) log("… ${k * 64}/${cmds.size}")
                        adapterLock.withLock {
                            s.rawMany("7E0", chunk, session) { c, r ->
                                when {
                                    r.startsWith("61") || r.startsWith("62") || r.contains(": 61") || r.contains(": 62") || r.contains("0: 6") -> {
                                        log("7E0 $c → $r"); found++
                                    }
                                    r.startsWith("7F") -> {
                                        // Summarise refusals by service and reason (11 = not supported, 31 = no such data, 33 = locked…)
                                        val key = r.take(8)
                                        refusals[key] = (refusals[key] ?: 0) + 1
                                        if (!r.startsWith("7F 21 31") && !r.startsWith("7F 22 31") && !r.startsWith("7F 21 12") && !r.startsWith("7F 22 12") && (refusals[key] ?: 0) <= 3) log("7E0 $c → $r")
                                    }
                                    else -> silent++
                                }
                            }
                        }
                    }
                    log("refusals: " + refusals.entries.joinToString { "${it.key} ×${it.value}" } + "  no reply ×$silent")
                }
                log("=== done: $found replies, rpm=${_data.value?.rpm?.toInt()} ===")
            } finally {
                adapterLock.withLock { s.fastTimeout(false) }
            }
        }
    }

    /**
     * Watches the Nissan engine readings for about 2 minutes, one line every few seconds, so each
     * one can be matched to what the car is doing (idle, revving, driving, the dashboard gauges).
     */
    fun labWatchEngine() {
        val s = (source as? RealCarSource)?.takeIf { _conn.value is Conn.On }
            ?: return log(if (_arabic.value) "✗ مب متصل بالسيارة. اتصل أول." else "✗ Not connected to the car. Connect first.")
        viewModelScope.launch {
            log("=== Watch ECM  ${java.util.Date()} ===")
            log("t  " + com.patrolmode.obd.NISSAN_WATCH.joinToString(" ") { it.drop(2) })
            val t0 = System.currentTimeMillis()
            while (System.currentTimeMillis() - t0 < 120_000) {
                val vals = LinkedHashMap<String, String>()
                adapterLock.withLock {
                    s.rawMany("7E0", com.patrolmode.obd.NISSAN_WATCH, "10C0") { c, r ->
                        val b = com.patrolmode.obd.ObdParser.messages(r.replace("|", "\r")).firstOrNull()
                        vals[c] = if (b != null && b.size > 3 && b[0] == 0x62) b.drop(3).joinToString("") { "%02X".format(it) } else "--"
                    }
                }
                val sec = (System.currentTimeMillis() - t0) / 1000
                log("${sec}s rpm=${_data.value?.rpm?.toInt()} " + com.patrolmode.obd.NISSAN_WATCH.joinToString(" ") { vals[it] ?: "--" })
                delay(1500)
            }
            log("=== watch done ===")
        }
    }

    /**
     * Listens to the car's own network for a few seconds and lists every message ID with its
     * values. The dashboard gets speed, temperatures and tyre pressures this way, so they can be found here.
     */
    fun labListen() {
        val s = (source as? RealCarSource)?.takeIf { _conn.value is Conn.On }
            ?: return log(if (_arabic.value) "✗ مب متصل بالسيارة. اتصل أول." else "✗ Not connected to the car. Connect first.")
        viewModelScope.launch {
            log("=== Listen  ${java.util.Date()}  rpm=${_data.value?.rpm?.toInt()} gps=${_gpsSpeed.value?.toInt()} km/h ===")
            val m = try { adapterLock.withLock { s.listen(12000) } } catch (e: Exception) {
                log("✗ ${e.message}"); return@launch
            }
            if (m.isEmpty()) { log("(nothing heard)"); return@launch }
            for ((id, list) in m) {
                val distinct = list.distinct()
                log("$id ×${list.size}: " + if (distinct.size == 1) distinct[0]
                    else distinct.take(4).joinToString(" / ") + if (distinct.size > 4) " … (${distinct.size} kinds) last ${list.last()}" else "")
            }
            log("=== ${m.size} IDs ===")
        }
    }

    /** Tries likely Nissan body-computer (TPMS) requests and logs replies, to find tyre pressures. */
    fun labScanTires() {
        val s = (source as? RealCarSource)?.takeIf { _conn.value is Conn.On }
            ?: return log(if (_arabic.value) "✗ مب متصل بالسيارة. اتصل أول." else "✗ Not connected to the car. Connect first.")
        viewModelScope.launch {
            log("=== Scan body computers v3  ${java.util.Date()}  rpm=${_data.value?.rpm?.toInt()} ===")
            if (_data.value?.rpm == null) log("(engine reading missing: is the car on?)")
            adapterLock.withLock { s.fastTimeout(true) }
            try {
                val cmds = (0x01..0xFF).map { "21%02X".format(it) }
                for (h in listOf("745", "743", "74D", "742", "797", "740", "744", "746", "747")) {
                    var found = 0
                    var silent = 0
                    for (chunk in cmds.chunked(64)) {
                        adapterLock.withLock {
                            s.rawMany(h, chunk) { c, r ->
                                when {
                                    r.startsWith("61") || r.contains("0: 61") -> { log("$h $c → $r"); found++ }
                                    r.contains("NO DATA") || r == "TIMEOUT" -> silent++
                                }
                            }
                        }
                        if (silent >= 40 && found == 0) break // nobody at this address
                    }
                    log("--- $h: $found replies" + if (found == 0) " (no answer)" else "")
                }
                log("=== done ===")
            } finally {
                adapterLock.withLock { s.fastTimeout(false) }
            }
        }
    }


    fun labClear() { _labLog.value = "" }

    fun clearHistory() { _history.value = emptyList(); if (!demo) repairStore.saveHistory(emptyList()) }

    fun dismissRepairCheck() { _repair.value = null; if (!demo) repairStore.saveCheck(null) }

    fun refreshFaults() {
        val s = source ?: return
        viewModelScope.launch { checkFaults(s) }
    }

    fun clearFaults(onDone: (Boolean) -> Unit) {
        val s = source ?: return onDone(false)
        viewModelScope.launch {
            val ok = adapterLock.withLock { runCatching { s.clearFaults() }.getOrDefault(false) }
            checkFaults(s)
            onDone(ok)
        }
    }

    private fun speak(text: String) {
        if (settings.voiceAlerts) speaker.say(text, _arabic.value)
    }

    override fun onCleared() {
        disconnect()
        locationTracker.stop()
        speaker.shutdown()
    }
}
