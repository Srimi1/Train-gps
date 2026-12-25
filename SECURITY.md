# Security & Privacy Policy

## Supported Versions

| Version | Supported |
| --- | --- |
| `2.0.x` | Yes |
| `< 2.0.0` | No (upgrade to `v2.0.0`) |

---

## Privacy-by-Design Guarantees

RailTrace is architected so your live location never has to leave your phone:

- **100% Local Tracking**: GPS fixes, cell-tower lookups, delay calculations, ride history, favorites, and wake-up alarms run entirely on-device against local SQLite databases (`rail.db` and `user.db`).
- **Minimal Permissions**:
  - `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION`: required by Android to read GPS coordinates and serving cell-tower IDs (`CellInfo`).
  - `POST_NOTIFICATIONS` (Android 13+): ongoing live ride notification and station wake-up alarms.
  - `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_LOCATION`: keeps tracking reliable while the screen is off.
  - **No `READ_PHONE_STATE`**: RailTrace never reads IMEI, IMSI, SIM serial, phone number, or call state.
- **Opt-In Crowdsourced Surveys (OFF by Default)**:
  - Nothing is uploaded unless you explicitly enable **"Share cell-tower samples"** in Settings.
  - Uploaded survey rows contain only a random install UUID, cell-tower radio tuple `(radio, mcc, mnc, area, cell)`, coarse GPS fix within India bounds, accuracy, and timestamp — never your name, train PNR, account, or personal identifiers.
- **Database Integrity**:
  - Over-the-air `rail.db` database updates are verified against an expected **SHA-256 checksum** before atomic file replacement, with automatic fallback to the bundled asset if verification fails.
- **Backend Least Privilege (Supabase RLS)**:
  - All Postgres tables (`samples`, `devices`, `packs`) enforce Row Level Security (RLS).
  - Public/anon clients cannot `SELECT` raw `samples` or `devices` rows directly.
  - Admin endpoints (`GET /v1/admin/samples`, `POST /v1/packs`, `DELETE /v1/packs/:version`) require server-side `ADMIN_TOKEN` verification and are never embedded in the APK.

---

## Reporting a Vulnerability

If you discover a security vulnerability (for example, in OTA pack verification, SQL query handling, permission usage, or the Supabase Edge Function):

1. **Do not** open a public issue with exploit details.
2. Open a **GitHub Security Advisory** under the repository's **Security → Advisories** tab (`https://github.com/Srimi1/Train-gps/security/advisories/new`), or contact the maintainer directly via GitHub (`@Srimi1`).
3. Include affected version/commit, reproduction steps, and potential impact.

We aim to acknowledge reports within **72 hours** and ship fixes promptly.
