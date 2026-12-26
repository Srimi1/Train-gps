#!/usr/bin/env python3
"""
Build the bundled offline database (rail.db) for RailTrace.

Inputs
  --stations   DataMeet railways stations.json  (GeoJSON FeatureCollection)
  --trains     DataMeet railways trains.json    (GeoJSON FeatureCollection)
  --schedules  DataMeet railways schedules.json (JSON list of stop rows)
  --towers     World cell-tower CSV / .csv.gz, repeatable (optional).
               Same column layout for OpenCelliD and Mozilla Location Service (MLS) final export:
               radio,mcc,net,area,cell,unit,lon,lat,range,samples,...
               The bundled 2026.12.2 DB was built from the 2017 OpenCelliD dump plus the MLS
               India subset (both mcc 404; higher `samples` wins when a tower appears in both).
  --survey-csv Aggregated survey towers from tools/aggregate_surveys.py (optional)
  --out        output SQLite path

Schema (read-only, shipped in the APK):
  meta(key, value)
  stations(station_code PK, name, lat, lng, state, zone)
  trains(train_no PK, name, type, from_code, from_name, to_code, to_name, zone,
         distance_km, duration_min, dep_clock, arr_clock, n_stops)
  train_stops(train_no, stop_seq, station_code, day, arr_min, dep_min, distance_km)
  cell_towers(radio, mnc, area, cell, station_code, dist_m, samples)   -- PK(radio, mnc, area, cell)

radio: 0=GSM 1=UMTS 2=LTE 3=NR   (matches Radio.ordinal in the app)
Only India (mcc 404) towers are kept, each mapped to its nearest station.
"""
import argparse
import csv
import gzip
import io
import json
import math
import os
import sqlite3
import sys
import time

RADIO_CODES = {"GSM": 0, "UMTS": 1, "LTE": 2, "NR": 3}
INDIA_MCC = 404
DB_VERSION = "2026.12.4"
CANONICAL_STATION_CODES = {
    "MUV": "BNRS",
    "BSBS": "BNRS",
    "MGS": "DDU",
    "ALD": "PRYJ",
    "ALY": "PRRB",
}


# ----------------------------------------------------------------------------- helpers

def parse_hms(s):
    """'HH:MM:SS' -> minutes since midnight, or None."""
    if s is None:
        return None
    s = str(s).strip()
    if not s or s.lower() == "none":
        return None
    parts = s.split(":")
    try:
        h = int(parts[0]); m = int(parts[1]) if len(parts) > 1 else 0
        return h * 60 + m
    except ValueError:
        return None


def haversine_km(lat1, lon1, lat2, lon2):
    r = 6371.0088
    p1 = math.radians(lat1); p2 = math.radians(lat2)
    dp = p2 - p1
    dl = math.radians(lon2 - lon1)
    a = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return 2 * r * math.asin(min(1.0, math.sqrt(a)))


def open_text(path):
    if path.endswith(".gz"):
        return gzip.open(path, "rt", encoding="utf-8", errors="replace", newline="")
    return open(path, "r", encoding="utf-8", errors="replace", newline="")


# ----------------------------------------------------------------------------- timetable

def load_json(path):
    with open(path, "r", encoding="utf-8") as f:
        return json.load(f)


def build_timetable(stations_json, trains_json, schedules_json):
    # ---- stations
    stations = {}
    dup_codes = 0
    for feat in stations_json["features"]:
        p = feat.get("properties") or {}
        code = (p.get("code") or "").strip().upper()
        if not code:
            continue
        if code in stations:
            dup_codes += 1
            continue
        geom = feat.get("geometry") or {}
        coords = geom.get("coordinates")
        lat = lng = None
        if isinstance(coords, (list, tuple)) and len(coords) >= 2 and coords[0] is not None and coords[1] is not None:
            try:
                lng = float(coords[0]); lat = float(coords[1])
                if not (6.0 <= lat <= 38.5 and 67.0 <= lng <= 98.5):
                    lat = lng = None
            except (TypeError, ValueError):
                lat = lng = None
        name = " ".join(str(p.get("name") or code).split())
        stations[code] = {
            "code": code, "name": name, "lat": lat, "lng": lng,
            "state": p.get("state") or "", "zone": p.get("zone") or "",
        }

    # ---- schedules grouped by train number, in true stop order (by row id)
    by_train = {}
    for row in schedules_json:
        tno = str(row.get("train_number", "")).strip()
        if not tno:
            continue
        by_train.setdefault(tno, []).append(row)
    for rows in by_train.values():
        rows.sort(key=lambda r: (int(r.get("id") or 0)))

    # ---- trains + stops
    train_rows = []
    stop_rows = []
    stats = {"trains": 0, "stops": 0, "untimed_ratio": 0.0, "no_coords_trains": 0, "missing_route": 0}
    untimed = 0
    for feat in trains_json["features"]:
        p = feat.get("properties") or {}
        tno = str(p.get("number", "")).strip()
        if not tno:
            continue
        raw_stops = by_train.get(tno)
        if not raw_stops or len(raw_stops) < 2:
            stats["missing_route"] += 1
            continue

        raw_run_days = p.get("run_days")
        try:
            run_days = int(raw_run_days) if raw_run_days is not None else None
        except (TypeError, ValueError):
            run_days = None

        if raw_stops[0].get("precomputed"):
            origin_clock = int(p.get("dep_clock") if p.get("dep_clock") is not None else (parse_hms(p.get("departure")) or 0)) % 1440
            stops_pre = []
            dists_pre = []
            timed_count = 0
            last_arr = 0
            prev_d = 0.0
            for r in raw_stops:
                code = CANONICAL_STATION_CODES.get(
                    (r.get("station_code") or "").strip().upper(),
                    (r.get("station_code") or "").strip().upper(),
                )
                day = int(r["day"]) if r.get("day") is not None else None
                rel_arr = int(r["rel_arr"]) if r.get("rel_arr") is not None else None
                rel_dep = int(r["rel_dep"]) if r.get("rel_dep") is not None else None
                d_km = max(prev_d, float(r.get("distance_km") or 0.0))
                prev_d = d_km
                stops_pre.append((code, day, rel_arr, rel_dep))
                dists_pre.append(round(d_km, 3))
                if rel_arr is not None or rel_dep is not None:
                    timed_count += 1
                    if rel_arr is not None:
                        last_arr = max(last_arr, rel_arr)
                    elif rel_dep is not None:
                        last_arr = max(last_arr, rel_dep)

            if timed_count < 2:
                stats["missing_route"] += 1
                continue

            has_any_coord = any(
                (stations.get(c) or {}).get("lat") is not None for c, *_ in stops_pre
            )
            if not has_any_coord:
                stats["no_coords_trains"] += 1

            official = float(p.get("distance") if p.get("distance") is not None else dists_pre[-1])
            duration_min = int(p.get("duration_min") if p.get("duration_min") is not None else max(1, last_arr))
            arr_clock = int(p.get("arr_clock") if p.get("arr_clock") is not None else ((origin_clock + last_arr) % 1440))
            n_stops_val = int(p.get("n_stops") if p.get("n_stops") is not None else timed_count)
            from_code = CANONICAL_STATION_CODES.get(
                (p.get("from_station_code") or stops_pre[0][0] or "").strip().upper(),
                (p.get("from_station_code") or stops_pre[0][0] or "").strip().upper(),
            )
            to_code = CANONICAL_STATION_CODES.get(
                (p.get("to_station_code") or stops_pre[-1][0] or "").strip().upper(),
                (p.get("to_station_code") or stops_pre[-1][0] or "").strip().upper(),
            )
            train_rows.append((
                tno, " ".join(str(p.get("name") or "").split()),
                str(p.get("type") or ""), from_code, p.get("from_station_name") or from_code,
                to_code, p.get("to_station_name") or to_code, p.get("zone") or "",
                round(float(official), 1), duration_min, origin_clock,
                arr_clock, n_stops_val, run_days,
            ))
            for i, (code, day, rel_arr, rel_dep) in enumerate(stops_pre):
                stop_rows.append((tno, i, code, day, rel_arr, rel_dep, dists_pre[i]))
                if rel_arr is None and rel_dep is None:
                    untimed += 1
            stats["trains"] += 1
            stats["stops"] += len(stops_pre)
            continue

        # origin departure clock
        origin_clock = parse_hms(p.get("departure"))
        if origin_clock is None:
            for r in raw_stops:
                origin_clock = parse_hms(r.get("departure")) or parse_hms(r.get("arrival"))
                if origin_clock is not None:
                    break
        if origin_clock is None:
            origin_clock = 0

        # place every stop on the absolute minute line (minutes since day-1 00:00)
        prev_abs = origin_clock
        placed = []  # (station_code, day, arr_rel, dep_rel)
        for i, r in enumerate(raw_stops):
            code = (r.get("station_code") or "").strip().upper()
            arr = parse_hms(r.get("arrival"))
            dep = parse_hms(r.get("departure"))
            day = r.get("day")
            try:
                day = int(day) if day is not None else None
            except (TypeError, ValueError):
                day = None
            if day is not None and day < 1:
                day = None

            if i == 0:
                arr_abs = None
                dep_abs = origin_clock
            elif arr is None and dep is None:
                placed.append((code, None, None, None))
                continue
            elif arr is not None:
                base = (day - 1) * 1440 if day is not None else (prev_abs // 1440) * 1440
                arr_abs = base + arr
                guard = 0
                while arr_abs < prev_abs - 5 and guard < 3:
                    arr_abs += 1440; guard += 1
                if arr_abs < prev_abs:
                    arr_abs = prev_abs
                if dep is not None:
                    delta = (dep - arr) % 1440
                    dep_abs = arr_abs + delta
                else:
                    dep_abs = arr_abs
            else:  # only departure
                base = (day - 1) * 1440 if day is not None else (prev_abs // 1440) * 1440
                dep_abs = base + dep
                guard = 0
                while dep_abs < prev_abs - 5 and guard < 3:
                    dep_abs += 1440; guard += 1
                if dep_abs < prev_abs:
                    dep_abs = prev_abs
                arr_abs = dep_abs

            rel_arr = None if arr_abs is None else max(0, arr_abs - origin_clock)
            rel_dep = max(0, dep_abs - origin_clock)
            prev_abs = dep_abs
            placed.append((code, None, rel_arr, rel_dep))

        # fill backward: a stop with only departure (arr_abs was set = dep_abs) is already fine.
        # fill the day number and make sure times are monotonic
        stops = []
        last_rel = 0
        for code, _, rel_arr, rel_dep in placed:
            if rel_arr is not None and rel_arr < last_rel:
                rel_arr = last_rel
            if rel_dep is not None and rel_dep < (rel_arr or last_rel):
                rel_dep = rel_arr if rel_arr is not None else last_rel
            ref = rel_arr if rel_arr is not None else rel_dep
            day = 1 + (origin_clock + ref) // 1440 if ref is not None else None
            stops.append([code, day, rel_arr, rel_dep])
            if rel_dep is not None:
                last_rel = rel_dep

        # distance: haversine along stops with coordinates, then scaled to the official train distance
        cum = [0.0]
        prev_pt = None
        for code, *_ in stops:
            st = stations.get(code)
            pt = (st["lat"], st["lng"]) if st and st["lat"] is not None else None
            if pt is not None and prev_pt is not None:
                cum.append(cum[-1] + haversine_km(prev_pt[0], prev_pt[1], pt[0], pt[1]))
                prev_pt = pt
            elif pt is not None:
                cum.append(cum[-1]); prev_pt = pt
            else:
                cum.append(cum[-1])
        raw_total = cum[-1]
        try:
            official = float(p.get("distance") or 0)
        except (TypeError, ValueError):
            official = 0.0
        if official > 0 and raw_total > 1.0:
            scale = official / raw_total
            dists = [round(c * scale, 1) for c in cum]
        else:
            dists = [round(c, 1) for c in cum]
            official = raw_total
        if raw_total <= 0.0:
            stats["no_coords_trains"] += 1

        # duration
        last_arr = None
        for s in reversed(stops):
            if s[2] is not None:
                last_arr = s[2]; break
        try:
            dur = int(p.get("duration_m") or 0) * 60 + int(p.get("duration_h") or 0) * 60
        except (TypeError, ValueError):
            dur = 0
        duration_min = max(dur, last_arr or 0)
        if duration_min <= 0:
            duration_min = (stops[-1][3] or stops[-1][2] or 0)

        from_code = (p.get("from_station_code") or stops[0][0] or "").strip().upper()
        to_code = (p.get("to_station_code") or stops[-1][0] or "").strip().upper()
        timed_stops_count = sum(1 for _, _, ra, rd in stops if ra is not None or rd is not None)
        train_rows.append((
            tno, " ".join(str(p.get("name") or "").split()),
            str(p.get("type") or ""), from_code, p.get("from_station_name") or from_code,
            to_code, p.get("to_station_name") or to_code, p.get("zone") or "",
            round(float(official), 1), int(duration_min), int(origin_clock),
            int((origin_clock + (last_arr if last_arr is not None else 0)) % 1440),
            timed_stops_count if timed_stops_count > 0 else len(stops), run_days,
        ))
        for i, (code, day, rel_arr, rel_dep) in enumerate(stops):
            stop_rows.append((tno, i, code, day, rel_arr, rel_dep, dists[i]))
            if rel_arr is None and rel_dep is None:
                untimed += 1
        stats["trains"] += 1
        stats["stops"] += len(stops)

    stats["untimed_ratio"] = untimed / max(1, stats["stops"])
    return stations, train_rows, stop_rows, stats


# ----------------------------------------------------------------------------- station grid

class StationGrid:
    """Spatial hash of stations for fast nearest-station lookups."""

    def __init__(self, stations, cell_deg=0.05):
        self.cell = cell_deg
        self.buckets = {}
        self.stations = [s for s in stations.values() if s["lat"] is not None]
        for s in self.stations:
            key = (int(math.floor(s["lat"] / cell_deg)), int(math.floor(s["lng"] / cell_deg)))
            self.buckets.setdefault(key, []).append(s)
        # roughly: 0.05 deg lat = 5.5 km, lng at 25N = 5.0 km

    def nearest(self, lat, lng, max_km):
        ci = int(math.floor(lat / self.cell)); cj = int(math.floor(lng / self.cell))
        # pads: 1.2 deg is overkill; max_km/4.5 + 1 buckets
        pads = int(math.ceil(max_km / 4.0)) + 1
        best = None; best_d = 1e9
        for di in range(-pads, pads + 1):
            for dj in range(-pads, pads + 1):
                for s in self.buckets.get((ci + di, cj + dj), ()):
                    d = haversine_km(lat, lng, s["lat"], s["lng"])
                    if d < best_d:
                        best_d = d; best = s
        if best is not None and best_d <= max_km:
            return best, best_d
        return None, None


# ----------------------------------------------------------------------------- cell towers

def _header_lookup(text_header):
    cols = [c.strip().strip('"').lower() for c in text_header.split(",")]
    idx = {name: i for i, name in enumerate(cols)}
    need = ["radio", "mcc", "net", "area", "cell", "lon", "lat"]
    if not all(k in idx for k in need):
        return None
    return {
        "radio": idx["radio"], "mcc": idx["mcc"], "mnc": idx["net"],
        "area": idx["area"], "cell": idx["cell"], "lon": idx["lon"], "lat": idx["lat"],
        "samples": idx.get("samples"), "range": idx.get("range"),
    }


def load_towers_into(staging, path, label, stats, limit_rows=None):
    """Stream a world cell CSV(.gz), keep India rows in a staging SQLite table."""
    t0 = time.time()
    rows_seen = 0; india = 0; kept = 0
    with open_text(path) as fh:
        header = fh.readline()
        cols = _header_lookup(header)
        if cols is None:
            print(f"[{label}] unexpected header: {header[:120]!r}", file=sys.stderr)
            return
        cur = staging.cursor()
        batch = []
        for line in fh:
            rows_seen += 1
            parts = line.rstrip("\n").split(",")
            if len(parts) < 8:
                continue
            try:
                mcc = int(parts[cols["mcc"]])
                if mcc != INDIA_MCC:
                    continue
                india += 1
                radio = RADIO_CODES.get(parts[cols["radio"]].strip().upper())
                if radio is None:
                    continue
                mnc = int(parts[cols["mnc"]]); area = int(parts[cols["area"]]); cell = int(parts[cols["cell"]])
                lon = float(parts[cols["lon"]]); lat = float(parts[cols["lat"]])
                if not (6.0 <= lat <= 38.5 and 67.0 <= lon <= 98.5):
                    continue
                samples = 0
                if cols["samples"] is not None and len(parts) > cols["samples"]:
                    try: samples = int(float(parts[cols["samples"]]))
                    except ValueError: samples = 0
                batch.append((radio, mnc, area, cell, lat, lon, samples))
                if len(batch) >= 50_000:
                    cur.executemany(
                        "INSERT INTO raw_towers(radio,mnc,area,cell,lat,lng,samples,src) VALUES(?,?,?,?,?,?,?,?) "
                        "ON CONFLICT(radio,mnc,area,cell) DO UPDATE SET lat=excluded.lat, lng=excluded.lng, "
                        "samples=excluded.samples, src=excluded.src WHERE excluded.samples > raw_towers.samples",
                        [(r, mn, a, c, la, lo, s, label) for (r, mn, a, c, la, lo, s) in batch])
                    kept += len(batch); batch.clear(); staging.commit()
            except (ValueError, IndexError):
                continue
        if batch:
            cur.executemany(
                "INSERT INTO raw_towers(radio,mnc,area,cell,lat,lng,samples,src) VALUES(?,?,?,?,?,?,?,?) "
                "ON CONFLICT(radio,mnc,area,cell) DO UPDATE SET lat=excluded.lat, lng=excluded.lng, "
                "samples=excluded.samples, src=excluded.src WHERE excluded.samples > raw_towers.samples",
                [(r, mn, a, c, la, lo, s, label) for (r, mn, a, c, la, lo, s) in batch])
        staging.commit()
        if limit_rows and rows_seen >= limit_rows:
            pass
    stats[label] = {"rows_seen": rows_seen, "india_rows": india, "inserted": kept, "seconds": round(time.time() - t0, 1)}
    print(f"[{label}] seen={rows_seen:,} india={india:,} new/updated={kept:,} in {time.time()-t0:.1f}s")


def attach_towers_to_stations(conn, grid, max_km, stats):
    conn.execute("CREATE TABLE IF NOT EXISTS towers(radio INTEGER NOT NULL, mnc INTEGER NOT NULL, area INTEGER NOT NULL, "
                 "cell INTEGER NOT NULL, station_code TEXT NOT NULL, dist_m INTEGER NOT NULL, samples INTEGER NOT NULL, "
                 "src TEXT, PRIMARY KEY(radio, mnc, area, cell)) WITHOUT ROWID")
    t0 = time.time()
    total = 0; kept = 0
    cur = conn.cursor()
    cur.execute("SELECT radio, mnc, area, cell, lat, lng, samples, src FROM raw_towers")
    batch = []
    while True:
        rows = cur.fetchmany(20_000)
        if not rows:
            break
        for radio, mnc, area, cell, lat, lng, samples, src in rows:
            total += 1
            st, d = grid.nearest(lat, lng, max_km)
            if st is None:
                continue
            batch.append((radio, mnc, area, cell, st["code"], int(round(d * 1000)), samples, src))
            if len(batch) >= 20_000:
                conn.executemany("INSERT OR REPLACE INTO towers(radio,mnc,area,cell,station_code,dist_m,samples,src) VALUES(?,?,?,?,?,?,?,?)", batch)
                kept += len(batch); batch.clear()
        conn.commit()
    if batch:
        conn.executemany("INSERT OR REPLACE INTO towers(radio,mnc,area,cell,station_code,dist_m,samples,src) VALUES(?,?,?,?,?,?,?,?)", batch)
        kept += len(batch)
    conn.commit()
    stats["towers_considered"] = total
    stats["towers_kept"] = kept
    print(f"[towers] considered={total:,} attached={kept:,} ({100.0*kept/max(1,total):.1f}%) in {time.time()-t0:.1f}s")


def merge_survey_csv(conn, path, grid, max_km, stats):
    """Aggregated survey towers, already snapped or raw: radio,mnc,area,cell,lat,lng,samples."""
    n = 0
    with open(path, "r", encoding="utf-8", newline="") as fh:
        rd = csv.DictReader(fh)
        for row in rd:
            try:
                radio = RADIO_CODES.get(row["radio"].strip().upper(), int(row["radio"]))
                mnc = int(row["mnc"]); area = int(row["area"]); cell = int(row["cell"])
                lat = float(row["lat"]); lng = float(row["lng"]); samples = int(float(row.get("samples") or 1))
            except (KeyError, ValueError):
                continue
            st, d = grid.nearest(lat, lng, max_km)
            if st is None:
                continue
            conn.execute("INSERT OR REPLACE INTO towers(radio,mnc,area,cell,station_code,dist_m,samples,src) VALUES(?,?,?,?,?,?,?,?)",
                         (radio, mnc, area, cell, st["code"], int(round(d * 1000)), max(samples, 9999), "survey"))
            n += 1
    conn.commit()
    stats["survey_rows_merged"] = n
    print(f"[survey] merged {n:,} aggregated towers")


def reuse_towers_from_db(staging, old_db_path, stations, grid, max_km, stats):
    """Copy cell_towers from an existing rail.db, remapping renamed station codes and re-snapping orphans."""
    staging.execute(
        "CREATE TABLE IF NOT EXISTS towers(radio INTEGER NOT NULL, mnc INTEGER NOT NULL, area INTEGER NOT NULL, "
        "cell INTEGER NOT NULL, station_code TEXT NOT NULL, dist_m INTEGER NOT NULL, samples INTEGER NOT NULL, "
        "src TEXT, PRIMARY KEY(radio, mnc, area, cell)) WITHOUT ROWID"
    )
    t0 = time.time()
    old = sqlite3.connect(f"file:{old_db_path}?mode=ro", uri=True)
    old_coords = {
        str(code).strip().upper(): (lat, lng)
        for code, lat, lng in old.execute("SELECT station_code, lat, lng FROM stations")
        if lat is not None and lng is not None
    }
    cur = old.execute("SELECT radio, mnc, area, cell, station_code, dist_m, samples FROM cell_towers")
    copied = 0
    remapped = 0
    resnapped = 0
    dropped = 0
    batch = []
    while True:
        rows = cur.fetchmany(50_000)
        if not rows:
            break
        for radio, mnc, area, cell, raw_sc, dist_m, samples in rows:
            sc_orig = str(raw_sc or "").strip().upper()
            sc = CANONICAL_STATION_CODES.get(sc_orig, sc_orig)
            if sc != sc_orig:
                remapped += 1
            if sc not in stations:
                pt = old_coords.get(sc_orig)
                if pt is not None:
                    st, d = grid.nearest(pt[0], pt[1], max_km)
                    if st is not None:
                        sc = st["code"]
                        dist_m = int(round(d * 1000))
                        resnapped += 1
                    else:
                        dropped += 1
                        continue
                else:
                    dropped += 1
                    continue
            batch.append((radio, mnc, area, cell, sc, dist_m, samples, "reused"))
            if len(batch) >= 50_000:
                staging.executemany(
                    "INSERT OR REPLACE INTO towers(radio,mnc,area,cell,station_code,dist_m,samples,src) VALUES(?,?,?,?,?,?,?,?)",
                    batch,
                )
                copied += len(batch)
                batch.clear()
                staging.commit()
    if batch:
        staging.executemany(
            "INSERT OR REPLACE INTO towers(radio,mnc,area,cell,station_code,dist_m,samples,src) VALUES(?,?,?,?,?,?,?,?)",
            batch,
        )
        copied += len(batch)
        staging.commit()
    old.close()
    stats["reused_towers"] = {
        "copied": copied,
        "remapped_aliases": remapped,
        "resnapped": resnapped,
        "dropped": dropped,
        "seconds": round(time.time() - t0, 1),
    }
    print(f"[reuse-towers] copied={copied:,} remapped={remapped:,} resnapped={resnapped:,} dropped={dropped:,} in {time.time()-t0:.1f}s")


# ----------------------------------------------------------------------------- database output

SCHEMA = """
CREATE TABLE meta(key TEXT PRIMARY KEY, value TEXT) WITHOUT ROWID;
CREATE TABLE stations(station_code TEXT PRIMARY KEY, name TEXT, lat REAL, lng REAL, state TEXT, zone TEXT) WITHOUT ROWID;
CREATE TABLE trains(train_no TEXT PRIMARY KEY, name TEXT, type TEXT, from_code TEXT, from_name TEXT,
    to_code TEXT, to_name TEXT, zone TEXT, distance_km REAL, duration_min INTEGER,
    dep_clock INTEGER, arr_clock INTEGER, n_stops INTEGER, run_days INTEGER) WITHOUT ROWID;
CREATE TABLE train_stops(train_no TEXT NOT NULL, stop_seq INTEGER NOT NULL, station_code TEXT NOT NULL,
    day INTEGER, arr_min INTEGER, dep_min INTEGER, distance_km REAL, PRIMARY KEY(train_no, stop_seq)) WITHOUT ROWID;
CREATE TABLE cell_towers(radio INTEGER NOT NULL, mnc INTEGER NOT NULL, area INTEGER NOT NULL, cell INTEGER NOT NULL,
    station_code TEXT NOT NULL, dist_m INTEGER NOT NULL, samples INTEGER NOT NULL,
    PRIMARY KEY(radio, mnc, area, cell)) WITHOUT ROWID;
"""


def write_db(
    out_path,
    stations,
    train_rows,
    stop_rows,
    stats,
    towers_staging_path,
    keep_towers,
    build_args,
    db_version=DB_VERSION,
    timetable_source="NTES via railpull",
    timetable_crawled_at="",
):
    if os.path.exists(out_path):
        os.remove(out_path)
    conn = sqlite3.connect(out_path)
    conn.executescript(SCHEMA)
    conn.executemany("INSERT INTO stations(station_code,name,lat,lng,state,zone) VALUES(?,?,?,?,?,?)",
                     [(s["code"], s["name"], s["lat"], s["lng"], s["state"], s["zone"]) for s in stations.values()])
    conn.executemany("INSERT INTO trains VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)", train_rows)
    conn.executemany("INSERT INTO train_stops VALUES(?,?,?,?,?,?,?)", stop_rows)
    n_towers = 0
    if keep_towers and towers_staging_path and os.path.exists(towers_staging_path):
        st = sqlite3.connect(towers_staging_path)
        has_towers = st.execute("SELECT 1 FROM sqlite_master WHERE type='table' AND name='towers'").fetchone() is not None
        if has_towers:
            cur = st.execute("SELECT radio,mnc,area,cell,station_code,dist_m,samples FROM towers")
            while True:
                rows = cur.fetchmany(50_000)
                if not rows:
                    break
                conn.executemany("INSERT OR REPLACE INTO cell_towers(radio,mnc,area,cell,station_code,dist_m,samples) VALUES(?,?,?,?,?,?,?)", rows)
                n_towers += len(rows)
        st.close()
    conn.executescript("""
        CREATE INDEX idx_stops_station ON train_stops(station_code);
        CREATE INDEX idx_towers_station ON cell_towers(station_code);
    """)
    clean_args = {
        k: ([os.path.basename(str(x)) for x in v] if isinstance(v, list)
            else (os.path.basename(str(v)) if isinstance(v, str) and ("/" in v or "\\" in v) else v))
        for k, v in (build_args or {}).items()
    }
    meta = {
        "db_version": db_version,
        "built_at": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        "trains": str(len(train_rows)),
        "stations": str(len(stations)),
        "stops": str(len(stop_rows)),
        "towers": str(n_towers),
        "timetable_source": timetable_source,
        "sources": (
            "Timetable: Indian Railways public schedules via railpull (MIT). "
            "Station coordinates: OpenStreetMap contributors (ODbL) and DataMeet Railways (CC0/CC-BY-SA). "
            "Cell towers: OpenCelliD (CC-BY-SA 4.0), MLS final export (CC0), RailTrace surveys."
        ),
        "build_args": json.dumps(clean_args, default=str),
    }
    if timetable_crawled_at:
        meta["timetable_crawled_at"] = timetable_crawled_at
    conn.executemany("INSERT INTO meta(key,value) VALUES(?,?)", list(meta.items()))
    conn.commit()
    conn.execute("ANALYZE")
    conn.commit()
    conn.execute("VACUUM")
    conn.commit()
    conn.close()
    return n_towers


# ----------------------------------------------------------------------------- main

def main():
    ap = argparse.ArgumentParser(description="Build rail.db for RailTrace")
    ap.add_argument("--stations", required=True)
    ap.add_argument("--trains", required=True)
    ap.add_argument("--schedules", required=True)
    ap.add_argument("--towers", action="append", default=[], help="OpenCelliD-format CSV(.gz); may be repeated")
    ap.add_argument("--reuse-towers-from", default=None, help="Existing rail.db from which to copy cell_towers")
    ap.add_argument("--survey-csv", default=None)
    ap.add_argument("--out", required=True)
    ap.add_argument("--db-version", default=DB_VERSION)
    ap.add_argument("--timetable-source", default="NTES via railpull")
    ap.add_argument("--timetable-crawled-at", default="2026-12-25")
    ap.add_argument("--max-station-dist-km", type=float, default=3.0)
    ap.add_argument("--work-dir", default=None)
    ap.add_argument("--keep-towers", action="store_true", default=True)
    args = ap.parse_args()

    t0 = time.time()
    stations_json = load_json(args.stations)
    trains_json = load_json(args.trains)
    schedules_json = load_json(args.schedules)
    stations, train_rows, stop_rows, stats = build_timetable(stations_json, trains_json, schedules_json)
    print(f"[timetable] trains={stats['trains']:,} stations={len(stations):,} stops={stats['stops']:,} "
          f"untimed={stats['untimed_ratio']*100:.1f}% no-coord-routes={stats['no_coords_trains']} missing-route={stats['missing_route']}")

    work_dir = args.work_dir or (os.path.dirname(os.path.abspath(args.out)) or ".")
    os.makedirs(work_dir, exist_ok=True)
    staging_path = os.path.join(work_dir, "towers_staging.sqlite")
    if os.path.exists(staging_path):
        os.remove(staging_path)
    staging = sqlite3.connect(staging_path)
    staging.execute("PRAGMA journal_mode=OFF"); staging.execute("PRAGMA synchronous=OFF")
    staging.execute("CREATE TABLE raw_towers(radio INTEGER, mnc INTEGER, area INTEGER, cell INTEGER, lat REAL, lng REAL, samples INTEGER, src TEXT, PRIMARY KEY(radio,mnc,area,cell)) WITHOUT ROWID")
    tstats = {}

    grid = StationGrid(stations)
    if args.reuse_towers_from:
        reuse_towers_from_db(staging, args.reuse_towers_from, stations, grid, args.max_station_dist_km, tstats)
    for path in args.towers:
        load_towers_into(staging, path, os.path.basename(path), tstats)
    if args.towers:
        attach_towers_to_stations(staging, grid, args.max_station_dist_km, tstats)
    if args.survey_csv:
        staging.execute("CREATE TABLE IF NOT EXISTS towers(radio INTEGER NOT NULL, mnc INTEGER NOT NULL, area INTEGER NOT NULL, cell INTEGER NOT NULL, station_code TEXT NOT NULL, dist_m INTEGER NOT NULL, samples INTEGER NOT NULL, src TEXT, PRIMARY KEY(radio, mnc, area, cell)) WITHOUT ROWID")
        merge_survey_csv(staging, args.survey_csv, grid, args.max_station_dist_km, tstats)
    staging.commit(); staging.close()

    n_towers = write_db(
        args.out,
        stations,
        train_rows,
        stop_rows,
        stats,
        staging_path,
        args.keep_towers,
        vars(args),
        db_version=args.db_version,
        timetable_source=args.timetable_source,
        timetable_crawled_at=args.timetable_crawled_at,
    )
    if os.path.exists(staging_path):
        os.remove(staging_path)
    size_mb = os.path.getsize(args.out) / 1e6
    print(f"[done] {args.out}: {size_mb:.1f} MB, trains={len(train_rows):,}, stations={len(stations):,}, "
          f"stops={len(stop_rows):,}, towers={n_towers:,}, total {time.time()-t0:.1f}s")
    print(json.dumps({"stats": stats, "towers": tstats}, indent=1))


if __name__ == "__main__":
    main()
