<div align="center">

# RailTrace

**Offline-first Indian Railways tracking with an interactive rail map, 360° train views, and Community GPS for invited pilot journeys.**

[![Pilot v2.4.0](https://img.shields.io/badge/Pilot-v2.4.0-111419?style=for-the-badge&logo=github&logoColor=white)](https://github.com/Srimi1/Train-gps/releases/tag/pilot-v2.4.0)
[![Download Pilot APK](https://img.shields.io/badge/Download-Pilot_APK-0E7C52?style=for-the-badge&logo=android&logoColor=white)](https://github.com/Srimi1/Train-gps/releases/download/pilot-v2.4.0/RailTrace-Pilot-v2.4.0.apk)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B_(API_26–36)-090B0E?style=for-the-badge&logo=android&logoColor=white)](app/build.gradle.kts)
[![Kotlin 2.3.21](https://img.shields.io/badge/Kotlin-2.3.21-1C212B?style=for-the-badge&logo=kotlin&logoColor=white)](app/build.gradle.kts)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack_Compose-Material_3-262C36?style=for-the-badge&logo=jetpackcompose&logoColor=white)](DESIGN.md)
[![100% Offline](https://img.shields.io/badge/Offline-GPS_%2B_1.67M_Towers-F5F6F8?style=for-the-badge&logoColor=090B0E)](#how-it-works)
[![Supabase](https://img.shields.io/badge/Backend-Supabase_(Optional)-171B22?style=for-the-badge&logo=supabase&logoColor=34D399)](#supabase-backend-optional)
[![License](https://img.shields.io/badge/License-Apache_2.0-475569?style=for-the-badge)](LICENSE)

<br />

[Pilot field guide](docs/COMMUNITY_GPS_PILOT.md) ·
[v2.3.0 audit](docs/PILOT_RELEASE_AUDIT.md) ·
[Standard release v2.1.0](#standard-release-v210) ·
[Live Demo & Video](#live-demo--walkthrough) ·
[Screenshots](#screenshots) ·
[How It Works](#how-it-works) ·
[Tracking Limitations](docs/TRACKING_LIMITATIONS.md) ·
[Build from Source](#build-from-source) ·
[Design System](DESIGN.md)

</div>

**RailTrace Pilot v2.4.0** is the [latest GitHub release](https://github.com/Srimi1/Train-gps/releases/latest). Install the signed [Android pilot APK](https://github.com/Srimi1/Train-gps/releases/download/pilot-v2.4.0/RailTrace-Pilot-v2.4.0.apk) alongside RailTrace on Android 8.0 or newer. Enter a train number in **Map** to see just that journey. Switch between **Map**, **Stations** and **3D view**. The route and timetable estimates work offline. The private pilot feed needs internet access and a journey invite or viewer code.

<p align="center">
  <img width="23%" alt="Choose ticket PDF or text" src="docs/pilot-2.4/ticket.png">
  <img width="23%" alt="A single estimated train at Nangi with Akra next" src="docs/pilot-2.4/route.png">
  <img width="23%" alt="Patna to Banaras stops and passing stations" src="docs/pilot-2.4/stations.png">
  <img width="23%" alt="Confirm the one-minute destination alarm for Banaras" src="docs/pilot-2.4/alarm.png">
</p>

**Going to sleep on the train?** Choose **Ticket PDF or text** or enter the train number. Once aboard, confirm your destination and start onboard tracking for a one-time alert about one minute before estimated arrival. PDF reading stays on the phone. [Setup and limitations](docs/LIVE_RAIL_MAP.md#ticket-pdf-and-destination-alert)

---

RailTrace tracks your onboard train journey across India using your phone's **GPS receiver** and **serving cellular towers**, matched locally against a bundled offline timetable and cell-tower SQLite database (**9,285+ trains · 9,621 stations · 183,443 halting stops (627,787 route nodes) · 1,679,298 cell towers**, catalog **`2026.12.4`**).

Built as a stark **Black & White Monochrome 2D Architectural Instrument** anchored on 100% offline 2D vector cartography — with **zero internet required, zero mandatory login, zero ads, zero analytics, and zero `READ_PHONE_STATE` permission**.

> Onboard GPS, cell and timetable tracking work on-device. Community GPS uses a private online feed. Official railway positions require an authorized source. The app labels cell and timetable estimates. Bundled catalog `2026.12.4` includes Vande Bharat, Amrit Bharat, and Namo Bharat operating days, plus verified timetable updates for `15126` (Patna–Banaras) and `12791` (Secunderabad–Danapur) and the `BNRS`/`DDU`/`PRYJ`/`PRRB` station aliases. See [tracking limitations](docs/TRACKING_LIMITATIONS.md), [timetable data](docs/timetable-overlay.md), and [security](SECURITY.md).

---

## Live Demo & Walkthrough

The demo below shows the standard v2.1.0 app.

<div align="center">

<img src="docs/media/railtrace-mono-demo.gif" alt="RailTrace v2.1.0 2D Monochrome Offline Vector Map and Wireframe CAD Train Schematic Demo" width="92%" />

<br />

**100% Offline 2D Monochrome Vector Route Map (real `12951` coordinates from `rail.db`) + 60fps Wireframe CAD Train Schematic**

> **Watch the Full HD Product Walkthrough Video (1280×720 MP4):**
> [**`docs/media/railtrace-v2-demo.mp4`**](docs/media/railtrace-v2-demo.mp4)

</div>

---

## Screenshots

Designed from scratch around our **100% Offline 2D Vector Map** aesthetic ([`DESIGN.md`](DESIGN.md)) — matte **Obsidian** monochrome dark default (`#090B0E`), razor-sharp `1dp` hairline borders, pure wireframe 2D vector art, tabular monospace numerals (`tnum`), and a stark **White Monochrome** daylight mode (`#F7F7F5`) for sunny train windows.

<table>
  <tr>
    <td align="center" width="20%">
      <img src="docs/media/screen-home-vector.jpg" alt="Home 2D Offline India Vector Map" width="100%" /><br />
      <strong>1. Home · 2D Vector India</strong><br />
      <sub>Interactive 2D India rail network, gliding corridor pulses & wireframe train</sub>
    </td>
    <td align="center" width="20%">
      <img src="docs/media/screen-live-map-2d.jpg" alt="Flagship 2D Offline Vector Route Map" width="100%" /><br />
      <strong>2. Flagship 2D Vector Map</strong><br />
      <sub>India coastline backdrop, real rail.db polyline, radar reticle & scale bar</sub>
    </td>
    <td align="center" width="20%">
      <img src="docs/media/screen-live-timeline.jpg" alt="Live Ride Timeline & Wireframe Train" width="100%" /><br />
      <strong>3. Live Timeline & CAD Train</strong><br />
      <sub>60fps wireframe train synced to GPS speed, delay ETAs & wake-up alarms</sub>
    </td>
    <td align="center" width="20%">
      <img src="docs/media/screen-search-s2s.jpg" alt="Station-to-Station Search" width="100%" /><br />
      <strong>4. Station-to-Station</strong><br />
      <sub>Instant offline From → To search across 9,285 trains, travel days & favorites</sub>
    </td>
    <td align="center" width="20%">
      <img src="docs/media/screen-white-daylight.jpg" alt="Stark White Monochrome Daylight Theme" width="100%" /><br />
      <strong>5. White Daylight Mode</strong><br />
      <sub>High-contrast glare-free black-on-white 2D vector mode for sunny windows</sub>
    </td>
  </tr>
</table>

---

## Live rail map

The Android Map tab shows a single dated journey, scheduled stops, passing stations and an interactive 360° train view. Platform numbers require fresh authorized railway data. The pilot currently shows unconfirmed platforms. Timetable estimates work offline. Community GPS requires a configured pilot endpoint and per-ride consent.

[Live rail map and pilot setup](docs/LIVE_RAIL_MAP.md)

## Standard release v2.1.0

Grab the ready-to-install release APK directly from **[GitHub Releases → `v2.1.0`](https://github.com/Srimi1/Train-gps/releases/tag/v2.1.0)**:

| Artifact | File Size | Checksum Verification |
| --- | --- | --- |
| **[`app-release.apk`](https://github.com/Srimi1/Train-gps/releases/download/v2.1.0/app-release.apk)** *(R8 minified, Android 8.0+)* | **~33.1 MiB** | Verified via [`SHA256SUMS.txt`](https://github.com/Srimi1/Train-gps/releases/download/v2.1.0/SHA256SUMS.txt) |
| **[`SHA256SUMS.txt`](https://github.com/Srimi1/Train-gps/releases/download/v2.1.0/SHA256SUMS.txt)** *(CI-generated manifest)* | Checksum file | Run `sha256sum -c SHA256SUMS.txt` |

### Quick Start
1. **Install**: Download [`app-release.apk`](https://github.com/Srimi1/Train-gps/releases/download/v2.1.0/app-release.apk) on Android 8.0+ (or run `adb install -r app-release.apk`).
2. **Permissions**: On first launch, follow (or skip) the lightweight Onboarding Guide to grant **Precise Location** (for GPS + serving cell towers), **Notifications** (Android 13+ live progress & wake-up alarms), and optional **Unrestricted Battery** for overnight journeys.
3. **Track**: Search any train number/name or **From → To** station pair → tap **Nearest (GPS)** or pick your boarding station → **Start Live Tracking**.

> **Signing note**: Earlier public previews (`v2.0.0` / `v2.1.0`) were built with a temporary Android debug signing key, so a future release signed with a permanent production keystore cannot upgrade them in-place (uninstall first after saving any needed history). Going forward, `app/build.gradle.kts` builds unsigned release APKs unless `keystore.properties` is provided, and `release.yml` requires durable production signing secrets before publishing.

---

## How It Works

RailTrace runs a deterministic, pure-Kotlin sensor-fusion tracking engine ([`RideEngine.kt`](app/src/main/java/com/railtrace/app/engine/RideEngine.kt)) completely on-device inside a foreground Android service ([`TrainTrackingService.kt`](app/src/main/java/com/railtrace/app/tracking/TrainTrackingService.kt)).

### End-to-End Architecture & Sensor Fusion Pipeline

```mermaid
flowchart TD
    subgraph SENSORS["On-Device Sensors (Zero Internet Required)"]
        GPS["GpsMonitor<br/>GPS_PROVIDER · Monotonic Age ≤ 45s"]
        CELL["CellMonitor + CellReader<br/>API 29+ requestCellInfoUpdate · GSM/UMTS/LTE/5G NR<br/>(No READ_PHONE_STATE)"]
        MANUAL["User Manual Anchor<br/>'Reached Next Stop' / Station Picker"]
    end

    subgraph LOCALDB["Bundled Offline SQLite (101.3 MB · Catalog 2026.12.4)"]
        RAILDB["rail.db (v2026.12.4)<br/>9,285 Trains · 9,621 Stations · run_days<br/>183,443 Halts (627,787 Nodes) · 1,679,298 Cell Towers"]
        USERDB["user.db (Schema v2)<br/>Ride History · Crossings<br/>Favorites · Survey Queue"]
    end

    subgraph ENGINE["Pure-Kotlin RideEngine (27/27 JVM Tests)"]
        SNAP["GPS Polyline Snapper<br/>Feasible Corridor Bounds · Teleport Rejection<br/>Smoothed km/h & Proximity Arrival"]
        MATCH["Cell Tower Matcher<br/>Score = (0.55·sDist + 0.25·sSeq + 0.20·sTime) × sKey"]
        DELAY["Rolling Median Delay<br/>Last 5 crossings / 9-sample window<br/>Local Midnight Rebase"]
        ALARM["WakeUpAlarmEvaluator<br/>Remaining km & ETA min trigger"]
    end

    subgraph UI["Monochrome 2D Vector Compose UI"]
        LIVE["LiveRideScreen<br/>Timeline · 2D Vector Map<br/>Wireframe CAD Train Schematic"]
        NOTIF["Ongoing Foreground Notification<br/>Progress Bar · Deep-Link · Quick Actions"]
        WAKE["High-Priority Wake-Up Alert<br/>Sound & Vibration Before Arrival"]
    end

    subgraph CLOUD["Optional Supabase Backend (Opt-In + Fail-Closed HTTPS)"]
        SUPA["Supabase Edge Function (railtrace-api)<br/>Postgres + Strict RLS + Exact HTTPS CORS"]
    end

    GPS --> SNAP
    CELL --> RAILDB
    RAILDB --> MATCH
    MANUAL --> DELAY

    SNAP --> DELAY
    MATCH --> DELAY
    DELAY --> ALARM
    DELAY --> USERDB

    DELAY --> LIVE
    DELAY --> NOTIF
    ALARM --> WAKE

    USERDB -. "Opt-in only (OFF by default)<br/>~110m rounded tower surveys" .-> SUPA
    SUPA -. "SHA-256 + SQLite schema verified OTA rail.db" .-> RAILDB
```

### Inside the 4 Core Subsystems

1. **GPS Polyline Snapping & Live Speed (`RideEngine.kt`)**
   - Strictly uses `GPS_PROVIDER` with monotonic sensor age (`elapsedRealtimeNanos ≤ 45 s`, rejecting stale, malformed, or mock release fixes).
   - Projects valid fixes (`accuracy ≤ 300 m`) onto feasible forward route bounds `[floorKm - 4, maxKm]`, rejects teleports, and computes smoothed live speed (`km/h`). Arrival is confirmed only via accurate GPS proximity (`≤ 350 m` of terminal) or explicit manual anchor.
2. **Offline Cell-Tower Matching (`CellMonitor.kt` + `RailDb.kt`)**
   - Inside metal AC coaches where GPS weakens, `CellMonitor` triggers API 29+ `requestCellInfoUpdate()` across GSM / UMTS / LTE / 5G NR (36-bit NCI) — **without** requesting `READ_PHONE_STATE`.
   - `RailDb` queries the indexed **1,679,298-tower** table (`cell_towers`) and scores candidate corridor points using distance, forward sequence, schedule time, and key confidence:
     $$\text{score} = (0.55 \cdot s_{\text{dist}} + 0.25 \cdot s_{\text{seq}} + 0.20 \cdot s_{\text{time}}) \times s_{\text{key}}$$
   - Fresh GPS always takes precedence over cell estimates; when neither is fresh, the UI explicitly labels `TIMETABLE ONLY` or `SIGNAL STALE`.
3. **Rolling Median Delay & Station Wake-Up Alarms (`WakeUpAlarmEvaluator`)**
   - Schedules are anchored to local midnight in `Asia/Kolkata` and adjusted by the rolling median delay across recent station crossings.
   - Tap any upcoming scheduled stop on the Live Timeline or 2D Vector Map to arm a best-effort **Wake-Up Alarm** (`5 / 10 / 20 km` before arrival and/or `10 / 15 / 30 min` before ETA).
4. **100% Offline 2D Vector Cartography & Wireframe Motion (`OfflineRouteMapCanvas.kt`, `IndiaVectorNetworkMap.kt`, `MonochromeTrainSchematic.kt`)**
   - Built entirely on native Jetpack Compose `Canvas` — zero WebViews, zero Google Maps / Mapbox SDKs, and zero network tile requests.
   - Both the Home India network map and Live Ride route map draw real 2D vector India coastlines, subtle ridge contours, hairline coordinate grids, dynamic kilometer scale bars, North compass needles, collision-avoided station capsules, and precision monochrome radar reticles.

---

## Key Features

| Category | Capabilities |
| --- | --- |
| **Monochrome 2D Design** | 4 original themes in Settings (**Obsidian** dark default, **White** daylight, **OLED** pure black, **System**), flat `1dp` hairlines, tabular numerals (`tnum`), reduced-motion compliant monochrome Lottie & CAD wireframe art |
| **Live Ride (`Timeline` · `2D Vector Map`)** | Explicit status header (`GPS FIX` / `ESTIMATED` / `SIGNAL STALE` / `TIMETABLE ONLY`), 60fps wireframe locomotive halted when speed `< 2 km/h`, proportional live train marker, collapsible passed stops, offline 2D vector polyline with India backdrop, scale bar, compass & GPS accuracy ring |
| **Discovery & Timetable (`2026.12.4`)** | Instant **Train Search** across **9,285 passenger trains** (including Vande Bharat, Amrit Bharat & Namo Bharat) + indexed **Station-to-Station** (`From → To`) search with 7-day IST travel-date `run_days` checks, `M T W T F S S` weekday chips, `BNRS`/`DDU`/`PRYJ`/`PRRB` station alias resolution, passing-node filtering, persisted Favorites, Recent Searches, `Day N` stop timelines, **1-tap Nearest Station (GPS)**, and empty-state OTA pack checks |
| **Reliability & History** | Foreground notification with live progress bar + deep-link tap + `"Reached <next>"` action, first-run onboarding + OEM battery shortcut, full **Ride History** with station-by-station crossing logs & `"Track Again"` |
| **Hardened Optional Cloud Sync** | Fail-closed HTTPS (`TransportPolicy`), endpoint-bound opt-in survey sharing (OFF by default, ~110m rounded coordinates), `PRAGMA quick_check(1)` + schema + SHA-256 verified OTA `rail.db` packs, and default-deny exact HTTPS CORS on both backends |

---

## Build from Source

### Requirements
- **JDK 17+**
- **Android SDK** (platform **API 36**, `minSdk 26`)

```bash
# 1. Run pure-JVM unit tests (27 tests: RideEngineTest + RailTraceV2Test + TransportPolicyTest)
./gradlew --no-daemon :app:testDebugUnitTest

# 2. Run timetable pipeline, catalog integrity & backend security/CORS tests
python3 tools/test_import_railpull.py
python3 tools/test_timetable_overlay.py
node --test backend/worker/test/*.test.mjs

# 3. Run Android Lint (0 errors)
./gradlew --no-daemon :app:lintDebug

# 4. Assemble Debug APK (installable for testing)
./gradlew --no-daemon :app:assembleDebug

# 5. Assemble R8-minified Release APK (unsigned unless keystore.properties is configured)
./gradlew --no-daemon :app:assembleRelease
```

Offline operation is the default. No publishable anon credential is bundled by default; optional authenticated survey and pack services require a configured publishable anon key. Override the Supabase URL or provide the publishable anon key at build time *(never embed `service_role` or `ADMIN_TOKEN` in an APK)*:

```bash
./gradlew --no-daemon :app:assembleRelease \
  -Prailtrace.supabaseUrl=https://<your-project-ref>.supabase.co/functions/v1/railtrace-api \
  -Prailtrace.supabaseAnonKey=<your-publishable-anon-key>
```

### Signing

[`app/build.gradle.kts`](app/build.gradle.kts) automatically reads `keystore.properties` from the repository root when present (ignored by `.gitignore`); without it, the release APK is built unsigned. Debug builds are for testing only; the release workflow refuses to publish debug-signed or unsigned APKs.

```properties
storeFile=/absolute/path/to/railtrace-release.jks
storePassword=your-store-password
keyAlias=railtrace
keyPassword=your-key-password
```

---

## Supabase Backend (Optional)

Browser access is denied by default; set `ALLOWED_BROWSER_ORIGINS` on the relevant backend to exact HTTPS origins if needed. Native Android clients work without CORS. Admin endpoints still require authorization.

RailTrace works 100% standalone without any server. When configured with a publishable anon key and you opt into crowdsourced cell-tower surveys or check for updated offline `rail.db` packs, the app talks to its lightweight **Supabase** Edge Function using lean `HttpURLConnection` (no heavy cloud SDKs bundled).

- **Postgres Schema & RLS Migration**: [`backend/supabase/migrations/001_railtrace_schema.sql`](backend/supabase/migrations/001_railtrace_schema.sql)
- **Deno Edge Function**: [`backend/supabase/functions/railtrace-api/index.ts`](backend/supabase/functions/railtrace-api/index.ts)
- **Deployment & Self-Hosting Guide**: [`backend/supabase/README.md`](backend/supabase/README.md)
- **Legacy Backend**: Cloudflare Worker + D1 preserved under [`backend/worker/`](backend/worker/)

| Method & Endpoint | Auth | Description |
| --- | --- | --- |
| `GET /health` | public / anon | Liveness check and API version |
| `POST /v1/samples` | public / anon | Deduplicated opt-in survey batch upload (≤ 1,000 rows, ≤ 512 KB, India bounds validated) |
| `GET /v1/packs/latest` | public / anon | Latest published OTA `rail.db` pack metadata & SHA-256 checksum |
| `GET /v1/stats` | public / anon | Aggregate counts (`samples`, `devices`, distinct `towers`, `pack_version`) |
| `GET /v1/admin/samples` | `Bearer ADMIN_TOKEN` | Paginated raw sample export ([`tools/aggregate_surveys.py`](tools/aggregate_surveys.py)) |
| `POST /v1/packs` | `Bearer ADMIN_TOKEN` | Publish or update an OTA database pack ([`tools/publish_pack.py`](tools/publish_pack.py)) |
| `DELETE /v1/packs/:version` | `Bearer ADMIN_TOKEN` | Unpublish a database pack |

---

## Project Layout

```text
Train-gps/
├── DESIGN.md                           Original Monochrome 2D Architectural design system
├── CHANGELOG.md                        Release history (v2.2.0, v2.1.0, v2.0.0 & v1.0.0)
├── CONTRIBUTING.md                     Offline-first rules, dev setup & PR checklist
├── SECURITY.md                         Privacy guarantees, RLS model & vulnerability reporting
├── docs/media/                         Monochrome 2D hero, 5 UI screens, animated GIF & HD MP4
├── .github/
│   ├── workflows/android-ci.yml        Automated unit tests, Android Lint & APK CI workflow
│   ├── workflows/release.yml           Automated GitHub Release builder & APK publisher (v* tags)
│   ├── workflows/publish-db-pack.yml   Automated OTA rail.db pack release publisher (db-* tags)
│   ├── ISSUE_TEMPLATE/                 Bug report & feature request templates
│   └── PULL_REQUEST_TEMPLATE.md        PR verification checklist
├── app/
│   ├── build.gradle.kts                v2.2.0 · compileSdk 36 · Compose BOM · lottie-compose 6.7.1
│   ├── proguard-rules.pro              R8 keep rules for Lottie, org.json & data models
│   └── src/
│       ├── main/assets/db/rail.db      Bundled offline SQLite DB (v2026.12.4 · 101.3 MB)
│       ├── main/res/raw/               Pure monochrome vector Lottie stroke animations
│       ├── main/java/com/railtrace/app/
│       │   ├── data/                   RailDb, RailRepository, Settings, UserDb (v2)
│       │   ├── engine/                 RideEngine (pure Kotlin), EngineModels, WakeUpAlarmEvaluator
│       │   ├── telephony/              CellReader, CellMonitor, GpsMonitor
│       │   ├── sync/                   BackendClient, SurveyUploader, PackUpdater, TransportPolicy
│       │   ├── tracking/               TrackingController, TrainTrackingService, RideText
│       │   └── ui/
│       │       ├── theme/              Color (Obsidian/White/OLED), Typography (tnum), RailTraceTheme
│       │       ├── navigation/         AppScreen, AppRoot (transitions & notification deep-link)
│       │       ├── components/         IndiaVectorGeo, IndiaVectorNetworkMap, OfflineRouteMapCanvas,
│       │       │                       MonochromeTrainSchematic, RailInstrumentChrome, OnboardingSheet,
│       │       │                       RailComponents, RailMotion
│       │       └── screens/            Home, Search, TrainDetail, LiveRide, RideHistory, Settings, Debug
│       └── test/java/com/railtrace/app/
│           ├── engine/RideEngineTest.kt (19 JVM unit tests)
│           ├── sync/TransportPolicyTest.kt (3 JVM unit tests)
│           └── RailTraceV2Test.kt       (5 JVM unit tests)
├── backend/
│   ├── supabase/                       Postgres migration + RLS + Storage + railtrace-api Edge Function
│   └── worker/                         Legacy Cloudflare Worker + D1 (preserved)
└── tools/
    ├── import_railpull.py              Normalize railpull / ETI2 NTES schedules + run_days
    ├── build_db.py                     Compile offline SQLite rail.db & reuse cell_towers
    ├── aggregate_surveys.py            Admin sample export → survey CSV
    └── publish_pack.py                 Publish SHA-256 verified OTA rail.db packs
```

---

## Contributing, Security & License

- **Contributing**: See [`CONTRIBUTING.md`](CONTRIBUTING.md) for offline-first invariants and PR guidelines.
- **Security & Privacy**: See [`SECURITY.md`](SECURITY.md) for permission details, RLS guarantees, and disclosure instructions.
- **License**: Apache License 2.0 ([`LICENSE`](LICENSE)).
- **Open-Data Attributions**:
  - Timetable schedules & running days: compiled from public Indian Railways schedules via [`railpull`](https://github.com/shwetankg07/railpull) / [`RailRaag`](https://github.com/shwetankg07/RailRaag) (MIT)
  - Station coordinates & corridor geometry: © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors (ODbL) & [DataMeet Indian Railways](https://github.com/datameet/railways) (CC0 / CC BY-SA)
  - Cell-tower location datasets: [OpenCelliD](https://opencellid.org/) (CC BY-SA 4.0) & Mozilla Location Service (CC0)
