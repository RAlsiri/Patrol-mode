# Patrol Mode

Android app that turns a phone into a smart dashboard for a **2014 Nissan Patrol Y62 (VK56VD 5.6L V8)**,
using an **OBDLink MX+** Bluetooth adapter. Arabic and English.

## Features (v0.1)
- **Dashboard:** speed, RPM, engine/oil/gearbox temperature, battery, fuel, engine load, live fuel use
- **V8 health:** fuel trims for both banks, ignition timing, intake air
- **Fault codes:** scanned every 30 s; offline repair guide for each code (can I drive, likely causes, what to do, where, when, rough cost in AED) in Arabic/English, about 100 codes including Nissan-specific ones
  (OK / service soon / stop safely), spoken alert on a new code
- **Ask Claude:** one tap opens the Claude app with a full diagnosis request
  (what, how serious, how to fix, cost in AED, where, when). No chassis number is sent.
- **Safety alerts (offline, spoken):** overheating engine/gearbox/oil, battery not charging, fuel trim, low fuel, speed limit
- **Desert mode:** pitch/roll tilt gauge, temps, back-to-camp arrow (GPS, offline), pre-dune checklist
- **Road:** prayer times (UAE method, phone GPS, offline) with Hijri date and voice reminder; Google Maps / Waze shortcuts, saved places, offline-map guide
- **Repair check:** after a fix, clear codes and re-scan while driving until the self-tests confirm the repair; fault history
- **Odometer:** read from the car if supported, otherwise entered once and advanced automatically
- **Tyre pressure:** 4 wheels in PSI or bar, door-sticker targets, low/high warnings, sand mode (needs the car TPMS request, found with the Lab)
- **Trip:** distance, fuel used, cost in AED, average L/100km, max temps
- **Official petrol price:** updated automatically each month from ADNOC (UAE Fuel Price Committee), pick Super 98 / Special 95 / E-Plus 91
- **Service tracker:** oil, filters, ATF, diffs, coolant, plugs, with editable intervals
- **Works in the background:** keeps scanning and alerting with the screen off or over Maps/Waze (heads-up notifications); reconnects automatically
- **Music:** big play/pause/next/volume buttons for any music app
- **Driving lock:** settings are locked while the car is moving
- **Trip log:** saved trips with cost and monthly fuel spend
- **Lab:** in-car tool to find Nissan-specific data such as gearbox temperature
- **Demo mode:** try everything without the adapter

The app only **reads** from the car. The only command that changes anything is "Clear codes", which asks for confirmation.

## Install on the phone
1. Download `app-debug.apk` to the phone and open it.
2. Allow "Install unknown apps" for your browser/files app when Android asks.
3. Open **Patrol Mode** and tap **Demo** to try it.

## Connect to the car
1. Plug the OBDLink MX+ into the OBD port (under the dashboard, driver side). Turn the ignition ON.
2. Phone **Settings → Bluetooth**: press the button on the MX+, pair it (PIN `1234` if asked).
3. In the app: **Settings → Choose paired adapter → OBDLink MX+**.
4. Tap **Connect** at the top.

## Gearbox (ATF) temperature
Nissan does not publish the request for transmission temperature. It is configurable in
**Settings → Gearbox temp (advanced)** and will be found by testing on the car.

## Build
Requires JDK 17+ and the Android SDK (platform 35).
```
./gradlew testDebugUnitTest assembleDebug
```
APK: `app/build/outputs/apk/debug/app-debug.apk`

## Roadmap
- Find gearbox temperature request on the car (use Settings → Lab)
- Optional automatic AI diagnosis

## Auto check on every start + live health lights (v0.7.0)
- Every time the car starts, the app connects and runs a full check by itself: fault codes (stored, pending, permanent), the car's self-tests, engine sensors, battery and fuel mix, tyres, and service due. The result is spoken in Emirati Arabic.
- While driving, the main screen shows one traffic light per system (engine, gearbox, battery, fuel & air, exhaust & self-tests, tyres, other modules, service): 🟢 OK, 🟡 check soon, 🔴 stop safely.
- With "wait for the car" on, the app waits in the background when the car is off and reconnects as soon as the adapter wakes up.
- Optional: pick the Patrol's own Bluetooth (radio/hands-free) so the app wakes up the moment the phone joins the car, even if it was closed.

## Scanner features (v0.8.0)
- Faster gauges: up to 6 readings per request on CAN (falls back to one by one automatically), and only PIDs the car reports as supported are asked for.
- Freeze frame (mode 02): the readings the car saved when the fault code was stored, shown under the faults.
- Misfire counters per cylinder (mode 06, MIDs A2–A9): bars for all 8 cylinders on the main page.
- New "الأداء" (Performance) page: 0–100 km/h and 1/4-mile timer with best times, estimated engine and wheel horsepower, live graphs (last hour), and CSV export to share with a workshop.

## Extras (v0.10.0)
- Day/night colour themes, switching by themselves at sunrise and maghrib (or fixed), several colour choices.
- Where is my car: saved automatically when the car is switched off (adapter disconnects), arrow + walk with Google Maps.
- Reminders by date: registration (mulkiya), insurance, tyres, battery, plus your own; notifications and health panel.
- Nearby: petrol, tyres, Nissan service, car wash, hospital, café, supermarket, mosque (Google Maps search).
- GPS speed and speed-limit alert when the adapter is not connected.
- Speed cameras you add yourself, with voice alert before each one (only cameras ahead of you).
- Optional home-screen mode for a spare phone or tablet in the car.
- Your Patrol's photo on the main page (kept on the phone only).

## To do when the OBDLink MX+ arrives (group B)
1. Run the Lab scans (gearbox + tyres), cold and warm; set the ATF CustomPid and TireConfig from the log.
2. Check whether the free OBDLink app enhanced add-on covers the 2014 Patrol; use it to confirm the gearbox temperature and tyre values.
3. Full scan of every module (ABS, airbag, gearbox, 4×4, TPMS, body): read and clear codes with Emirati explanations (UDS service 19 / KWP 18 per module header).
4. Confirm odometer PID A6, multi-PID speed, freeze frame and mode 06 misfire counters on the real car.
5. Study coding (comfort settings) for the Y62; only reversible settings, with a backup of the original value first.
6. Later: car-screen version if an Android Auto box is fitted.

## Final release (only after the MX+ is tested in the car and everything works)
- Remove the "تجربة" (Demo) button from the top bar.
- Then publish the approved final version.

## Desert navigator (v0.9.0), works with no signal
- Uses the phone's GPS (satellites). The car's GPS is not available over OBD, and is not needed.
- Record the trail (keeps going with the screen off), then "back on my tracks" leads you out the way you came.
- Saved points with arrow and distance; camp mark; north-up sketch of trail, route, points and you.
- GPX export/import to share routes with friends or desert clubs.
- My location: big coordinates (decimal and degrees/minutes/seconds), send by SMS, 999 / 998 buttons.

