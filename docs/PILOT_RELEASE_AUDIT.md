# RailTrace Community GPS pilot audit

26 December 2026 · Pilot v2.3.0 · Android 8.0+

## Completed

- The India map draws individual scheduled passenger trains where the catalog has usable geometry. Train-number and ticket-text search can open a dated journey, fly to the route, and follow it in a 360° view. The train models are original and their Blender files are in the repository.
- The bundled `2026.12.4` offline catalog contains 9,285 scheduled passenger trains and includes the verified station alias and timetable corrections for 15126 and 12791.
- The isolated Free pilot backend accepts opt-in progress reports from invited riders. The private viewer feed exposes a train position when three fresh, matching rider readings agree. The simulator exercise for 15126 showed that a fourth device could follow the train with its location off and that the Live position disappeared after one rider stopped sharing.
- The real 15126 journey on 30 December is enrolled with three unused rider invites and one private viewer pass. The aggregate monitor returned zero contributing phones before the pilot. Access is limited to the configured journey window.
- The signed pilot APK has its own Android package, `com.railtrace.app.pilot`. It can be installed alongside the standard RailTrace app.

## Bugs found and fixed

| Finding | Fix |
| --- | --- |
| Opening the viewer feed before the pilot window displayed a message implying the code was invalid or expired. | The message now asks the viewer to check the code and the pilot hours. |
| Rider enrollment errors could imply the journey was wrong when the window had yet to open. | The error now points to the invite, journey date and pilot hours. |
| The departure card tested the selected date again in a branch where it was already known. | Removed the redundant condition. |
| The original test APK used the Android debug signer and shared the standard app's package. | The distributed APK uses a dedicated pilot signer and package. |
| A pilot build configured with the Supabase project root omitted the private viewer controls. | Pilot builds now require a full RPC endpoint and a publishable key. |
| At India zoom, the globe could paint over the top toolbar and obscure viewer access. | The map layers now clip at the viewport boundary. |

## Verification

- Android JVM tests, Android lint and the signed release build.
- Twelve Worker and Edge security regression checks, five timetable importer tests, and the bundled catalog verification.
- Community GPS migrations and SQL regression checks in a disposable Postgres instance. The checks cover three-rider agreement, stale data, revocation, retention, source conflict, and access to raw samples.
- APK signature, Android package, install and launch on an emulator. Simulator checks establish the data flow. The real ride establishes reception, timing and behavior on physical devices.

## Still open

| Area | What remains |
| --- | --- |
| Real pilot | Record contributing phone count, time to first Live update, motion on the home viewer, signal gaps and battery use. Try the opt-out and fallback on real phones. |
| India coverage | Measure usable geometry and rendering performance across the active fleet. Missing geometry or stale feeds can leave an estimate or an unavailable position. The catalog count measures scheduled services. |
| Official status | Confirm authorized railway feed access and terms. Community GPS can infer stopped motion. Verified holding and confirmed railway events need operator data. |
| Ticket lookup | Train-number and ticket-text search are available. A standalone PNR lookup needs a separately authorized provider. |
| Data distribution | Keep timetable and geometry provenance with the build. Confirm redistribution terms before broad production distribution. |
| Worldwide rollout | Add country and operator data, IDs, time zones, authorized feeds and per-country tests. The current catalog covers Indian Railways. |
| Public scale | Measure free-tier usage, device performance and feed capacity. The pilot call limit is 12,000 per UTC month. |

[Pilot setup and field checks](COMMUNITY_GPS_PILOT.md) · [Map and data sources](LIVE_RAIL_MAP.md)
