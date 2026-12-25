# Changelog

All notable changes to **RailTrace** are documented in this file.
The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/).

---

## [2.1.0] — Candidate (not published)

- Refreshed schedules for trains 15126 and 12791; added BNRS/DDU/PRYJ/PRRB aliases and excluded non-stopping geometry nodes from passenger search and boarding.
- GPS readings use actual acquisition age, reject stale and out-of-order inputs, prefer a fresh GPS fix over cell estimates, and require physical proximity or a manual anchor to confirm arrival. Timetable-only estimates are explicitly labeled, not remote live tracking.
- Denied browser cross-origin access by default on both backends; exact HTTPS origin allowlisting and bounded preflight are configurable.
- Removed the hardcoded default publishable token; build-time configuration is required for authenticated cloud features.
- Added location consent and transport validation, fail-closed pack integrity and version checks, backend request bounds and location minimization.
- Prevented production APK publication with an ephemeral debug key; previous release signing continuity is not available.
- Test cases cover missing routes, invalid locations, stale fixes, false arrival, GPS priority, and security boundaries. Physical onboard performance remains unverified.

## [2.0.0] — 2026-12-25

A complete visual, interactive, and backend overhaul while keeping the core **100% offline Indian Railways tracking engine** intact.

### Added
- **MySkap Editorial Paper & Electric Cobalt Design System (`DESIGN.md`)**:
  - Four selectable themes in Settings: **MySkap Paper** (default `#F4F0E7` warm paper + `#145CFF` electric cobalt + `#0D347F` royal navy gradient bands + hard `3dp` ink offset shadows), **Midnight Navy**, **AMOLED Black**, and **System**.
  - Tabular numerals (`fontFeatureSettings = "tnum"`) enforced across every clock, ETA, countdown, delay delta, distance, and speed figure.
  - Custom MySkap-tinted vector Lottie animations (`lottie-compose:6.7.1`) for signal-searching radar, live train indicator, arrival celebration, and empty states — with full `ANIMATOR_DURATION_SCALE == 0` reduced-motion fallbacks.
- **Interactive 360° 3D Spinning Globe (`Interactive360Globe.kt`)**:
  - 100% offline native Jetpack Compose `Canvas` orthographic spherical projection with 360° drag inertia and pinch-to-zoom (zero WebView, zero map API keys).
  - Home dashboard globe showing India's major rail corridors and live luminous train pulses.
  - Live Ride `360° Globe` tab plotting your active train's real `(lat, lng)` route from `rail.db` with a pulsing train beacon.
- **Speed-Reactive Animated Express Train (`AnimatedExpressTrain.kt`)**:
  - 60fps native Compose `Canvas` express train scene with parallax overhead catenary masts, sleepers, glowing windows, headlight cone, and animation speed coupled to live GPS speed (`km/h`).
- **Flagship Live Ride Screen (`Timeline` | `2D Map` | `360° Globe`)**:
  - Live Telemetry Hero card with smoothed GPS speed (`km/h`), color-coded delay pill, confidence indicator, live-ticking fix age, and animated journey progress rail.
  - Dual-tone vertical route timeline with smoothly animated proportional Train Position Marker, collapsible passed stops, `"Center on Train"` FAB, searchable full-route Position Correction sheet, and End Ride confirmation dialog.
  - **100% Offline 2D Vector Route Map (`OfflineRouteMapCanvas.kt`)**: pinch-zoom, pan, reset bounds, collision-avoided station labels, clickable pins, and GPS accuracy ring.
  - **Station Wake-Up Alarms (`WakeUpAlarmEvaluator`)**: tap any upcoming stop to schedule distance (`5 / 10 / 20 km`) and/or time (`10 / 15 / 30 min`) arrival alerts firing high-priority sound + vibration notifications.
- **Smart Search & Station-to-Station Discovery**:
  - Instant indexed **From → To station-to-station** lookup across 5,208 trains and 8,990 stations in `rail.db`, with station autocomplete, swap button, train category filter chips, persisted favorites, and recent searches (`UserDb` schema `v1 → v2` additive migration).
- **Train Detail & Boarding Picker**:
  - Visual vertical route timeline with `Day N` dividers, halt durations, inline stop filter, and **1-tap "Nearest (GPS)"** station auto-detection.
- **Ride History & Crossing Log (`RideHistoryScreen.kt`)**:
  - Dedicated **History** tab and **Ride Log Detail** screen showing every recorded GPS/Cell/Manual station crossing, observed time, delay delta, delete confirmation, and 1-tap **"Track This Train Again"**.
- **First-Run Onboarding & Battery Reliability Sheet (`OnboardingSheet.kt`)**:
  - Skippable onboarding explaining offline GPS + Cell-Tower tracking, clean Location & Android 13+ Notification prompts, and a 1-tap system battery-optimization shortcut.
- **Upgraded Ongoing Foreground Notification**:
  - Live journey progress bar, next-stop ETA + delay readout, direct deep-link tap into `LiveRideScreen`, plus **"Reached `<next>`"** and **"End ride"** quick actions.
- **Supabase Backend (`backend/supabase/`)**:
  - Reproducible SQL migration with India bounding-box `CHECK` constraints, strict Row Level Security (RLS), atomic deduplicating RPCs, public-read `db-packs` Storage bucket, and Deno Edge Function `railtrace-api`.
  - Updated `tools/aggregate_surveys.py` and `tools/publish_pack.py` to support Supabase endpoints.
- **CI & Automated Testing**:
  - Added `.github/workflows/android-ci.yml` for automated unit testing, Android Lint, and APK builds.
  - Expanded pure-JVM test suite to **19 unit tests** (`RideEngineTest` + `RailTraceV2Test`).

### Changed
- Bumped version to `2.0.0` (`versionCode = 2`), `compileSdk` / `targetSdk` 36, Compose BOM `2026.01.01`.
- Fixed all Kotlin compiler warnings (`compileDebugKotlin` & `compileReleaseKotlin` build with **0 warnings**) and Android Lint API 29 `CellInfoNr` guard (**0 Lint errors**).
- Upgraded `app/proguard-rules.pro` for clean R8 release minification (Release APK reduced to **33.08 MiB**).
- Preserved legacy Cloudflare Worker under `backend/worker/`.

---

## [1.0.0] — Initial Offline Release

- Core pure-Kotlin offline tracking engine (`RideEngine.kt`) with GPS polyline snapping, 1.67M cell-tower matching, and rolling median delay estimation.
- Bundled offline SQLite timetable & cell-tower database (`rail.db` `2026.12.2`).
- Foreground tracking service (`TrainTrackingService.kt`), basic Compose UI, and legacy Cloudflare Worker backend.
