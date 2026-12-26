# Changelog

All notable changes to **RailTrace** are documented in this file.
The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/).

---

## [2.2.0] — 2026-12-25

### Added
- **Expanded All-India Offline Timetable (`2026.12.4`)**:
  - Rebuilt bundled `rail.db` from current public NTES schedules via [`railpull`](https://github.com/shwetankg07/railpull), expanding coverage from 5,208 legacy routes to **9,285 active passenger trains**, **9,621 stations** (9,403 geocoded), **183,443 scheduled halting calls** (+ **444,344** intermediate rail-corridor geometry nodes = **627,787** route rows), and **1,679,298** India cell towers.
  - Added **146 Vande Bharat (`VB`)**, **Vande Bharat Sleeper (`VBS`)**, **Namo Bharat (`NaMo`)**, and **70 Amrit Bharat (`AB`)** services while excluding non-passenger parcel (`PEXP`) trains and folding in the verified `2026.12.3` route and station-alias (`BNRS`, `DDU`, `PRYJ`, `PRRB`) corrections.
  - Added [`tools/import_railpull.py`](tools/import_railpull.py) and [`tools/test_import_railpull.py`](tools/test_import_railpull.py), plus `--reuse-towers-from` and `trains.run_days` support in [`tools/build_db.py`](tools/build_db.py).
- **Running Days (`run_days`) & Catalog Update Prompt**:
  - Added `M T W T F S S` weekday chips and IST "Not today" indicators on `TrainDetailScreen`.
  - Added a 7-day IST travel-date selector in Station-to-Station search (`SearchScreen`), shifting multi-day `run_days` bitmasks to the selected boarding station's journey day and marking trains that do not operate on the chosen date.
  - Updated empty search results to report the active catalog version and offer a 1-tap **Check for database update** action.
- **Conditional Overlay Gating**:
  - Updated [`RailDb.kt`](app/src/main/java/com/railtrace/app/data/RailDb.kt) so the legacy `2026.12.3` SQL overlay runs only when a `2026.12.2` base asset is present.

---

## [2.1.1] — Onboard Tracking Reliability & Security Hardening

### Added
- **Bundled Offline Timetable Overlay (`2026.12.3`)**:
  - Atomic private-copy SQL overlay (`timetable-overlay-2026.12.3.sql`) adding train **`15126` (Patna–Banaras)**, refreshing **`12791` (Secunderabad–Danapur)**, and migrating renamed station codes (`MUV`/`BSBS → BNRS`, `MGS → DDU`, `ALD → PRYJ`, `ALY → PRRB`) while preserving passing-node geometry.
  - Added regression test script [`tools/test_timetable_overlay.py`](tools/test_timetable_overlay.py) and documentation ([`docs/timetable-overlay.md`](docs/timetable-overlay.md), [`docs/TRACKING_LIMITATIONS.md`](docs/TRACKING_LIMITATIONS.md)).
- **Security & Transport Policy**:
  - Fail-closed HTTPS enforcement (`TransportPolicy.kt`, `usesCleartextTraffic="false"`), SQLite `PRAGMA quick_check(1)` and schema column checks on OTA database packs, and non-downgrading `YYYY.M.seq` version checks.
  - Default-deny exact HTTPS browser CORS allowlist (`cors.mjs`) on both Supabase and Cloudflare Worker backends, plus 12 Node security & CORS tests (`backend/worker/test/`).
  - Expanded Android pure-JVM test suite to **27 tests** (`RideEngineTest`, `RailTraceV2Test`, `TransportPolicyTest`).

### Fixed & Changed
- **Onboard GPS & Cell Accuracy**:
  - `GpsMonitor` listens strictly to `GPS_PROVIDER`; `TrackingController` validates monotonic `elapsedRealtimeNanos` age (≤45s) and rejects mock/invalid readings in release builds.
  - `CellMonitor` calls API 29+ `requestCellInfoUpdate()`; `CellReader` filters stale scans (>45s) and fixes the 36-bit 5G NR NCI bitmask (`0xFFFFFFFFFL`).
  - `RideEngine` bounds polyline snapping to feasible progress, never confirms arrival from timetable interpolation alone (requires accurate GPS proximity or manual anchor), separates `measuredKm` from timetable `progressKm`, and clears stale speed on manual anchor.
  - Explicit UI status labeling (`TIMETABLE ONLY`, `ESTIMATED`, `SIGNAL STALE`, `GPS FIX`), halting the wireframe train schematic when speed is unknown or `< 2 km/h`, and filtering untimed passing nodes (`!stop.hasTime`) out of passenger stop lists & boarding pickers.
- **Credentials & Release Signing**:
  - Removed hardcoded default publishable Supabase key (`defaultSupabaseAnonKey = ""`; supply via Gradle property or `RAILTRACE_SUPABASE_ANON_KEY` secret).
  - Survey sharing consent is bound strictly to the configured default endpoint; survey coordinates are rounded (~110m) on client and server.
  - Pinned GitHub Actions to verified upstream commit SHAs and prevented `assembleRelease` / `release.yml` from silently signing production releases with an ephemeral debug keystore.

---

## [2.1.0] — 2026-12-25

Complete visual identity reset into an original **Monochrome Black & White 2D Architectural Vector** design language, built directly around RailTrace's 100% offline 2D vector map.

### Changed
- **Original Monochrome Design System (`DESIGN.md`)**:
  - Removed all derivative third-party styling, brand marks, blue gradient bands, and cartoon colors.
  - Made **Obsidian Monochrome** (`#090B0E` canvas, `#111419` flat `1dp` hairline cards, `#F5F6F8` crisp white ink) the default theme, alongside **White Monochrome** (`#F7F7F5` daylight drafting paper), **True OLED** (`#000000`), and **System**.
  - Updated splash screen (`colors.xml`) and adaptive launcher icon (`ic_launcher_foreground.xml`) to the original monochrome converging-rails mark.
- **100% 2D Offline Vector Cartography Base**:
  - Replaced the 3D sphere globe on Home and Live Ride with pure 2D offline vector maps (`IndiaVectorNetworkMap.kt` on Home; upgraded `OfflineRouteMapCanvas.kt` with India coastline backdrop, dynamic `km` scale bar, North needle, and dual-ring radar crosshair reticle).
  - Simplified Live Ride view switcher to 2 focused tabs: **`Timeline`** | **`2D Vector Map`**.
- **Refined Black & White Vector Animations**:
  - Replaced the colored cartoon train banner with **`MonochromeTrainSchematic.kt`**: a 60fps pure black-and-white CAD wireframe locomotive + coaches with rotating spoked wheels, diamond pantograph, overhead catenary masts, forward radar waves, and a scrolling millimeter distance ruler synced smoothly to live GPS speed (`km/h`).
  - Replaced all 4 Lottie JSONs (`app/src/main/res/raw/anim_*.json`) with pure monochrome vector stroke animations using smooth Bezier easing and full reduced-motion fallbacks.

---

## [2.0.0] — 2026-12-25

- Added Station-to-Station offline discovery (`From → To`), category filters, Favorites & Recent Searches (`UserDb` schema v2), Train Route Detail with 1-tap Nearest Station (GPS), Live Ride Timeline & Offline 2D Vector Map, Station Wake-Up Alarms (`WakeUpAlarmEvaluator`), GPS speed smoothing, Ride History crossing log, upgraded foreground notification with deep-link & quick actions, and optional **Supabase** backend (`backend/supabase/` with strict RLS & `railtrace-api` Edge Function).

---

## [1.0.0] — Initial Offline Release

- Core pure-Kotlin offline tracking engine (`RideEngine.kt`) with GPS polyline snapping, 1.67M cell-tower matching, rolling median delay estimation, bundled `rail.db`, and foreground service.
