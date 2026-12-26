# Live rail map and Community GPS

The Map tab opens the interactive Earth. India shows a separate marker for each active passenger journey with usable geometry. Search by train number and origin date or paste ticket text to confirm the dated journey. The selected train opens through the route overview into a 360° miniature view. The existing Home, Search, History and onboard GPS screens are available in the bottom navigation.

## Interpreting the map

- **Estimated** comes from the offline timetable and route geometry. Dashed or outlined markers and the source label identify an estimate. Scheduled route lines are approximate.
- **Live · Passenger GPS** appears after fresh readings from at least three independently enrolled rider devices on the same trip agree. The pilot invitations are how the operator establishes independent devices.
- **Live · Railway** requires a fresh position from a source that permits redistribution. The operator can write normalized updates to the private railway position table. NTES access and republication rights need to be confirmed separately.
- **Station stop** and **Holding** use different icons. The community feed can establish that a train stopped. A confirmed railway event establishes a hold. A timetable stop is labeled **Estimated stop**.
- Missing route geometry, an ambiguous trip or expired live data can leave the current position unavailable. Schedules can miss cancellations, diversions and holiday changes. The 3D scene illustrates the train type and motion. Its platform, scenery and coach count are illustrative.

## No-cost development and pilot

The globe uses public-domain Natural Earth 1:110m land v5.1.2. The [original Blender files](../design) export to GLB with `blender -b -t 4 -P tools/build_train_models.py`. The app bundles the map and models and renders them locally using Filament. Rail schedules and station geometry follow the source inventory in [Timetable data](timetable-overlay.md). An importer license covers its code. Obtain permission for the timetable and route dataset before public redistribution.

Community GPS is off by default. Use a separate Free Supabase test project or local Postgres and Edge Functions. Apply `002_community_gps.sql` with the database role that owns the migration. Enable Supabase Cron before applying it so the minute cleanup is registered, or register `select public.community_maintain()` every minute afterward. Keep the service role on the server.

1. In the private `community_private.journeys` table, enroll a dated trip such as `IN:IR:15126:2026-12-26` and set its catalog version, distance and test window. Match the exact catalog installed by the pilot devices.
2. Insert one row in `community_private.invites` for each independently enrolled volunteer device on the trip. Provide each device its own code through the pilot operator.
3. Enable the database config and set `ENABLE_COMMUNITY_GPS=true` on the Edge Function. Compile with `-Prailtrace.communityUrl=...` and, if required by the gateway, `-Prailtrace.communityKey=...`. The Android key must be the pilot project's public key. The app grants consent on the active onboard ride and discards pending samples when sharing stops.
4. Verify remote tracking on a separate viewing phone. Stop sharing on one of three reporting devices and verify the marker falls back after the next poll or the freshness limit. Test a mismatched trip, concurrent trains, station stop, stale signals, lost network and resumed updates. Use approved fixtures to exercise Holding and corrections if the pilot feed has no such live event.
5. Keep the project on its free plan. The default server budget is 100,000 accepted map or reporting calls per UTC month. The provider's invocation count can include rejected requests, so check total usage and egress in the dashboard too. The app backs off at the cutoff. Turning off the database config removes the remote feed while leaving local estimates and onboard tracking available.

Private samples hold an invite, time, rounded distance along the route and accuracy. Cleanup runs every minute and removes samples older than four minutes. Opt-out immediately clears the local batch, and a successful server revoke removes that invite's samples. During a network outage, remaining samples age out. Responses contain a combined train position, source, time and expiry without rider IDs, ticket text, PNR or phone coordinates.

## Verification and release

Run Android unit tests, lint and builds alongside the current database and importer tests.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease
python3 -B tools/test_timetable_overlay.py
python3 -B tools/test_import_railpull.py
```

Run [Community GPS database tests](../backend/supabase/tests/community_gps.sql) after the migration in a disposable database. They cover quorum, fresh updates, mismatched catalog, revocation, retention, source conflicts and the budget cap.

Public launch requires a real ride and separate viewing phone, timetable distribution permission, valid signing and install/upgrade verification, device performance measurements and a no-cost capacity check. The Android build works with the offline catalog while these checks are pending. Additional countries will supply an operator, timezone, dated trips and authorized data for the same journey and position contracts.
