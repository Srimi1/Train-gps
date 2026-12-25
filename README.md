# RailTrace

**Offline-first live train tracking for Indian Railways, built for Android.**

RailTrace follows your train using the phone's GPS and cell-tower observations matched against a complete all-India timetable and cell-tower database bundled inside the APK. It works with **zero internet, zero login, zero ads, and zero third-party analytics**. An optional **Supabase** backend powers opt-in crowdsourced tower surveys and SHA-256 verified over-the-air database updates.

| | |
| --- | --- |
| Package | `com.railtrace.app` |
| Version | `2.0.0` (`versionCode 2`) |
| Minimum Android | 8.0 (API 26), target/compile API 36 |
| UI & Design System | Material 3 Jetpack Compose (BOM `2026.01.01`) · **MySkap Editorial Paper & Cobalt** gamut (`DESIGN.md`) |
| Bundled database | `2026.12.2` — 5,208 trains, 8,990 stations, 417,080 scheduled stops, 1,679,298 mapped cell towers (93.3 MB, ~32.5 MB compressed in APK) |
| Release APK | `app/build/outputs/apk/release/app-release.apk` — 34,686,344 bytes (33.08 MiB), SHA-256 `6a31ba9758514059aeac39dab938cab52a209a397ed36ca584288d7f470cdba8` |
| Debug APK | `app/build/outputs/apk/debug/app-debug.apk` — 57,219,392 bytes (54.57 MiB), SHA-256 `ae36fe0cb9f923dbc86d19c715b4313dad17bc59891572a7ffecf02db6deaa97` |

The release APK is currently signed with the local debug keystore (see [Signing](#signing)) so it can be sideloaded immediately. Configure your own `keystore.properties` before publishing a long-lived Play Store or public release.

---

## What's New in v2.0.0

- **MySkap Editorial Paper & Electric Cobalt UI/UX (`DESIGN.md`)**:
  - 4 themes selectable in Settings: **MySkap Paper** (default tactile warm paper `#F4F0E7` + electric cobalt `#145CFF` + deep royal navy `#0D347F` hero bands + `3dp` hard-offset ink shadows), **Midnight Navy**, **AMOLED**, and **System**.
  - Tabular numerals (`tnum`) enforced across every clock, ETA, countdown, delay badge, distance, and speed readout.
  - Lifecycle-safe Lottie vector animations (`lottie-compose:6.7.1`) and native Compose spring micro-interactions respecting Android's reduced-motion setting (`ANIMATOR_DURATION_SCALE == 0`).
- **Interactive 360° 3D Spinning Globe (100% Offline)**:
  - Native 60fps 3D orthographic spherical projection rendered directly in Compose `Canvas` — drag 360° freely and pinch-to-zoom with zero WebView and zero network.
  - On **Home**: showcases India's golden railway corridors with animated luminous train pulses.
  - On **Live Ride (`360° Globe` tab)**: plots your active train's real `(lat, lng)` route from `rail.db` directly across India on the 3D Earth with a live pulsing train beacon.
- **Speed-Reactive Animated Express Train Scene**:
  - Custom 60fps Compose Canvas express locomotive & coaches racing past parallax overhead catenary masts and sleepers, scaling animation velocity dynamically with your live GPS speed (`km/h`).
- **Flagship Live Ride Screen (`Timeline` | `2D Map` | `360° Globe`)**:
  - Live Telemetry Hero with smoothed GPS speed (`km/h`), delay readout, confidence bar, live-ticking fix age, and ETA countdown.
  - Vertical railway timeline with dual-tone spine, smoothly animated proportional Train Position Marker, collapsible passed stops, `"Center on Train"` FAB, searchable full-route Position Correction sheet, and End Ride confirmation dialog.
  - **100% Offline 2D Vector Route Map**: pinch-zoom, pan, collision-avoided station labels, clickable pins, and GPS accuracy ring.
  - **Station Wake-Up Alarms**: tap any upcoming stop to set distance (`5/10/20 km`) and/or time (`10/15/30 min`) arrival alerts with high-priority sound & vibration notification.
- **Smart Search & Station-to-Station Discovery**:
  - Instant indexed **From → To station-to-station** search across `rail.db` with station autocomplete, swap button, category filter chips (`All`, `Rajdhani / Shatabdi`, `Superfast`, `Express`, `Passenger`, `Favorites`), persisted favorites, and recent searches (`UserDb` schema v2 with safe additive upgrade).
- **Train Route Detail & Boarding Picker**:
  - Visual vertical timeline with `Day N` dividers, halt durations, inline stop filter, and **1-tap "Nearest (GPS)"** station auto-detector.
- **Ride History & Crossing Log**:
  - Dedicated **History** tab + **Ride Log Detail** screen inspecting every recorded GPS/Cell/Manual station crossing, delete ride confirmation, and 1-tap **"Track This Train Again"**.
- **Upgraded Foreground Notification**:
  - Live journey progress bar, concise next-stop ETA + delay line, direct deep-link tap straight to `LiveRideScreen`, plus **"Reached &lt;next&gt;"** and **"End ride"** quick actions.
- **Supabase Backend (`backend/supabase/`)**:
  - Production Postgres schema with India bounding-box `CHECK` constraints, strict **Row Level Security (RLS)**, atomic deduplicating RPCs, public-read `db-packs` Storage bucket, and Deno Edge Function `railtrace-api`.

---

## Install

1. Copy `app/build/outputs/apk/release/app-release.apk` (or download from GitHub Releases) to your Android phone, or run `adb install -r app/build/outputs/apk/release/app-release.apk`.
2. On first launch, complete or skip the **Onboarding Guide** to grant Precise Location (required for GPS + cell-tower reading), Notifications (Android 13+), and optional Unrestricted Battery for overnight journeys.
3. Search a train or station pair → choose your boarding station → **Start Live Tracking**.

---

## How Tracking Works

The tracking engine is pure Kotlin (`app/src/main/java/com/railtrace/app/engine/RideEngine.kt`), verified by **19 pure-JVM unit tests** (`RideEngineTest` + `RailTraceV2Test`).

- **Schedules** are anchored at local midnight and shifted by the rolling median delay (last up to 5 station-crossing offsets out of a 9-sample window).
- **GPS fixes** (accuracy ≤ 300 m, within 15 km of the route polyline) snap onto the stop-coordinate polyline, reject implausible teleports, compute smoothed live speed (`km/h`), and update progress directly while fresh (75 s).
- **Cell observations** (`CellInfo` via `TelephonyManager`: GSM/UMTS/LTE/NR) match against 1,679,298 mapped towers in `cell_towers` using distance, sequence, and schedule-time scoring. Never requests `READ_PHONE_STATE`.
- **Manual anchors** ("Reached &lt;station&gt;" or searchable station picker) establish high-confidence anchors and rebase midnight if needed.
- **Wake-up alarms** evaluate remaining route distance, delay-adjusted ETA countdown, and station crossings in `WakeUpAlarmEvaluator`.

---

## Build

Requirements: JDK 17+ and Android SDK (platform 36).

```bash
# Pure-JVM unit tests (19 tests)
./gradlew --no-daemon :app:testDebugUnitTest

# Android Lint
./gradlew --no-daemon :app:lintDebug

# Debug APK (cleartext allowed for local dev)
./gradlew --no-daemon :app:assembleDebug

# Release APK (minified & shrunk with R8)
./gradlew --no-daemon :app:assembleRelease
```

Override the baked-in Supabase endpoint or publishable anon key at build time (never embed `service_role` or `ADMIN_TOKEN`!):

```bash
./gradlew --no-daemon :app:assembleRelease \
  -Prailtrace.supabaseUrl=https://<your-ref>.supabase.co/functions/v1/railtrace-api \
  -Prailtrace.supabaseAnonKey=<your-publishable-anon-key>
```

### Signing

`app/build.gradle.kts` reads `keystore.properties` from the repo root if present; otherwise it signs with the local debug keystore. Never commit keystores or `keystore.properties` (excluded in `.gitignore`).

```properties
storeFile=/absolute/path/to/railtrace-release.jks
storePassword=...
keyAlias=railtrace
keyPassword=...
```

---

## Supabase Backend (Optional)

RailTrace v2.0.0 ships pre-configured with its live Supabase Edge Function API (`backend/supabase/`). The legacy Cloudflare Worker backend remains preserved under `backend/worker/`.

- **SQL Migration & RLS**: [`backend/supabase/migrations/001_railtrace_schema.sql`](backend/supabase/migrations/001_railtrace_schema.sql)
- **Edge Function**: [`backend/supabase/functions/railtrace-api/index.ts`](backend/supabase/functions/railtrace-api/index.ts)
- **Deployment Guide**: [`backend/supabase/README.md`](backend/supabase/README.md)

| Method & path | Auth | Purpose |
| --- | --- | --- |
| `GET /health` | public / anon | Liveness & API version |
| `POST /v1/samples` | public / anon | Upload opt-in survey batch (≤ 1000 samples, ≤ 512 KB, deduplicated) |
| `GET /v1/packs/latest` | public / anon | Latest published OTA `rail.db` pack metadata |
| `GET /v1/stats` | public / anon | Aggregate counters (`samples`, `devices`, `towers`, `pack_version`) |
| `GET /v1/admin/samples` | `Bearer ADMIN_TOKEN` | Paginated raw sample export (`tools/aggregate_surveys.py`) |
| `POST /v1/packs` | `Bearer ADMIN_TOKEN` | Publish/update an OTA database pack (`tools/publish_pack.py`) |
| `DELETE /v1/packs/:version` | `Bearer ADMIN_TOKEN` | Unpublish a database pack |

---

## Project Layout

```
Train-gps/
├── DESIGN.md                        MySkap Paper & Cobalt design system specification
├── .github/workflows/android-ci.yml Automated test, lint, and APK CI workflow
├── app/
│   ├── build.gradle.kts             v2.0.0, compileSdk 36, Compose BOM, lottie-compose 6.7.1
│   ├── proguard-rules.pro           R8 keep rules for Lottie, org.json, and models
│   └── src/
│       ├── main/assets/db/rail.db   Bundled offline SQLite database (93.3 MB)
│       ├── main/res/raw/            Custom MySkap-tinted vector Lottie JSON animations
│       ├── main/java/com/railtrace/app/
│       │   ├── data/                RailDb, RailRepository, Settings, UserDb (v2)
│       │   ├── engine/              RideEngine (pure Kotlin), EngineModels, WakeUpAlarmEvaluator
│       │   ├── telephony/           CellReader, CellMonitor, GpsMonitor
│       │   ├── sync/                BackendClient, SurveyUploader, PackUpdater
│       │   ├── tracking/            TrackingController, TrainTrackingService, RideText
│       │   └── ui/
│       │       ├── theme/           Color (Paper/Navy/AMOLED), Typography (tnum), RailTraceTheme
│       │       ├── navigation/      AppScreen, AppRoot (animated transitions & deep-link)
│       │       ├── components/      Interactive360Globe, AnimatedExpressTrain, OfflineRouteMapCanvas,
│       │       │                    MySkapChrome, OnboardingSheet, RailComponents, RailMotion
│       │       └── screens/         Home, Search, TrainDetail, LiveRide, RideHistory, Settings, Debug
│       └── test/java/com/railtrace/app/
│           ├── engine/RideEngineTest.kt (15 JVM tests)
│           └── RailTraceV2Test.kt       (4 JVM tests)
├── backend/
│   ├── supabase/                    Postgres migration + RLS + Storage + railtrace-api Edge Function
│   └── worker/                      Legacy Cloudflare Worker + D1 (preserved)
└── tools/
    ├── aggregate_surveys.py         Supabase/Worker admin export -> survey CSV
    └── publish_pack.py              Publish OTA rail.db packs
```

---

## License & Privacy

- **Code**: Apache License 2.0 ([`LICENSE`](LICENSE)).
- **Offline Data**: DataMeet Railways (CC BY-SA), OpenCelliD (CC BY-SA 4.0), Mozilla Location Service (CC0).
- **Privacy**: Zero accounts, zero ads, zero analytics. Cell-tower survey sharing is **OFF by default**; nothing leaves the phone unless explicitly enabled in Settings.
