# RailTrace

**Offline train tracking for Indian Railways, built for Android.**

RailTrace follows your train using the phone's cell-tower observations and GPS, matched against a
complete all-India timetable and cell-tower map bundled inside the APK. It works with no internet
and no account. An optional free Cloudflare Worker backend adds opt-in crowdsourced tower surveys
and over-the-air database updates.

| | |
| --- | --- |
| Package | `com.railtrace.app` |
| Version | `1.0.0` (versionCode 1) |
| Minimum Android | 8.0 (API 26), target/compile API 36 |
| Bundled database | `2026.12.2` — 5,208 trains, 8,990 stations, 417,080 scheduled stops, 1,679,298 mapped cell towers (93.3 MB, ~32.5 MB compressed in the APK) |
| Release APK | `app/build/outputs/apk/release/app-release.apk` — 33,869,428 bytes (~32.3 MiB), SHA-256 `6892fbb17fee91a3e606312f228172d514be7c745b682141e04fd9251ba6b9b0` |
| Debug APK | `app/build/outputs/apk/debug/app-debug.apk` — ~74 MB |

The release APK is currently signed with the local debug key (see [Signing](#signing)) so it can be
sideloaded right away. It is fine for a personal build; create your own keystore before treating it
as a long-lived release.

---

## What it does

- **Search** 5,208 trains by number or name; open a train to see its route, timings and boarding
  stops, then start tracking from the station you are on.
- **Live ride** screen with delay estimate, next stop and delay-adjusted ETA, line progress,
  source (GPS fix / cell towers / manual anchor) and confidence, upcoming stops, and a one-tap
  "Reached &lt;station&gt;" correction.
- **Ongoing notification** while tracking (with an "End ride" action) so tracking survives
  leaving the app. The screen may be off; tracking keeps running in a foreground service.
- **History** of past rides with marks recorded at each station crossing.
- **Optional backend** (Settings → Backend URL):
  - crowdsourced cell-tower sample upload (off by default; nothing is uploaded unless you turn it on
    and set a backend URL), and
  - database pack updates ("Check for database update" downloads a new `rail.db`, verifies its
    SHA-256 and installs it while keeping the bundled database as fallback).
- **Diagnostics** screen with engine state, DB metadata, survey queue and build id.

### Install

1. Download `app-release.apk` from [Releases](https://github.com/Srimi1/Train-gps/releases/latest), or
   copy the locally built `app/build/outputs/apk/release/app-release.apk` to the phone (or use
   `adb install -r ...`).
2. Allow installing unknown apps for the file manager/browser if prompted.
3. On first tracking, grant location (Precise/Fine; required) and notifications (Android 13+).
4. Search a train → choose your boarding station → **Start tracking**.

The app is English-only. It is designed for a phone that stays with you on the train; a phone in
battery saver that aggressively kills background apps may interrupt tracking.

---

## How tracking works

The engine is pure Kotlin (`app/src/main/java/com/railtrace/app/engine/RideEngine.kt`) and is
unit-tested on the JVM (`RideEngineTest`, 13 tests).

- **Schedules** are anchored at local midnight and shifted by the smoothed delay. The delay is the
  median of the last up to 5 station-crossing offsets (from a rolling window of up to 9 samples).
  Offsets below −90 min or above +1440 min are ignored.
- **GPS fixes** (accuracy ≤ 300 m, within 15 km of the route polyline) are snapped to the nearest
  segment of the stop-coordinate polyline. Teleports ahead are rejected using an 80 km/h speed
  gate. Crossing a stop within 2 km adds a delay sample; progress is shown directly from GPS while
  fresh for 75 s, and interpolated from the delay-shifted timetable afterwards.
- **Cell observations** (`CellInfo` via `TelephonyManager`: GSM/UMTS/LTE/NR cell identity, MNC,
  LAC/TAC, CI/ECI/NCI) are looked up in `cell_towers`. Candidate stations ahead of the last
  confirmed stop are scored by tower distance, sequence plausibility and schedule-time agreement:
  `(0.55·sDist + 0.25·sSeq + 0.20·sTime) × sKey`, where only towers mapped within 3 km of a
  station exist. The registered cell gets weight 1.0 and neighbors 0.75. A candidate is accepted
  at score ≥ 0.42; cell-derived state stays "fresh" for 300 s. Works without GPS, but cell-only
  fixes are inference and need a tower that exists in the database.
- **Manual anchors** ("Reached &lt;station&gt;") add a delay sample and reset the floor. If the very
  first sample is more than 90 min early, the schedule anchor is re-based to the phone clock.
  Manual state stays fresh for 600 s.
- **Statuses**: `SEARCHING` (no fix yet), `TRACKING` (fresh fix), `STALE` (fix too old),
  `ARRIVED` (end of route reached).

Useful implementation notes:

- No Room/KSP/WorkManager/Play Services. The bundled read-only DB is opened with
  `SQLiteDatabase.openDatabase` after extracting the asset; user data (rides, marks, survey queue)
  lives in a small `user.db` via `SQLiteOpenHelper`.
- Never requests `READ_PHONE_STATE`; cell info is gated by location permission.
- Release builds are minified/shrunk with R8. Debug builds allow cleartext HTTP so you can point
  them at a local Worker on `http://10.0.2.2:8787`; release builds are HTTPS-only.

---

## Build

Requirements:

- JDK 17 (the project was built with Homebrew `openjdk@17`; newer JDKs may fail with this AGP
  version).
- Android SDK with platform 36 and a recent build-tools; `local.properties` points at the SDK
  (`sdk.dir=...`).
- The Gradle wrapper downloads Gradle 8.14.3 and dependencies (AGP 8.13.2, Kotlin 2.3.21, Compose
  BOM 2026.01.01).

From this `railtrace/` directory:

```bash
# Unit tests (pure JVM, no device needed)
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew --no-daemon :app:testDebugUnitTest

# Debug APK (cleartext allowed; use for local backend development)
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew --no-daemon :app:assembleDebug
# -> app/build/outputs/apk/debug/app-debug.apk

# Release APK (minified, shrunk)
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew --no-daemon :app:assembleRelease
# -> app/build/outputs/apk/release/app-release.apk
```

Bake in your deployed Worker URL at build time (optional; can also be entered in Settings):

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew --no-daemon :app:assembleRelease \
  -Prailtrace.backendUrl=https://railtrace-backend.<your-subdomain>.workers.dev
```

### Signing

`app/build.gradle.kts` looks for `keystore.properties` in the project root. If present, it signs
release builds with that keystore; otherwise it falls back to the debug keystore. Do **not** commit
the keystore or `keystore.properties` (already in `.gitignore`).

```properties
storeFile=/absolute/path/to/railtrace-release.jks
storePassword=…
keyAlias=railtrace
keyPassword=…
```

---

## Backend (optional)

The backend is a dependency-free Cloudflare Worker with a D1 (SQLite) database. It fits the free
plan comfortably for personal use and needs no credit card. Full API details, local development
and privacy notes are in [`backend/worker/README.md`](backend/worker/README.md).

Quick deploy:

```bash
cd backend/worker
npx wrangler login
npx wrangler d1 create railtrace
# paste the printed database_id into wrangler.toml (replace REPLACE_WITH_YOUR_D1_DATABASE_ID)
npx wrangler d1 execute railtrace --remote --file=schema.sql
openssl rand -hex 24               # copy as the admin token
npx wrangler secret put ADMIN_TOKEN
npx wrangler deploy
# verify:
curl https://railtrace-backend.<your-subdomain>.workers.dev/health
```

Then in the app: **Settings → Backend (optional)** → paste the Worker URL → **Save** →
**Test connection**.

Endpoints served by the Worker:

| Method & path | Auth | Purpose |
| --- | --- | --- |
| `GET /health` | none | liveness / version |
| `POST /v1/samples` | none | upload survey batch (up to 1000 samples, 512 KB; deduped per device/tower/time) |
| `GET /v1/packs/latest` | none | newest published database pack metadata |
| `GET /v1/stats` | none | aggregate counters |
| `GET /v1/admin/samples` | `Bearer ADMIN_TOKEN` | paginated raw sample export for aggregation |
| `POST /v1/packs` | `Bearer ADMIN_TOKEN` | publish/replace a pack (`version,url,sha256,size,notes`) |
| `DELETE /v1/packs/<version>` | `Bearer ADMIN_TOKEN` | unpublish a pack |

The Worker logic passed a 28-case local smoke suite against a D1-compatible `node:sqlite` adapter,
and the Android client's upload + pack update flows were exercised end-to-end against the same
Worker code running locally. A deployed Cloudflare instance is still yours to create.

### Survey → database update loop

1. Turn on **Share cell-tower samples** and set the backend URL. While a ride is active, RailTrace
   queues samples when all of these hold: GPS accuracy ≤ 60 m, the location fix is ≤ 30 s old,
   the tower's MCC is 404 (India), and a tower has not been sampled in the last 20 s (up to 8
   towers per scan). Uploads happen while tracking (at least 40 queued, at most once a minute),
   when a ride ends with surveys on, or via **Upload queued samples now**.
2. Aggregate samples on your computer:

   ```bash
   python3 tools/aggregate_surveys.py \
     --worker https://railtrace-backend.<your-subdomain>.workers.dev \
     --token "$ADMIN_TOKEN" \
     --out data-build/surveys.csv --cache data-build/surveys_raw.jsonl
   ```

   Samples worse than 75 m accuracy are filtered (`--max-acc`); towers are grouped by
   `(radio, mnc, area, cell)`, positioned by median (10% trimmed mean for ≥ 5 samples), and written
   as `radio,mnc,area,cell,lat,lng,samples`. Re-run with `--from-cache` to recompute offline.
3. Rebuild the database with the survey CSV (and bump `DB_VERSION` in `tools/build_db.py`):

   ```bash
   python3 tools/build_db.py \
     --stations /path/to/stations.json --trains /path/to/trains.json \
     --schedules /path/to/schedules.json \
     --towers /path/to/opencellid_cell_towers.csv.gz \
     --towers /path/to/MLS-full-cell-export-final.csv.gz \
     --survey-csv data-build/surveys.csv \
     --out app/src/main/assets/db/rail.db --work-dir data-build
   ```
4. Host the new `rail.db` behind an HTTPS link (a GitHub Release asset works well) and publish it:

   ```bash
   python3 tools/publish_pack.py \
     --db app/src/main/assets/db/rail.db \
     --url https://github.com/<you>/<repo>/releases/download/db-2026.12.3/rail.db \
     --worker https://railtrace-backend.<your-subdomain>.workers.dev \
     --token "$ADMIN_TOKEN" --notes "Towers + surveys 2026-12"
   ```

   `publish_pack.py` reads `db_version` from the SQLite file, computes SHA-256 and size, and
   registers the pack. Alternatively use `--version` / `--dry-run`.
5. In the app, **Settings → Check for database update**. Packs are full replacement databases (the
   app limit is 400 MB); after download the app checks the SHA-256, verifies the SQLite header and
   `meta.db_version`, installs it, and keeps the bundled copy as fallback.

---

## Offline data pipeline

The bundled database (`app/src/main/assets/db/rail.db`, `db_version 2026.12.2`) is built by
`tools/build_db.py` from open data:

| Source | Used for | License |
| --- | --- | --- |
| [DataMeet Railways](https://github.com/datameet/railways) (`stations.json`, `trains.json`, `schedules.json`) | stations, trains, timetables, stop coordinates, distances | CC BY-SA (community dataset) |
| [OpenCelliD](https://opencellid.org) world cell dump (`opencellid_cell_towers.csv.gz`, 2017 archive used) | GSM/UMTS/LTE tower positions mapped to stations | CC BY-SA 4.0 |
| [Mozilla Location Service](https://location.services.mozilla.com) final full cell export (`MLS-full-cell-export-final.csv.gz`) | additional GSM/UMTS/LTE towers in India (CC0) | CC0 |

Build details:

- Only `mcc=404` towers inside the India bounding box (lat 6–38.5, lng 67–98.5) are loaded; rows
  are deduplicated by `(radio, mnc, area, cell)` and the record with more `samples` wins.
  2017 OpenCelliD contributed 1,625,428 India rows (846,681 towers mapped to a station); the MLS
  India subset has 2,974,067 rows and raises the combined mapped-tower count to **1,679,298**.
- A tower is kept only if its nearest station is within 3 km (`--max-station-dist-km`). The bundled
  DB was built with the command in step 3 above (using the 2017 OpenCelliD dump and the MLS India
  subset).
- The 2024 OpenCelliD dump had no India rows, so the 2017 archive was used. Old raw tower data
  ages: some towers may have changed or moved since; crowd surveys are the intended way to improve
  coverage, and the DB can be rebuilt from newer dumps with the same command.
- Radio codes in the DB: `0=GSM, 1=UMTS, 2=LTE, 3=NR`; the tower UI treats them accordingly.
- The DataMeet timetable is a static community snapshot (2016-era). Treat arrival/departure times
  and train numbers as historical data; verify with official Indian Railways sources before
  travelling.
- Derived database attribution: keep the DataMeet/OpenCelliD/MLS credits and share-alike terms when
  redistributing the DB. `meta.sources` records the sources inside the file.

---

## Publishing to GitHub

Published at **[Srimi1/Train-gps](https://github.com/Srimi1/Train-gps)** with release
[v1.0.0](https://github.com/Srimi1/Train-gps/releases/tag/v1.0.0). `.gitignore` excludes build
outputs, `local.properties`, `data-build/` scratch and signing material.

To cut a later app release:

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew --no-daemon :app:assembleRelease
git add -A && git commit -m "Describe the change"
git push origin main

gh release create v1.0.1 app/build/outputs/apk/release/app-release.apk \
  --title "RailTrace 1.0.1" \
  --notes "Offline all-India train tracker. Release APK. Bundled DB 2026.12.2."
```

If you configure a release keystore first, rebuild `:app:assembleRelease` before uploading so the
APK is signed with your key (never commit the keystore or `keystore.properties`). For a brand-new
remote with the same layout, run `git init -b main && git add . && git commit -m "RailTrace 1.0.0"`
then `gh repo create <your-user>/Train-gps --public --source=. --remote=origin --push`.

Later database packs can be attached to their own releases (for example `db-2026.12.3`) and
registered with `publish_pack.py`:

```bash
gh release create db-2026.12.3 app/src/main/assets/db/rail.db \
  --title "RailTrace database 2026.12.3" --notes "Updated towers / surveys"
# then use the printed asset URL with tools/publish_pack.py (see above)
```

---

## License

- Source code: Apache License 2.0 — see [`LICENSE`](LICENSE).
- Bundled data keeps its upstream licenses: DataMeet Railways CC BY-SA, OpenCelliD CC BY-SA 4.0,
  and Mozilla Location Service CC0 (details under [Offline data pipeline](#offline-data-pipeline)).

---

## Privacy

- No accounts, ads, analytics or crash reporting.
- Tracking itself needs no network. GPS coordinates, cell observations and ride history stay on
  the phone unless **Share cell-tower samples** is on **and** a backend URL is configured.
- Uploaded survey samples contain: random device UUID (generated on first launch, stored in app
  preferences), app version, cell identity `(radio, mnc, area, cell)`, GPS lat/lng, GPS accuracy
  and timestamp. The Worker does not store IP addresses; Cloudflare processes the request to serve
  it. See `backend/worker/README.md` for server-side details.
- Release builds only talk HTTPS. Debug builds allow cleartext for local development.

---

## Limitations

- RailTrace reports **estimates from a timetable plus observed station crossings**, not official
  live running status. It is not a safety or operational system.
- GPS is the primary and most accurate source when available; cell matching is an offline fallback
  / complement and needs the observed tower to be in the bundled map within 3 km of a station.
- The bundled timetable is old community data; some trains/stops/timings may have changed.
- Cell-only tracking is naturally weaker than GPS, and no background service is immune to
  aggressive OEM battery killers. Keep the ongoing notification alive while travelling.
- Only English is included. iOS is not supported (iOS does not expose cell identities to
  third-party apps).

---

## Project layout

```
railtrace/
├── app/
│   ├── build.gradle.kts            compileSdk 36, Compose, signing, backendUrl property
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── assets/db/rail.db       bundled SQLite database (93.3 MB)
│       └── java/com/railtrace/app/
│           ├── data/               RailDb, RailRepository, Settings, UserDb
│           ├── engine/             RideEngine (pure Kotlin), EngineModels
│           ├── telephony/          CellReader, CellMonitor, GpsMonitor
│           ├── sync/               BackendClient, SurveyUploader, PackUpdater
│           ├── tracking/           TrackingController, TrainTrackingService, RideText
│           └── ui/                 Compose screens, theme, components, AppViewModel
├── backend/worker/                 Cloudflare Worker + D1 schema + README
├── tools/
│   ├── build_db.py                 timetable + cell data -> rail.db
│   ├── aggregate_surveys.py        admin export -> per-tower survey CSV
│   └── publish_pack.py             register a rail.db pack with the Worker
└── gradle wrapper files
```

Tests live in `app/src/test/java/com/railtrace/app/engine/RideEngineTest.kt` (13 JVM tests).
