# Contributing to RailTrace

Thank you for your interest in improving **RailTrace**! Every contribution — whether bug reports, timetable tooling, tracking-engine accuracy improvements, or Compose UI refinements — is welcome.

---

## Non-Negotiable Principles

Before opening a pull request, please verify your changes uphold RailTrace's core guarantees:

1. **100% Offline-First Core**: Searching trains, starting rides, GPS + cell-tower tracking, ETA computation, wake-up alarms, 2D maps, and the 360° globe **must work with zero internet connection**.
2. **Zero Mandatory Login, Zero Ads, Zero Analytics**: Never add third-party ad SDKs, crash trackers, telemetry SDKs, or login walls.
3. **Strict Privacy**:
   - **Never** request `READ_PHONE_STATE` or collect IMEI/IMSI/phone numbers.
   - Cell-tower survey uploads must remain **opt-in (OFF by default)**.
   - **Never** commit `service_role` keys, `ADMIN_TOKEN`, `keystore.properties`, or `.jks` signing files.
4. **Native Android Performance**: Keep the APK lean — prefer pure Kotlin, Android SDK primitives, and Jetpack Compose `Canvas` over WebViews or bloated dependencies.
5. **Respect Reduced Motion**: Any new animation must gracefully fall back when `ANIMATOR_DURATION_SCALE == 0`.

---

## Development Setup

### Prerequisites
- **JDK 17+**
- **Android SDK** with platform **API 36** (`compileSdk = 36`, `minSdk = 26`)
- Android Studio Ladybug+ (or Gradle CLI)

### Clone & Build

```bash
git clone https://github.com/Srimi1/Train-gps.git
cd Train-gps

# Run all 19 pure-JVM unit tests
./gradlew --no-daemon :app:testDebugUnitTest

# Run Android Lint (must have 0 errors)
./gradlew --no-daemon :app:lintDebug

# Build Debug APK
./gradlew --no-daemon :app:assembleDebug

# Build R8-minified Release APK
./gradlew --no-daemon :app:assembleRelease
```

---

## Codebase Map

| Path | Responsibility |
| --- | --- |
| `app/src/main/java/com/railtrace/app/engine/` | Pure-Kotlin tracking math (`RideEngine`, `EngineModels`, `WakeUpAlarmEvaluator`) — keep zero Android framework imports here so JVM unit tests stay instant |
| `app/src/main/java/com/railtrace/app/telephony/` | `GpsMonitor`, `CellMonitor`, `CellReader` (GSM/UMTS/LTE/NR without `READ_PHONE_STATE`) |
| `app/src/main/java/com/railtrace/app/data/` | `RailDb` (read-only timetable + towers), `RailRepository`, `UserDb` (local rides/favorites/queue), `Settings` |
| `app/src/main/java/com/railtrace/app/tracking/` | `TrackingController`, `TrainTrackingService`, foreground notifications & alarm triggers |
| `app/src/main/java/com/railtrace/app/sync/` | Optional lean `HttpURLConnection` Supabase client (`BackendClient`, `SurveyUploader`, `PackUpdater`) |
| `app/src/main/java/com/railtrace/app/ui/` | Modular Compose UI matching [`DESIGN.md`](DESIGN.md) (`theme/`, `navigation/`, `components/`, `screens/`) |
| `backend/supabase/` | Reproducible Postgres migrations, RLS policies, and `railtrace-api` Deno Edge Function |

---

## Pull Request Checklist

- [ ] Branch created off `main` with a clear descriptive name (e.g., `fix/cell-tower-nr-guard` or `feat/coach-position-view`).
- [ ] `./gradlew --no-daemon :app:testDebugUnitTest` passes with 0 failures.
- [ ] `./gradlew --no-daemon :app:lintDebug` passes with 0 errors.
- [ ] `:app:compileDebugKotlin` and `:app:compileReleaseKotlin` build with 0 warnings.
- [ ] UI changes follow [`DESIGN.md`](DESIGN.md) (MySkap Paper, Midnight Navy, and AMOLED contrast verified; `tnum` tabular numerals on numeric telemetry).
- [ ] No secrets, keystores, or `READ_PHONE_STATE` permissions introduced.
