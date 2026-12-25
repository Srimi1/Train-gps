#!/usr/bin/env python3
"""
Aggregate opt-in RailTrace survey samples into per-tower positions.

Flow:
  1. Pull sample rows from your Worker:   GET /v1/admin/samples?after=<id>&limit=5000
     (requires the ADMIN_TOKEN secret on the Worker)
  2. Group by (radio, mnc, area, cell) and take the median lat/lng of accurate fixes.
  3. Write a CSV that tools/build_db.py can merge:
         tools/build_db.py ... --survey-csv surveys.csv

Usage:
  tools/aggregate_surveys.py --worker https://railtrace.example.workers.dev \
      --token "$ADMIN_TOKEN" --out data-build/surveys.csv [--cache data-build/surveys_raw.jsonl]

  # Re-aggregate from a previous download without hitting the network:
  tools/aggregate_surveys.py --from-cache data-build/surveys_raw.jsonl --out data-build/surveys.csv
"""
import argparse
import csv
import json
import os
import statistics
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

RADIO_NAMES = {0: "GSM", 1: "UMTS", 2: "LTE", 3: "NR"}


def fetch_all(api_url, token, limit, timeout, page_delay, apikey="", verbose=True):
    api_url = api_url.rstrip("/")
    after = 0
    rows = []
    pages = 0
    headers = {
        "Authorization": f"Bearer {token}",
        "Accept": "application/json",
        "User-Agent": "RailTrace-aggregate/2.0",
    }
    if apikey:
        headers["apikey"] = apikey
    while True:
        qs = urllib.parse.urlencode({"after": after, "limit": limit})
        req = urllib.request.Request(f"{api_url}/v1/admin/samples?{qs}", headers=headers)
        try:
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                data = json.loads(resp.read().decode("utf-8"))
        except urllib.error.HTTPError as e:
            body = e.read().decode("utf-8", "replace")[:200]
            sys.exit(f"Backend returned HTTP {e.code}: {body}")
        except Exception as e:  # noqa: BLE001
            sys.exit(f"Could not reach backend: {e}")
        batch = data.get("rows") or []
        rows.extend(batch)
        pages += 1
        if verbose and pages % 10 == 0:
            print(f"  pulled {len(rows):,} samples ({pages} pages)...", file=sys.stderr)
        after = int(data.get("next_after") or after)
        if data.get("done") or not batch:
            break
        if page_delay:
            time.sleep(page_delay)
    return rows


def load_rows(path):
    rows = []
    with open(path, "r", encoding="utf-8") as fh:
        for line in fh:
            line = line.strip()
            if line:
                rows.append(json.loads(line))
    return rows


def aggregate(rows, max_acc, min_samples, trim_fraction=0.1):
    groups = {}
    for r in rows:
        try:
            acc = float(r.get("acc", 1e9))
            if acc > max_acc:
                continue
            lat = float(r["lat"]); lng = float(r["lng"])
            key = (int(r["radio"]), int(r["mnc"]), int(r["area"]), int(r["cell"]))
        except (KeyError, TypeError, ValueError):
            continue
        # Plausibility box around India (same one the worker enforces).
        if not (6.0 <= lat <= 38.5 and 67.0 <= lng <= 98.5):
            continue
        groups.setdefault(key, []).append((lat, lng, acc))

    out = []
    for key, pts in groups.items():
        if len(pts) < min_samples:
            continue
        lats = [p[0] for p in pts]
        lngs = [p[1] for p in pts]
        lat = statistics.median(lats)
        lng = statistics.median(lngs)
        # Trimmed mean halves the quantization noise while staying robust.
        if len(pts) >= 5 and trim_fraction > 0:
            def trimmed(vals):
                s = sorted(vals)
                k = int(len(s) * trim_fraction)
                s = s[k:len(s) - k] if len(s) - 2 * k > 0 else s
                return sum(s) / len(s)
            lat = trimmed(lats)
            lng = trimmed(lngs)
        radio, mnc, area, cell = key
        out.append({
            "radio": radio, "mnc": mnc, "area": area, "cell": cell,
            "lat": round(lat, 6), "lng": round(lng, 6),
            "samples": len(pts), "acc_med": round(statistics.median(p[2] for p in pts), 1),
        })
    out.sort(key=lambda r: (-r["samples"], r["radio"], r["mnc"], r["area"], r["cell"]))
    return out


def main():
    ap = argparse.ArgumentParser(description="Aggregate RailTrace survey samples into per-tower positions")
    ap.add_argument(
        "--api", "--worker", dest="worker",
        default=os.environ.get("RAILTRACE_API_URL") or os.environ.get("RAILTRACE_SUPABASE_URL") or os.environ.get("RAILTRACE_WORKER", ""),
        help="Backend base URL (Supabase Edge Function or Worker)",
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
    ap.add_argument("--out", required=True, help="Output CSV for build_db.py --survey-csv")
    ap.add_argument("--cache", default=None, help="Also save raw sample rows as JSON Lines here")
    ap.add_argument("--from-cache", default=None, help="Skip the network and read raw rows from this JSONL file")
    ap.add_argument("--limit", type=int, default=5000, help="Page size for /v1/admin/samples (max 5000)")
    ap.add_argument("--max-acc", type=float, default=75.0, help="Ignore samples with GPS accuracy worse than this (m)")
    ap.add_argument("--min-samples", type=int, default=1, help="Only emit towers with at least this many samples")
    ap.add_argument("--timeout", type=float, default=30.0)
    ap.add_argument("--page-delay", type=float, default=0.0)
    args = ap.parse_args()

    if args.from_cache:
        rows = load_rows(args.from_cache)
    else:
        if not args.worker or not args.token:
            ap.error("--api/--worker and --token (or RAILTRACE_API_URL / ADMIN_TOKEN env vars) are required unless --from-cache is used")
        print(f"Pulling samples from {args.worker} ...", file=sys.stderr)
        rows = fetch_all(
            args.worker, args.token, min(5000, max(1, args.limit)), args.timeout, args.page_delay, apikey=args.apikey
        )
        if args.cache:
            os.makedirs(os.path.dirname(os.path.abspath(args.cache)), exist_ok=True)
            with open(args.cache, "w", encoding="utf-8") as fh:
                for r in rows:
                    fh.write(json.dumps(r, separators=(",", ":")) + "\n")
    print(f"Raw samples: {len(rows):,}", file=sys.stderr)

    towers = aggregate(rows, args.max_acc, max(1, args.min_samples))
    os.makedirs(os.path.dirname(os.path.abspath(args.out)), exist_ok=True)
    with open(args.out, "w", encoding="utf-8", newline="") as fh:
        w = csv.DictWriter(fh, fieldnames=["radio", "mnc", "area", "cell", "lat", "lng", "samples"])
        w.writeheader()
        for t in towers:
            w.writerow({k: t[k] for k in w.fieldnames})

    by_radio = {}
    for t in towers:
        by_radio[RADIO_NAMES.get(t["radio"], t["radio"])] = by_radio.get(RADIO_NAMES.get(t["radio"], t["radio"]), 0) + 1
    print(f"Wrote {len(towers):,} towers -> {args.out}")
    print("By radio: " + ", ".join(f"{k}={v:,}" for k, v in sorted(by_radio.items(), key=lambda kv: str(kv[0]))))
    if towers:
        print(f"Best-covered tower: {towers[0]['samples']} samples; median samples/tower: {statistics.median(t['samples'] for t in towers):g}")
    print("\nNext: rebuild the database with surveys merged, e.g.\n"
          "  python3 tools/build_db.py --stations ... --trains ... --schedules ... \\\n"
          f"      --towers <opencellid.csv.gz> [--towers <mls.csv.gz>] --survey-csv {args.out} --out app/src/main/assets/db/rail.db")


if __name__ == "__main__":
    main()
