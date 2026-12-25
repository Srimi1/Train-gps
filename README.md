<div align="center">

<img src="docs/media/banner-hero.jpg" alt="RailTrace v2.0 — Offline Indian Railways Live Train Tracker with 360° 3D Globe & Animated Express Train" width="100%" />

<br />
<br />

# RailTrace

**Offline-first onboard train tracking for Indian Railways, with clearly labeled timetable estimates.**

[![Release v2.0.0](https://img.shields.io/badge/Release-v2.0.0-145CFF?style=for-the-badge&logo=github)](https://github.com/Srimi1/Train-gps/releases/tag/v2.0.0)
[![Download APK](https://img.shields.io/badge/Download-app--release.apk_(33.1_MB)-006842?style=for-the-badge&logo=android&logoColor=white)](https://github.com/Srimi1/Train-gps/releases/download/v2.0.0/app-release.apk)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B_(API_26–36)-111316?style=for-the-badge&logo=android&logoColor=3DDC84)](app/build.gradle.kts)
[![Kotlin 2.3.21](https://img.shields.io/badge/Kotlin-2.3.21-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](app/build.gradle.kts)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack_Compose-Material_3-0D347F?style=for-the-badge&logo=jetpackcompose&logoColor=white)](DESIGN.md)
[![100% Offline](https://img.shields.io/badge/Offline-GPS_%2B_1.67M_Towers-FFCC54?style=for-the-badge&logoColor=111316)](#how-it-works)
[![Supabase](https://img.shields.io/badge/Backend-Supabase_(Optional)-3ECF8E?style=for-the-badge&logo=supabase&logoColor=111316)](#supabase-backend-optional)
[![License](https://img.shields.io/badge/License-Apache_2.0-4E4F4C?style=for-the-badge)](LICENSE)

<br />

[Download v2.0.0 APK](https://github.com/Srimi1/Train-gps/releases/download/v2.0.0/app-release.apk) ·
[Live Demo & Video](#live-demo--walkthrough) ·
[Screenshots](#screenshots) ·
[How It Works](#how-it-works) ·
[Build from Source](#build-from-source) ·
[Supabase Backend](#supabase-backend-optional) ·
[Design System](DESIGN.md)

</div>

---

RailTrace tracks your train across India using your phone's **GPS receiver** and **serving cellular towers**, matched locally against a dated, incomplete all-India timetable and cell-tower SQLite database bundled right inside the APK (**5,208 trains · 8,990 stations · 417,080 stops · 1,679,298 cell towers**).

It works in **airplane mode (GPS)** or **zero mobile data (GPS + Cell Towers)** — with **zero mandatory login, zero ads, zero tracking SDKs, and zero `READ_PHONE_STATE` permission**.

---

## 2.1 reliability candidate

Two scheduled services (15126 Patna–Banaras and 12791 Secunderabad–Danapur) and current station aliases are refreshed by a small bundled overlay. GPS acquisition time, arrival confirmation, cell fallback and source labels are corrected. See [Tracking limitations](docs/TRACKING_LIMITATIONS.md), [Timetable corrections](docs/timetable-overlay.md), and [Security](SECURITY.md). This repository candidate does **not** include a live official rail telemetry feed. The v2.0.0 links below refer to the previous published release, not this unreleased candidate.

## Live Demo & Walkthrough

<div align="center">

<img src="docs/media/railtrace-globe-train-demo.gif" alt="RailTrace v2.0.0 Live 360° India Rail Globe and Speed-Reactive Animated Express Train Demo" width="92%" />

<br />

**Interactive 360° 3D India Rail Globe (real `12951` coordinates from `rail.db`) + Speed-Reactive Animated Express Train**

> **Watch the Full HD Product Walkthrough Video (1280×720 MP4):**
> [**`docs/media/railtrace-v2-demo.mp4`**](docs/media/railtrace-v2-demo.mp4)

</div>

---

## Screenshots

Crafted with the **MySkap Editorial Paper & Electric Cobalt** color gamut ([`DESIGN.md`](DESIGN.md)) — warm high-contrast paper (`#F4F0E7`) for bright train windows, electric cobalt (`#145CFF`) and royal navy (`#0D347F`) instrument bands, tabular numerals (`tnum`), and switchable **Midnight Navy** & **AMOLED** night themes.

<table>
  <tr>
    <td align="center" width="20%">
      <img src="docs/media/screen-home-globe.jpg" alt="Home Command Center with 360° Globe" width="100%" /><br />
      <strong>1. Home & 360° Globe</strong><br />
      <sub>Editorial Paper · Drag-to-spin India corridors & quick launch</sub>
    </td>
    <td align="center" width="20%">
      <img src="docs/media/screen-search-s2s.jpg" alt="Station-to-Station Search" width="100%" /><br />
      <strong>2. Station-to-Station</strong><br />
      <sub>Instant offline From → To lookup, category chips & favorites</sub>
    </td>
    <td align="center" width="20%">
      <img src="docs/media/screen-live-timeline.jpg" alt="Flagship Live Ride Timeline" width="100%" /><br />
      <strong>3. Live Ride Timeline</strong><br />
      <sub>Animated express train, GPS speed, delay-adjusted ETAs & alarms</sub>
    </td>
    <td align="center" width="20%">
      <img src="docs/media/screen-live-globe.jpg" alt="Live 360° 3D Orbit View" width="100%" /><br />
      <strong>4. Live 360° 3D Globe</strong><br />
      <sub>Active train's real rail.db route & pulsing beacon in 3D</sub>
    </td>
    <td align="center" width="20%">
      <img src="docs/media/screen-navy-dark-map.jpg" alt="Midnight Navy Offline 2D Map" width="100%" /><br />
      <strong>5. Midnight Navy Map</strong><br />
      <sub>100% offline 2D vector polyline, pinch-zoom & GPS ring</sub>
    </td>
  </tr>
</table>

---

## Download & Install (v2.0.0)

Grab the ready-to-install release APK directly from **[GitHub Releases → `v2.0.0`](https://github.com/Srimi1/Train-gps/releases/tag/v2.0.0)**:

| Artifact | File Size | Checksum Verification |
| --- | --- | --- |
| **[`app-release.apk`](https://github.com/Srimi1/Train-gps/releases/download/v2.0.0/app-release.apk)** *(R8 minified, Android 8.0+)* | **~33.1 MiB** | Verified via [`SHA256SUMS.txt`](https://github.com/Srimi1/Train-gps/releases/download/v2.0.0/SHA256SUMS.txt) |
| **[`SHA256SUMS.txt`](https://github.com/Srimi1/Train-gps/releases/download/v2.0.0/SHA256SUMS.txt)** *(CI-generated manifest)* | Checksum file | Run `sha256sum -c SHA256SUMS.txt` |

### Quick Start
1. **Install**: Download [`app-release.apk`](https://github.com/Srimi1/Train-gps/releases/download/v2.0.0/app-release.apk) on Android 8.0+ (or run `adb install -r app-release.apk`).
2. **Permissions**: On first launch, follow (or skip) the lightweight Onboarding Guide to grant **Precise Location** (for GPS + serving cell towers), **Notifications** (Android 13+ live progress & wake-up alarms), and optional **Unrestricted Battery** for overnight journeys.
3. **Track**: Search any train number/name or **From → To** station pair → tap **Nearest (GPS)** or pick your boarding station → **Start Live Tracking**.

> **Signing note:** The published v2.0.0 APK used a temporary Android debug signing certificate. A new signing key cannot upgrade that installation in place. Back up/export any needed history before uninstalling. The 2.1 release workflow requires a durable production signing key; until then, build and test privately.

---

## How It Works

RailTrace runs a deterministic, pure-Kotlin sensor-fusion tracking engine ([`RideEngine.kt`](app/src/main/java/com/railtrace/app/engine/RideEngine.kt)) completely on-device inside a foreground Android service ([`TrainTrackingService.kt`](app/src/main/java/com/railtrace/app/tracking/TrainTrackingService.kt)).

### End-to-End Architecture & Sensor Fusion Pipeline

```mermaid
flowchart TD
    subgraph SENSORS["On-Device Sensors (Zero Internet Required)"]
        GPS["GpsMonitor<br/>Lat/Lng · Accuracy · Speed"]
        CELL["CellMonitor + CellReader<br/>GSM / UMTS / LTE / 5G NR CellInfo<br/>(No READ_PHONE_STATE)"]
        MANUAL["User Manual Anchor<br/>'Reached Next Stop' / Station Picker"]
    end

    subgraph LOCALDB["Bundled Offline SQLite (93.3 MB in APK)"]
        RAILDB["rail.db (v2026.12.2)<br/>5,208 Trains · 8,990 Stations<br/>417,080 Stops · 1,679,298 Cell Towers"]
        USERDB["user.db (Schema v2)<br/>Ride History · Crossings<br/>Favorites · Survey Queue"]
    end

    subgraph ENGINE["Pure-Kotlin RideEngine (19/19 JVM Tests)"]
        SNAP["GPS Polyline Snapper<br/>Acc ≤ 300m · ≤ 15km corridor<br/>Teleport Rejection & Smoothed km/h"]
        MATCH["Cell Tower Matcher<br/>Score = (0.55·sDist + 0.25·sSeq + 0.20·sTime) × sKey"]
        DELAY["Rolling Median Delay<br/>Last 5 crossings / 9-sample window<br/>Local Midnight Rebase"]
        ALARM["WakeUpAlarmEvaluator<br/>Remaining km & ETA min trigger"]
    end

    subgraph UI["Jetpack Compose UI & System Integration"]
        LIVE["LiveRideScreen<br/>Timeline · 2D Vector Map · 360° 3D Globe<br/>Speed-Reactive Express Train"]
        NOTIF["Ongoing Foreground Notification<br/>Progress Bar · Deep-Link · Quick Actions"]
        WAKE["High-Priority Wake-Up Alert<br/>Sound & Vibration Before Arrival"]
    end

    subgraph CLOUD["Optional Supabase Backend (Opt-In Only)"]
        SUPA["Supabase Edge Function (railtrace-api)<br/>Postgres + Strict RLS + db-packs Storage"]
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

    USERDB -. "Opt-in only (OFF by default)<br/>Anonymous tower surveys" .-> SUPA
    SUPA -. "SHA-256 verified OTA rail.db" .-> RAILDB
```

### Inside the 4 Core Subsystems

1. **GPS Polyline Snapping & Live Speed (`RideEngine.kt`)**
   - Every valid GPS fix (`accuracy ≤ 300 m`) is projected onto the active train's stop-to-stop geographic polyline (`lat`/`lng` from `rail.db`).
   - Fixes more than `15 km` off-corridor or exhibiting physically implausible teleport jumps are rejected automatically.
   - Consecutive valid fixes compute an exponentially smoothed live train speed (`km/h`), driving both the telemetry readout and the **Animated Express Train** velocity.
2. **Offline Cell-Tower Matching (`CellMonitor.kt` + `RailDb.kt`)**
   - Inside metal AC coaches or deep rural stretches where GPS weakens, `CellReader` reads serving GSM / UMTS / LTE / 5G NR `CellInfo` tuples `(radio, mcc, mnc, area, cell)` — **without** requesting `READ_PHONE_STATE`.
   - `RailDb` queries the indexed **1,679,298-tower** table (`cell_towers`) and scores candidate corridor points using distance, forward route sequence, schedule time consistency, and key-match confidence:
     $$\text{score} = (0.55 \cdot s_{\text{dist}} + 0.25 \cdot s_{\text{seq}} + 0.20 \cdot s_{\text{time}}) \times s_{\text{key}}$$
   - While fresh GPS (`≤ 75 s`) is available, GPS takes precedence; when GPS drops, cell towers seamlessly maintain live progress and ETAs.
3. **Rolling Median Delay & Station Wake-Up Alarms (`WakeUpAlarmEvaluator`)**
   - Schedules are anchored to local midnight and adjusted by the rolling median delay across recent station crossings (filtering single-point noise).
   - Tap any upcoming stop on the Live Timeline to arm a **Wake-Up Alarm** (`5 / 10 / 20 km` before arrival and/or `10 / 15 / 30 min` before delay-adjusted ETA). `TrackingController` triggers a high-priority notification with sound & vibration so you never sleep past your station.
4. **100% Offline 360° 3D Globe & 2D Vector Map (`Interactive360Globe.kt`, `OfflineRouteMapCanvas.kt`)**
   - Both visualizers are pure Jetpack Compose `Canvas` — zero WebViews, zero Google Maps / Mapbox SDKs, and zero network tile requests.
   - `Interactive360Globe` implements a real 3D orthographic spherical projection with drag-to-spin inertia, pinch-to-zoom, India coastlines, Golden Quadrilateral corridors, and your active train's live `(lat, lng)` route plotted directly on the globe.

---

## Key Features (v2.0.0)

| Category | Capabilities |
| --- | --- |
| **Visual System & Themes** | 4 themes in Settings (**MySkap Paper**, **Midnight Navy**, **AMOLED Black**, **System**), tabular numerals (`tnum`), `3dp` editorial offset cards, reduced-motion compliant Lottie animations |
| **Live Ride Experience** | 3-way view switcher (**Timeline** · **2D Vector Map** · **360° 3D Globe**), speed-reactive animated express train, proportional live train marker, collapsible passed stops, `"Center on Train"` FAB, searchable Position Correction sheet, End Ride confirmation |
| **Discovery & Boarding** | Instant **Train Search** (number/name) + indexed **Station-to-Station** (`From → To`) search with autocomplete, swap button, train category filters, persisted Favorites, Recent Searches, `Day N` stop timelines, and **1-tap Nearest Station (GPS)** |
| **Reliability & History** | Foreground notification with live progress bar + deep-link tap + `"Reached <next>"` action, first-run onboarding + OEM battery shortcut, full **Ride History** with station-by-station crossing logs & `"Track Again"` |
| **Optional Cloud Sync** | Pre-wired **Supabase** backend with strict RLS, live connection & global stats check, opt-in crowdsourced cell-tower uploads (OFF by default), and SHA-256 verified OTA `rail.db` pack updates |

---

## Build from Source

### Requirements
- **JDK 17+**
- **Android SDK** (platform **API 36**, `minSdk 26`)

```bash
# 1. Run pure-JVM unit tests (19 tests: RideEngineTest + RailTraceV2Test)
./gradlew --no-daemon :app:testDebugUnitTest

# 2. Run Android Lint (0 errors)
./gradlew --no-daemon :app:lintDebug

# 3. Assemble Debug APK
./gradlew --no-daemon :app:assembleDebug

# 4. Assemble R8-minified Release APK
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
├── DESIGN.md                           MySkap Paper & Cobalt design system tokens & typography
├── CHANGELOG.md                        Release history (v2.0.0 & v1.0.0)
├── CONTRIBUTING.md                     Offline-first rules, dev setup & PR checklist
├── SECURITY.md                         Privacy guarantees, RLS model & vulnerability reporting
├── docs/media/                         Hero banner, 5 UI screenshots, animated GIF & HD MP4 demo
├── .github/
│   ├── workflows/android-ci.yml        Automated unit tests, Android Lint & APK CI workflow
│   ├── workflows/release.yml           Automated GitHub Release builder & APK publisher (v* tags)
│   ├── ISSUE_TEMPLATE/                 Bug report & feature request templates
│   └── PULL_REQUEST_TEMPLATE.md        PR verification checklist
├── app/
│   ├── build.gradle.kts                v2.0.0 · compileSdk 36 · Compose BOM · lottie-compose 6.7.1
│   ├── proguard-rules.pro              R8 keep rules for Lottie, org.json & data models
│   └── src/
│       ├── main/assets/db/rail.db      Bundled offline SQLite DB (v2026.12.2 · 93.3 MB)
│       ├── main/res/raw/               Custom MySkap-tinted vector Lottie animations
│       ├── main/java/com/railtrace/app/
│       │   ├── data/                   RailDb, RailRepository, Settings, UserDb (v2)
│       │   ├── engine/                 RideEngine (pure Kotlin), EngineModels, WakeUpAlarmEvaluator
│       │   ├── telephony/              CellReader, CellMonitor, GpsMonitor
│       │   ├── sync/                   BackendClient, SurveyUploader, PackUpdater
│       │   ├── tracking/               TrackingController, TrainTrackingService, RideText
│       │   └── ui/
│       │       ├── theme/              Color (Paper/Navy/AMOLED), Typography (tnum), RailTraceTheme
│       │       ├── navigation/         AppScreen, AppRoot (transitions & notification deep-link)
│       │       ├── components/         Interactive360Globe, AnimatedExpressTrain, OfflineRouteMapCanvas,
│       │       │                       MySkapChrome, OnboardingSheet, RailComponents, RailMotion
│       │       └── screens/            Home, Search, TrainDetail, LiveRide, RideHistory, Settings, Debug
│       └── test/java/com/railtrace/app/
│           ├── engine/RideEngineTest.kt (15 JVM unit tests)
│           └── RailTraceV2Test.kt       (4 JVM unit tests)
├── backend/
│   ├── supabase/                       Postgres migration + RLS + Storage + railtrace-api Edge Function
│   └── worker/                         Legacy Cloudflare Worker + D1 (preserved)
└── tools/
    ├── aggregate_surveys.py            Admin sample export → survey CSV
    └── publish_pack.py                 Publish SHA-256 verified OTA rail.db packs
```

---

## Contributing, Security & License

- **Contributing**: See [`CONTRIBUTING.md`](CONTRIBUTING.md) for offline-first invariants and PR guidelines.
- **Security & Privacy**: See [`SECURITY.md`](SECURITY.md) for permission details, RLS guarantees, and disclosure instructions.
- **License**: Apache License 2.0 ([`LICENSE`](LICENSE)).
- **Open-Data Attributions**:
  - Timetable & station data: [DataMeet Indian Railways](https://github.com/datameet/railways) (CC BY-SA)
  - Cell-tower location datasets: [OpenCelliD](https://opencellid.org/) (CC BY-SA 4.0) & Mozilla Location Service (CC0)
