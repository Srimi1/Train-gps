# RailTrace Supabase Backend

Production backend for RailTrace v2.0.0 running on **Supabase** (Postgres + Row Level Security + Storage + Deno Edge Functions).

> Note: The legacy Cloudflare Worker implementation remains under `backend/worker/` for reference. RailTrace v2.0.0 uses this Supabase backend by default.

## Architecture
- **Database Schema & RLS (`migrations/001_railtrace_schema.sql`)**:
  - `public.samples`: Opt-in cell-tower + GPS observations validated against India bounding box (`lat 6.0..38.5`, `lng 67.0..98.5`, `radio 0..3`, `acc 0..1000`), deduplicated on `(device_id, radio, mnc, area, cell, ts)`.
  - `public.devices`: Anonymous per-install UUID counters (no PII, no accounts).
  - `public.packs`: Published over-the-air `rail.db` update metadata with SHA-256 verification.
  - **Row Level Security (RLS)** enabled on all tables: raw `samples` and `devices` are completely locked down from public/anon roles; `packs` allows public read of `published = true` rows only.
  - Atomic `SECURITY DEFINER` RPCs (`ingest_survey_samples`, `railtrace_stats`) callable only by `service_role`.
- **Storage Bucket (`db-packs`)**: Public-read bucket (400 MB limit) for hosting OTA `rail.db` packs; admin/service-role write only.
- **Edge Function (`functions/railtrace-api/index.ts`)**:
  - `GET /health`
  - `POST /v1/samples`
  - `GET /v1/packs/latest`
  - `GET /v1/stats`
  - `GET /v1/admin/samples` (`Authorization: Bearer <ADMIN_TOKEN>`)
  - `POST /v1/packs` (`Authorization: Bearer <ADMIN_TOKEN>`)
  - `DELETE /v1/packs/:version` (`Authorization: Bearer <ADMIN_TOKEN>`)

## Deploying to Your Own Supabase Project
```bash
supabase link --project-ref <your-project-ref>
supabase db push --file backend/supabase/migrations/001_railtrace_schema.sql
supabase secrets set ADMIN_TOKEN="$(openssl rand -hex 24)"
supabase functions deploy railtrace-api --no-verify-jwt
```

Then configure the Android build (optional; defaults are pre-baked in `app/build.gradle.kts`):
```bash
./gradlew :app:assembleRelease \
  -Prailtrace.supabaseUrl=https://<your-ref>.supabase.co/functions/v1/railtrace-api \
  -Prailtrace.supabaseAnonKey=<your-publishable-anon-key>
```

### Security deployment requirements

Public survey submission is disabled by default in the updated source. Enable `ENABLE_PUBLIC_SURVEY=true` only after enforcing gateway quotas / abuse monitoring and a documented data retention policy. Production deployment of these changes is a separate operator action. App clients should keep survey opt-in off unless a user consents to sharing pseudonymous location data. Database packs require HTTPS, valid YYYY.M.sequence version, exact byte count, SHA-256, and a matching SQLite schema and version. The Android client accepts database updates from its built-in trusted origin only; arbitrary custom backends are supported for connection diagnostics, not survey upload or database installation.

### Browser-origin policy

Native Android and CLI callers do not require CORS. Browser cross-origin access defaults to deny. To enable approved browser clients, configure `ALLOWED_BROWSER_ORIGINS` as a comma-separated list of exact HTTPS origins (no wildcards or trailing slashes). Existing authentication and request limits still apply.
