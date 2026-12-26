# Offline timetable provenance & corrections — 2026.12.4

Starting in RailTrace **v2.2.0** (`db_version = 2026.12.4`), `app/src/main/assets/db/rail.db` folds all verified `2026.12.3` route and station-alias corrections directly into a full rebuild of **9,285 active passenger trains** and **9,621 stations**:

* **Schedules & running days (`trains.run_days`)**: Compiled from public Indian Railways NTES schedules via the MIT-licensed [`railpull`](https://github.com/shwetankg07/railpull) / [`RailRaag`](https://github.com/shwetankg07/RailRaag) pipeline via [`tools/import_railpull.py`](../tools/import_railpull.py) and [`tools/build_db.py`](../tools/build_db.py). Non-passenger parcel (`PEXP`) trains are excluded.
* **Station coordinates & corridor geometry**: Geocoded stations combine [DataMeet Railways](https://github.com/datameet/railways) (CC0 / CC-BY-SA) with OpenStreetMap railway station nodes (© OpenStreetMap contributors, [ODbL](https://www.openstreetmap.org/copyright)). Untimed passing-station geometry along known rail corridors is retained for smooth 2D polylines and GPS snapping without appearing as passenger boarding calls.
* **Legacy overlay compatibility**: [`RailDb.kt`](../app/src/main/java/com/railtrace/app/data/RailDb.kt) gates the legacy `2026.12.3` SQL overlay so it runs only if a `2026.12.2` base asset is present; `2026.12.4+` assets and OTA packs require no on-device SQL patching.

## Folded 2026.12.3 corrections (preserved & regression-tested)

The original bundled DataMeet Railways-derived database contained old station codes and omitted train `15126`. Those corrections remain verified by [`tools/test_timetable_overlay.py`](../tools/test_timetable_overlay.py):

The catalog is a **scheduled timetable snapshot, checked 25 December 2026**, not a live-running status data feed. Always check official NTES for the actual timetable, platform and current delays.

## Public factual references

* Train 15126's scheduled calls, relative times and approximate distances (all 11 current calls, PNBE 16:40 to BNRS 22:25) were cross-checked against [eRail](https://erail.in/train-enquiry/15126/PNBE/BNRS?view_mode=m) and [ConfirmTkt](https://www.confirmtkt.com/train-schedule/15126). Only identified, geocoded passing nodes were retained and their times are null, not presented as station calls. Some kilometre figures differ by a few kilometres across public sources; the selected 233 km total is an approximate distance basis, not survey-grade track mileage.
* Train 12791's 29 scheduled calls and times were cross-checked against [India Rail Info](https://indiarailinfo.com/train/pdf/secunderabad-danapur-sf-express-12791/7643/25/334) and [ConfirmTkt](https://www.confirmtkt.com/train-schedule/12791). Scheduled origin departure 09:25, BSB 13:35 on day two, DNR 18:15 on day two. Existing physical passing-node route geometry is retained, and its distances are rescaled between the corroborated stop mileages. Old approximate pass times are removed. This avoids misleading departures, false boarding options and contradictory timetable estimates. The source sites differ slightly in distance figures, so distance remains approximate.
* Former Manduadih station is now Banaras ([Parliament answer](https://sansad.in/getFile/loksabhaquestions/annex/1711/AU5474.pdf?source=pqals#page=2)); the current BNRS code (formerly BSBS) was reported by [Times of India](https://timesofindia.indiatimes.com/city/varanasi/banaras-rly-stations-new-code-is-bnrs/amp_articleshow/125493746.cms). DDU (formerly MGS) and Prayagraj's PRYJ/PRRB station codes are corroborated by current train timetables above. These corrections rename existing station identities, not fabricated coordinates.
* Coordinates and existing passing-node geometry are reused from the bundled [DataMeet Railways](https://github.com/datameet/railways) dataset and OpenStreetMap (ODbL).

No claim is made that all existing station coordinates or route geometry are precise or current. No live traffic position can be obtained by requesting a train number alone without an authorized live data feed: GPS/cell observations track the rider on the chosen train, while the timetable can only support clearly labelled estimation.

A refreshed trusted OTA database must advertise a version newer than `2026.12.4` and be verified before selection, so stale packs cannot override these corrections.
