# RailTrace backend (Cloudflare Worker + D1 — Legacy)

> **Legacy note:** RailTrace v2.0.0 uses the Supabase backend in [`backend/supabase/`](../supabase/README.md) by default. This Cloudflare Worker + D1 implementation is preserved untouched for self-hosters who prefer Cloudflare Workers.

Optional free backend for RailTrace. The app is fully usable without it; the backend adds:

- **Opt-in survey uploads** — while tracking with "Share cell-tower samples" switched on, the app
  uploads `(cell tower ID, GPS position, accuracy, timestamp)` batches so tower → station mappings
  can be improved for everyone.
- **Database pack updates** — the app can download a newer `rail.db` ("Check for database update" in
  Settings), verify its SHA-256 and install it. The bundled database stays as a fallback.
- **Aggregate stats** — public counters.

Everything fits comfortably in Cloudflare's free plan for personal use (no credit card required).
As of 2025–2026 the free plan includes 100,000 Worker requests/day and, for D1, 5 GB storage,
5 million rows read/day and 100,000 rows written/day. One uploaded sample writes one row, so a
handful of riders uploading a few hundred samples per trip stays far below the limits.

## Files

| File | Purpose |
| --- | --- |
| `wrangler.toml` | Worker config + D1 binding (`DB`). Paste your `database_id` here. |
| `schema.sql` | D1 tables: `samples`, `devices`, `packs`. |
| `src/index.js` | Worker code (plain JS module, no dependencies, no build step). |

## Deploy (5 minutes)

You need Node.js 18+ and a free Cloudflare account.

```bash
cd backend/worker

# 1. Log in (opens a browser; or set CLOUDFLARE_API_TOKEN for headless use)
npx wrangler login

# 2. Create the D1 database and copy the printed database_id into wrangler.toml
npx wrangler d1 create railtrace
#   → edit wrangler.toml:  database_id = "<the uuid wrangler printed>"

# 3. Create the tables in the remote database
npx wrangler d1 execute railtrace --remote --file=schema.sql

# 4. Set the admin token (protects export + pack publishing). Save the value somewhere safe.
openssl rand -hex 24            # generate a token, then:
npx wrangler secret put ADMIN_TOKEN

# 5. Deploy
npx wrangler deploy
```

`wrangler deploy` prints your Worker URL, e.g. `https://railtrace-backend.<your-subdomain>.workers.dev`.

Check it:

```bash
curl https://railtrace-backend.<your-subdomain>.workers.dev/health
# {"ok":true,"service":"railtrace-backend","version":"1.0.0","time":"..."}
```

Then in the app: **Settings → Backend (optional)** → paste the Worker URL → **Save** → **Test connection**.
To bake the URL into a build instead, pass `-Prailtrace.backendUrl=https://...` to Gradle (see the root README).

### Local development (no Cloudflare account)

```bash
npx wrangler d1 execute railtrace --local --file=schema.sql
npx wrangler dev            # serves on http://127.0.0.1:8787 with a local D1 database
```

## API

All responses are JSON. Errors use `{ "error": "code" }` with a matching HTTP status.

### `GET /health`

```json
{ "ok": true, "service": "railtrace-backend", "version": "1.0.0", "time": "2026-12-25T08:00:00.000Z" }
```

### `POST /v1/samples`

Request body (at most 512 KB and 1000 samples per request):

```json
{
  "device_id": "3f2c1a9b7e4d4c8fa1b2c3d4e5f60718",
  "app_version": "1.0.0",
  "samples": [
    [2, 45, 4001, 100345, 19.076012, 72.877601, 8.5, 1798100000000]
  ]
}
```

Each sample is `[radio, mnc, area, cell, lat, lng, accuracyMeters, timestampMs]`:

| Field | Meaning | Accepted range |
| --- | --- | --- |
| `radio` | 0 = GSM, 1 = UMTS, 2 = LTE, 3 = NR | integer 0–3 |
| `mnc` | Mobile network code | integer 0–999 |
| `area` | LAC (GSM/UMTS) or TAC (LTE/NR) | integer 0–2³²−1 |
| `cell` | CID / CI / NCI | integer 0–2³²−1 |
| `lat`, `lng` | GPS fix of the phone when the tower was seen | lat 6–38.5, lng 67–98.5 (India) |
| `accuracyMeters` | GPS accuracy | number 0–1000 |
| `timestampMs` | Sample time, epoch milliseconds | since 2020, at most 24 h in the future |

Response:

```json
{ "accepted": 1, "duplicates": 0, "rejected": 0 }
```

Invalid samples are rejected individually (`rejected`), and re-sent samples are deduplicated by
`(device_id, radio, mnc, area, cell, ts)` (`duplicates`), so the app can safely retry a batch after
a network failure. A request with a malformed `device_id`, missing `samples` array, or more than
1000 samples is rejected as a whole (400/413). If the `ALLOWED_APP_VERSIONS` var is non-empty, only
those `app_version` values are accepted (403 otherwise).

### `GET /v1/packs/latest`

Returns the newest published database pack, or `404 {"error":"no_pack"}` when none is published.

```json
{
  "version": "2026.12.2",
  "url": "https://github.com/<you>/<repo>/releases/download/db-2026.12.2/rail.db",
  "sha256": "…64 hex chars…",
  "size": 58123456,
  "notes": "MLS 2024 towers merged, survey data 2026-12",
  "created_at": 1798100000000
}
```

The app downloads `url` (absolute, or relative to the backend URL), checks the SHA-256, checks that
the file is a SQLite database whose `meta.db_version` exists, then installs it.

### `GET /v1/stats`

Public aggregate counters: `samples`, `devices`, `towers` (distinct towers seen), last sample time,
`pack_version`.

### `GET /v1/admin/samples?after=<rowid>&limit=<n>` — admin

Header: `Authorization: Bearer <ADMIN_TOKEN>`. Returns raw samples ordered by rowid for aggregation:
`{ "rows": [{ "id", "device_id", "radio", "mnc", "area", "cell", "lat", "lng", "acc", "ts", "app_version" }], "next_after": 123, "count": 1000, "done": false }`.
`limit` defaults to 1000, max 5000. Paginate by passing `next_after` as the next `after` until `done` is true.

### `POST /v1/packs` — admin

Header: `Authorization: Bearer <ADMIN_TOKEN>`.

```json
{ "version": "2026.12.2", "url": "https://…/rail.db", "sha256": "<64 hex>", "size": 58123456, "notes": "optional" }
```

Publishes the pack (or replaces an existing version). `DELETE /v1/packs/<version>` unpublishes it.

If `ADMIN_TOKEN` is not set on the Worker, all admin endpoints return `503 {"error":"admin_disabled"}`.

## Turning survey samples into towers

The app never sends cell data unless the user turns on **Share cell-tower samples** and sets a
backend URL. When there is data, aggregate it into per-tower positions:

```bash
cd <repo root>
python3 tools/aggregate_surveys.py \
  --worker https://railtrace-backend.<your-subdomain>.workers.dev \
  --token "$ADMIN_TOKEN" \
  --out data-build/surveys.csv --cache data-build/surveys_raw.jsonl
```

This pulls `/v1/admin/samples` page by page, filters out samples with GPS accuracy worse than 75 m
(`--max-acc`), groups by `(radio, mnc, area, cell)`, takes a robust position (median, then 10 %
trimmed mean for well-sampled towers) and writes a CSV:

```
radio,mnc,area,cell,lat,lng,samples
```

Merge it into a new `rail.db` with `tools/build_db.py … --survey-csv data-build/surveys.csv`.
Survey towers replace/override global-database towers for the same cell key (they are trusted more
and marked `samples >= 9999`). Re-run `aggregate_surveys.py --from-cache data-build/surveys_raw.jsonl`
to recompute from an earlier download without hitting the network.

## Publishing a database pack

1. Rebuild `app/src/main/assets/db/rail.db` (see root README) and bump `DB_VERSION` in
   `tools/build_db.py` so the new `meta.db_version` is newer than the bundled one.
2. Host `rail.db` behind a direct HTTPS link. A GitHub Release asset works well and is free:
   create a release tagged e.g. `db-2026.12.2`, upload `rail.db`, and use its download URL.
3. Register it with your Worker:

```bash
python3 tools/publish_pack.py \
  --db app/src/main/assets/db/rail.db \
  --url https://github.com/<you>/<repo>/releases/download/db-2026.12.2/rail.db \
  --worker https://railtrace-backend.<your-subdomain>.workers.dev \
  --token "$ADMIN_TOKEN" --notes "MLS 2024 towers + surveys"
```

`publish_pack.py` reads `db_version` (or takes `--version`), computes size and SHA-256, and POSTs to
`/v1/packs`. Verify with `curl <worker>/v1/packs/latest`, then use **Check for database update** in
the app's Settings → it should download, verify and report the new version.

Notes for pack publishers:

- The app's limit for a pack download is 400 MB (`BackendClient.download`), and the Worker validates
  `size` ≤ 400 MB.
- Installing a pack replaces the active database as soon as the download finishes. Keep the schema
  compatible with the app version that will download it (tables/columns the app queries).
- Packs are not delta updates: every pack is a full `rail.db`.

## Privacy

- `device_id` is a random UUID generated on first launch (stored only in app preferences). It is not
  an advertising ID and is not linked to any account.
- Uploaded samples contain cell tower identifiers, GPS-derived lat/lng/accuracy and a timestamp,
  plus the app version. Only samples with a GPS accuracy of 60 m or better, taken within 30 s of a
  location fix while tracking with surveys enabled, are queued.
- Cloudflare sees the source IP of requests as part of serving any HTTP request; the Worker does not
  store IP addresses.
- Nothing is uploaded unless the in-app switch is on and a backend URL is configured.

### Security deployment requirements

Public survey submission is disabled by default in the updated source. Enable `ENABLE_PUBLIC_SURVEY=true` only after enforcing gateway quotas / abuse monitoring and a documented data retention policy. Production deployment of these changes is a separate operator action. App clients should keep survey opt-in off unless a user consents to sharing pseudonymous location data. Database packs require HTTPS, valid YYYY.M.sequence version, exact byte count, SHA-256, and a matching SQLite schema and version. The Android client accepts database updates from its built-in trusted origin only; arbitrary custom backends are supported for connection diagnostics, not survey upload or database installation.
