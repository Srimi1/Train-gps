#!/usr/bin/env python3
"""
Publish a rebuilt rail.db as an over-the-air database pack for RailTrace.

The app's Settings screen can then "Check for database update": it asks the Worker for
/v1/packs/latest, downloads the pack, verifies its SHA-256 and installs it.

You need to host rail.db somewhere with a direct HTTPS link. Free options that need no card:
  * a GitHub Release asset (recommended): create a release tagged e.g. `db-2026.12.2` in your
    repo and upload rail.db to it; its browser_download_url is the --url below.
  * any static host / object storage you already pay for.

Usage:
  tools/publish_pack.py --db app/src/main/assets/db/rail.db \
      --url https://github.com/<you>/<repo>/releases/download/db-2026.12.2/rail.db \
      --worker https://railtrace.example.workers.dev --token "$ADMIN_TOKEN" \
      --notes "MLS 2024 towers merged" [--version 2026.12.2] [--dry-run]
"""
import argparse
import hashlib
import json
import os
import sqlite3
import sys
import urllib.error
import urllib.request


def sha256_of(path):
    h = hashlib.sha256()
    with open(path, "rb") as fh:
        for chunk in iter(lambda: fh.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def read_db_version(path):
    try:
        conn = sqlite3.connect(f"file:{path}?mode=ro", uri=True)
        try:
            row = conn.execute("SELECT value FROM meta WHERE key = 'db_version'").fetchone()
            return row[0] if row else None
        finally:
            conn.close()
    except sqlite3.Error as e:
        sys.exit(f"Cannot read db_version from {path}: {e}")


def main():
    ap = argparse.ArgumentParser(description="Publish a RailTrace database pack via the Supabase or Worker admin API")
    ap.add_argument("--db", required=True, help="Path to the built rail.db")
    ap.add_argument("--url", required=True, help="Direct HTTPS URL where rail.db is hosted (e.g. Supabase Storage db-packs or GitHub Release)")
    ap.add_argument(
        "--api", "--worker", dest="worker",
        default=os.environ.get("RAILTRACE_API_URL") or os.environ.get("RAILTRACE_SUPABASE_URL") or os.environ.get("RAILTRACE_WORKER", ""),
        help="Backend base URL (e.g. https://<ref>.supabase.co/functions/v1/railtrace-api)",
    )
    ap.add_argument(
        "--token",
        default=os.environ.get("ADMIN_TOKEN") or os.environ.get("SUPABASE_SERVICE_ROLE_KEY", ""),
        help="ADMIN_TOKEN or SUPABASE_SERVICE_ROLE_KEY secret",
    )
    ap.add_argument(
        "--apikey",
        default=os.environ.get("SUPABASE_ANON_KEY", ""),
        help="Optional Supabase apikey header",
    )
    ap.add_argument("--version", default=None, help="Pack version (default: db_version from the database)")
    ap.add_argument("--notes", default="", help="Short human-readable notes")
    ap.add_argument("--dry-run", action="store_true", help="Print the payload without calling the backend")
    args = ap.parse_args()

    if not os.path.isfile(args.db):
        sys.exit(f"No such file: {args.db}")
    if not args.url.startswith(("http://", "https://")):
        sys.exit("--url must be an http(s) URL")
    version = args.version or read_db_version(args.db)
    if not version:
        sys.exit("Could not determine version; pass --version")

    size = os.path.getsize(args.db)
    digest = sha256_of(args.db)
    payload = {"version": version, "url": args.url, "sha256": digest, "size": size, "notes": args.notes}
    print(f"Pack {version}: {size / 1e6:.1f} MB, sha256={digest}")
    if args.dry_run:
        print(json.dumps(payload, indent=2))
        return
    if not args.worker or not args.token:
        sys.exit("--api/--worker and --token (or RAILTRACE_API_URL / ADMIN_TOKEN env vars) are required")

    headers = {
        "Content-Type": "application/json",
        "Authorization": f"Bearer {args.token}",
        "User-Agent": "RailTrace-publish/2.0",
    }
    if args.apikey:
        headers["apikey"] = args.apikey
    req = urllib.request.Request(
        args.worker.rstrip("/") + "/v1/packs",
        data=json.dumps(payload).encode("utf-8"),
        method="POST",
        headers=headers,
    )
    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            print("Backend says:", resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        sys.exit(f"Backend returned HTTP {e.code}: {e.read().decode('utf-8', 'replace')[:300]}")
    except Exception as e:  # noqa: BLE001
        sys.exit(f"Could not reach backend: {e}")
    print(f"Published. Check: curl {args.worker.rstrip('/')}/v1/packs/latest")


if __name__ == "__main__":
    main()
