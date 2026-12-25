# Changelog

All notable changes to **RailTrace** are documented in this file.
The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/).

---

## [2.1.0] — 2026-12-25

Complete visual identity reset into an original **Monochrome Black & White 2D Architectural Vector** design language, built directly around RailTrace's 100% offline 2D vector map.

### Changed
- **Original Monochrome Design System (`DESIGN.md`)**:
  - Removed all derivative third-party styling, brand marks, blue gradient bands, and cartoon colors.
  - Made **Obsidian Monochrome** (`#090B0E` canvas, `#111419` flat `1dp` hairline cards, `#F5F6F8` crisp white ink) the default theme, alongside **White Monochrome** (`#F7F7F5` daylight drafting paper), **True OLED** (`#000000`), and **System**.
  - Updated splash screen (`colors.xml`) and adaptive launcher icon (`ic_launcher_foreground.xml`) to the original monochrome converging-rails mark.
- **100% 2D Offline Vector Cartography Base**:
  - Replaced the 3D sphere globe on Home and Live Ride with pure 2D offline vector maps:
    - **`IndiaVectorNetworkMap.kt`**: Interactive 2D monochrome India vector map on Home with lat/lng graticule, coastline & ridge contours, Indian Railways trunk corridors, gliding monochrome telemetry pulses, zoom/pan, dynamic `km` scale bar, and tappable junctions.
    - **`OfflineRouteMapCanvas.kt`**: Upgraded the Live Ride `2D Vector Map` with India's 2D vector coastline backdrop, dynamic kilometer scale bar, minimalist North needle, dashed GPS accuracy ring, and a precision dual-ring radar crosshair reticle.
  - Simplified Live Ride view switcher to 2 focused tabs: **`Timeline`** | **`2D Vector Map`**.
- **Refined Black & White Vector Animations**:
  - Replaced the colored cartoon train banner with **`MonochromeTrainSchematic.kt`**: a 60fps pure black-and-white CAD wireframe locomotive + coaches with rotating spoked wheels, diamond pantograph, overhead catenary masts, forward radar waves, and a scrolling millimeter distance ruler synced smoothly to live GPS speed (`km/h`).
  - Replaced all 4 Lottie JSONs (`app/src/main/res/raw/anim_*.json`) with pure monochrome vector stroke animations using smooth Bezier easing and full reduced-motion fallbacks.

---

## [2.0.0] — 2026-12-25

- Added Station-to-Station offline discovery (`From → To`), category filters, Favorites & Recent Searches (`UserDb` schema v2), Train Route Detail with 1-tap Nearest Station (GPS), Live Ride Timeline & Offline 2D Vector Map, Station Wake-Up Alarms (`WakeUpAlarmEvaluator`), GPS speed smoothing, Ride History crossing log, upgraded foreground notification with deep-link & quick actions, and optional **Supabase** backend (`backend/supabase/` with strict RLS & `railtrace-api` Edge Function).
- Expanded pure-JVM test suite to **19 unit tests** with 0 Kotlin warnings and 0 Android Lint errors.

---

## [1.0.0] — Initial Offline Release

- Core pure-Kotlin offline tracking engine (`RideEngine.kt`) with GPS polyline snapping, 1.67M cell-tower matching, rolling median delay estimation, bundled `rail.db`, and foreground service.
