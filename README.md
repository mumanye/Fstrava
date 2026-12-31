# Ostrava

A Strava-style activity tracker for **Android** (Kotlin + Jetpack Compose).
Track runs, rides, walks and hikes with live GPS, then dig into splits, charts,
personal records and weekly training analytics.

## Features

**Recording**
- Live GPS tracking for Run / Ride / Walk / Hike via a foreground service
  (keeps recording with the screen off, live stats in the notification)
- Live map (OpenFreeMap via MapLibre Native — no API key required), distance,
  moving time, pace/speed and elevation gain
- **Offline maps** — save a browsed map area for offline use, with downloads
  capped at 3,000 tiles and 50 MB per area. Open the Map tab, pan and zoom to
  an area, then choose **Download visible area**. Choose **Saved maps** and
  **View** to return to a downloaded area and its saved map style.
- GPS accuracy indicator and noise filtering (accuracy gating, minimum
  displacement, elevation hysteresis)

**Pro features**
- **Crash-safe recording** — the activity in progress is saved as it is
  recorded; after a crash or a killed app it can be resumed or saved
- **Smoothed GPS** — fixes are Kalman-filtered and implausible jumps dropped
- **Smart tips and reminders** — data-driven nudges on the home screen
  (streak at risk, goal in reach, rest, near-miss records, backups) and at
  most one reminder notification a day
- **Trim, manual entry, partial segments** and **time in heart-rate zones**
- **Health Connect** — optional sync of finished activities
- **Auto-pause** — the clock stops when you stop, with per-sport thresholds
- **Audio cues** — spoken split announcements (time + last-km pace) via TTS
- **Interval workouts** — warmup / N×(work+rest) / cooldown with voice and
  vibration guidance and a live phase banner
- **Bluetooth heart rate** — standard BLE HR straps; live bpm while recording,
  avg/max stored per activity
- **Segments** — save any route as a segment; future activities covering it
  are timed automatically and ranked against your best
- **Splits** — per-km (or per-mile) splits with linear interpolation at split
  boundaries and pace bars
- **Best efforts** — fastest 400 m / 1 km / 1 mile / 5k / 10k / half / full
  marathon (runs) or 5k–100k (rides), found with a sliding-window sweep and
  cached per activity
- **Personal records** — all-time best efforts per sport with gold/silver/
  bronze ranks on each activity, improvement over your previous best and
  NEW badges, plus milestones (longest, most climbing, fastest average, top
  speed, biggest week and month)
- **Training analytics** — weekly/monthly distance charts, streaks,
  training-load ramp warning, all-time totals, per-sport filtering
- **Weekly distance goal** with progress tracking on the home feed
- **Route thumbnails** on every feed card, drawn straight from the GPS track
- **Share studio** — live-preview share cards in five styles (your own
  photo with drag-and-pinch framing, a real map, route on a gradient,
  minimal, transparent sticker), story / post / square formats, text at the
  top or bottom, selectable stats and a personal-record badge
- **GPX export & import**, plus full **JSON backup/restore** of all data
- **Calorie estimation** (MET-based, using your weight)
- **Heart rate zones** computed from your max HR
- Perceived-effort rating on save, 3-2-1 start countdown, keep-screen-on,
  discard confirmation, first-run onboarding
- Metric / imperial units, dark theme incl. dark map tiles

## Architecture

- **UI**: Jetpack Compose + Material 3, Navigation Compose, MVVM with
  `StateFlow`
- **Tracking**: foreground `Service` + FusedLocationProvider; state shared with
  the UI through a process-wide `TrackingStateHolder`
- **Persistence**: Room (activities + GPS track points), DataStore preferences
  for settings
- **Maps**: MapLibre Native + OpenFreeMap vector tiles and offline regions
- **DI**: lightweight manual container (`AppContainer`)

```
app/src/main/java/com/ostrava/app/
├── data/          Room database, DAOs, repositories, DataStore settings
├── di/            AppContainer
├── domain/        Models, split/best-effort/calorie calculations, formatters
├── export/        GPX export + share
├── tracking/      Foreground tracking service + shared recording state
└── ui/            Compose screens: feed, record, detail, stats, profile
```

## Building (Android)

Requires JDK 17+ and the Android SDK (compileSdk 35).

```bash
./gradlew assembleDebug   # APK at app/build/outputs/apk/debug/
./gradlew test            # JVM unit tests
```

CI builds a debug APK on every push — grab it from the workflow run's
artifacts or the `apk-dist` branch, which also holds rendered screenshots
of every screen and share card. All builds are signed with the committed
sideload key (`app/sideload.keystore`) so they install over one another;
use your own private key for a Play Store release.
You can also start a build manually from **Actions → CI → Run workflow**.

To publish a release APK, push a version tag such as `v1.3.0`. CI tests the
app, builds the optimized release APK, and attaches it to a GitHub Release
with generated release notes.

## Permissions

| Permission | Why |
|---|---|
| `ACCESS_FINE_LOCATION` | GPS track recording |
| `FOREGROUND_SERVICE_LOCATION` | Keep recording with the app in background |
| `POST_NOTIFICATIONS` | Live recording notification (Android 13+) |
| `INTERNET` | OpenFreeMap map tiles |

Map data © OpenMapTiles · © OpenStreetMap contributors.

Offline areas are user-started from the Map tab. OpenFreeMap allows up to
3,000 tiles and 50 MB per download. Saved areas are stored in app data and are
removed if you uninstall the app or clear its storage.
