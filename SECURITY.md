# Security & Privacy Policy

## Supported Versions

| Version | Supported |
| --- | --- |
| `2.0.x` | Yes |
| `< 2.0.0` | No (upgrade to `v2.0.0`) |

---

## Privacy and security controls

- Core train tracking runs on device. It estimates the phone's position using GPS, cell towers and timetable data, not a remotely verified live train location.
- Only an explicitly active foreground location service tracks rides while the app is backgrounded; no background-location permission or phone-state permission is requested.
- Survey upload is disabled by default and requires a new location-sharing opt-in after upgrade. Consent is bound to the trusted default backend. Changing or resetting the endpoint disables sharing; queued records stay local while consent is off. A request already transmitted cannot be recalled.
- Opt-in survey uploads contain an installation identifier, tower tuple, location rounded to about 100 metres, accuracy floored at 150 metres and a timestamp. These are pseudonymous location data, not truly anonymous. Do not enable sharing if you want no survey data to leave the device.
- No Supabase key is embedded by default. Optional authenticated cloud features require an operator-supplied publishable anon key at build time; never supply service-role credentials.
- Release requests require HTTPS, reject redirects and never send the default Supabase publishable key to a custom endpoint or downloaded file. Debug builds support explicitly selected local HTTP loopback/emulator development only. The publishable key is not privileged.
- OTA database downloads are accepted only from the configured trusted default HTTPS origin. Installation requires a version newer than the current database, exact byte length, SHA-256 checksum, SQLite integrity/schema checks and matching embedded metadata. Previously installed unverified packs are not reused. SHA-256 establishes integrity against trusted metadata, not independent publisher authenticity: adversarial compromise of the trusted origin remains a risk. A separately signed pack manifest and key-rotation policy are a future improvement. Do not approve an untrusted database update.
- Browser cross-origin access is off by default. To permit a browser client, set ALLOWED_BROWSER_ORIGINS to a comma-separated list of exact HTTPS origins on the respective backend. Native clients need no Origin header; browser allowlisting is not authentication. Preflight validates methods/headers and is cached for at most ten minutes.
- Public survey ingestion in both backend implementations stays disabled until the operator explicitly enables it after configuring abuse controls. The public install UUID is not a credential. Add deployment-level rate limits/quotas, retention and consent management before enabling ingestion at scale. RLS restricts direct raw sample/device reads. Admin routes require a dedicated ADMIN_TOKEN; do not reuse service-role credentials as application admin tokens.
- Public release APKs require the project release keystore; debug-signed APKs are not production releases. Configure RELEASE_SIGNER_SHA256 to check the expected signer fingerprint and use the same established signing key for in-place upgrades. An APK signed with a different key requires a clean install; back up needed local data before uninstalling.

No production backend deployment is implied by repository changes.

---

## Reporting a Vulnerability

If you discover a security vulnerability (for example, in OTA pack verification, SQL query handling, permission usage, or the Supabase Edge Function):

1. **Do not** open a public issue with exploit details.
2. Open a **GitHub Security Advisory** under the repository's **Security → Advisories** tab (`https://github.com/Srimi1/Train-gps/security/advisories/new`), or contact the maintainer directly via GitHub (`@Srimi1`).
3. Include affected version/commit, reproduction steps, and potential impact.

We aim to acknowledge reports within **72 hours** and ship fixes promptly.
