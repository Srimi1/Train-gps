# Live rail map and Community GPS

Open **Map** and enter a train number. Choose the origin date for a specific run, or paste ticket text and confirm the journey. Only that train appears. Tap stations on **Map**, scroll the ordered route in **Stations**, or rotate the train in **3D view**. The timeline distinguishes scheduled stops from stations passed without a scheduled halt. All times use IST.

## Ticket PDF and destination alert

1. In **Map**, choose **Ticket PDF or text** and **Open ticket PDF**. Select a text-based ticket of up to 5 MiB and 12 pages. The app reads up to 8,000 characters from each page locally. Separate ticket pages can yield distinct journeys. It skips unrecognized pages and combines duplicate journey entries. It keeps no copy of the PDF and sends no ticket text to the pilot. For scans, locked files or unsupported layouts, enter the train number or paste ticket text.
2. Check the train, boarding point, destination and departure date. Tap **Follow** for the train you want. Use Back from the map to switch journeys or clear the imported list. The boarding date may be later than the origin date for overnight trains. If the destination is absent or ambiguous, choose it manually when you start tracking.
3. Once aboard, tap **Track onboard & set alarm**. Check your boarding station and confirm a later scheduled stop with **Set 1 min alert**. Use **Track Onboard (GPS)** and allow precise location and notifications. The onboard ride starts now. Selecting a future ticket does not schedule a future ride.
4. Check the alarm banner. To change the alarm during a ride, open the bell and choose a scheduled stop. Selecting **1 min** turns off the distance trigger. You can also clear the alarm.

The one-time notification uses Android alarm sound and vibration settings. The app checks the delay-adjusted arrival estimate during active tracking, roughly every five seconds. With weak or missing signals the estimate can rely on the timetable. The alert can be early, late or missed if tracking stops, the OS kills the process, notifications are silenced or the train changes route. Keep a backup reminder for important journeys.

## Interpreting the map

- **Estimated** comes from the offline timetable and route geometry. Scheduled route lines are approximate.
- **Live · Passenger GPS** appears after fresh readings from at least three independently enrolled rider devices on the same trip agree. The pilot invitations are how the operator establishes independent devices.
- **Live · Railway** requires a fresh position from a source that permits redistribution. The operator can write normalized updates to the private railway position table. NTES access and republication rights need to be confirmed separately.
- **Station stop** and **Holding** use different icons. The community feed can establish that a train stopped. A confirmed railway event establishes a hold. A timetable stop is labeled **Estimated stop**.
- Missing route geometry, an ambiguous trip or expired live data can leave the current position unavailable. Schedules can miss cancellations, diversions and holiday changes. The 3D scene illustrates the train type and motion. Its platform, scenery and coach count are illustrative.

## Platform information

Tap **Check platform** below the route, or tap a scheduled stop in **Stations**. The app shows the station code, train and timetable time. **Open NTES** opens the [official enquiry page](https://enquiry.indianrail.gov.in/mntes/) with no journey information in the link. Enter the details manually. [CRIS describes NTES](https://cris.org.in/loadpage?page=proNTES) as a source for station displays. Display coverage and web availability can differ.

Automated republication needs a source that grants access. [IRCTC’s TIES policy](https://contents.irctc.co.in/en/TIES_Policy.pdf) lists integration charges. No free authorized assignment feed was verified for this release. The pilot does not scrape passenger services or transmit PNRs.

The pilot shows **Platform unconfirmed** at scheduled stops until an authorized source is connected. Passing stations have no boarding platform. GPS and the illustrated 3D platform cannot identify an assigned platform. Check the station display or announcements before boarding.

The [platform migration](../backend/supabase/migrations/20261226080000_platform_assignments.sql) extends the private pilot read function. Apply it after the GPS migrations and run the [platform tests](../backend/supabase/tests/platform_assignments.sql) in a disposable database. An authorized operator must supply assignments for the correct journey, station and stop sequence. Assignments expire within three minutes. Older feeds without this field continue to work.

## No-cost development and pilot

The [original Blender files](../design) export to GLB with `blender -b -t 4 -P tools/build_train_models.py`. The app bundles the map and models and renders them locally using Filament. Rail schedules and station geometry follow the source inventory in [Timetable data](timetable-overlay.md). An importer license covers its code. Obtain permission for the timetable and route dataset before public redistribution.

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
