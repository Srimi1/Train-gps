#!/usr/bin/env python3
"""
Convert railpull NTES timetable exports (or compiled railpull/RailRaag ETI2 binaries)
into the normalized JSON inputs consumed by tools/build_db.py.

Supported input modes:
  1. --railpull-dir <dir>
       Reads railpull's data/out/ directory:
         - schedules.jsonl (preferred when present), or
         - trains.csv + stops.csv (+ optional stations.csv)
  2. --eti2-dir <dir>
       Reads compiled railpull v2 assets (trains.bin [ETI2], trains-meta.json, stations.json).

Optional enrichment:
  --fallback-db <rail.db>
       Existing RailTrace SQLite DB used to:
         - fill missing station coordinates, state, and railway zone metadata
         - retain all known Indian Railways stations so cell-tower station references stay valid
         - optionally splice untimed intermediate passing stations along known rail corridors
         - preserve verified 2026.12.3 route corrections (e.g. 15126 PNBE->BNRS, 12791 SC->DNR)

Outputs (in --out-dir):
  - stations.json   GeoJSON FeatureCollection
  - trains.json     GeoJSON FeatureCollection (includes `run_days` bitmask Mon=1..Sun=64)
  - schedules.json  Ordered stop list (includes `rel_arr`, `rel_dep`, `day`, `distance_km`, `untimed`)
"""
import argparse
import csv
import heapq
import json
import math
import os
import sqlite3
import struct
import sys
from pathlib import Path
from typing import Dict, List, Optional, Tuple

INDIA_BOUNDS = (6.0, 38.5, 67.0, 98.5)  # min_lat, max_lat, min_lng, max_lng

# Legacy station codes renamed officially by Indian Railways.
CANONICAL_STATIONS: Dict[str, Tuple[str, str]] = {
    "MUV": ("BNRS", "BANARAS"),
    "BSBS": ("BNRS", "BANARAS"),
    "MGS": ("DDU", "PT DEEN DAYAL UPADHYAYA JN"),
    "ALD": ("PRYJ", "PRAYAGRAJ JN"),
    "ALY": ("PRRB", "PRAYAGRAJ RAMBAG"),
}

# Bitmask: Mon=1, Tue=2, Wed=4, Thu=8, Fri=16, Sat=32, Sun=64 (Daily = 127).
WEEKDAY_BITS: Dict[str, int] = {
    "MON": 1,
    "TUE": 2,
    "WED": 4,
    "THU": 8,
    "FRI": 16,
    "SAT": 32,
    "SUN": 64,
}
DAILY_MASK = 127

# NTES TrainType codes & human labels -> RailTrace compact type codes.
# Parcel services return None so they are excluded from passenger search.
PARCEL_TYPES = {"PEXP", "PARCEL", "PARCEL EXPRESS"}
PARCEL_NAME_TOKENS = ("PARCEL", "PCET", "RAPID CARGO", "PEXP", "VP SPL")

TYPE_MAP: Dict[str, str] = {
    "VNDB": "VB",
    "VANDE BHARAT": "VB",
    "VB": "VB",
    "VNDS": "VBS",
    "VANDE BHARAT SLEEPER": "VBS",
    "VBS": "VBS",
    "VNDM": "NaMo",
    "NAMO BHARAT RAPID RAIL": "NaMo",
    "NAMO BHARAT": "NaMo",
    "VANDE BHARAT METRO": "NaMo",
    "NAMO": "NaMo",
    "AMTB": "AB",
    "AMRIT BHARAT": "AB",
    "AB": "AB",
    "TEJ": "Tej",
    "TEJAS": "Tej",
    "GT": "Gtm",
    "GATIMAAN": "Gtm",
    "RAJ": "Raj",
    "RAJDHANI": "Raj",
    "SHT": "Shtb",
    "SHATABDI": "Shtb",
    "SHTB": "Shtb",
    "JSH": "JShtb",
    "JAN SHATABDI": "JShtb",
    "JSHTB": "JShtb",
    "DRNT": "Drnt",
    "DURONTO": "Drnt",
    "GBR": "GR",
    "GARIB RATH": "GR",
    "GR": "GR",
    "SUF": "SF",
    "SUPERFAST": "SF",
    "SF": "SF",
    "SKR": "SKr",
    "SAMPARK KRANTI": "SKr",
    "HUM": "Hum",
    "HUMSAFAR": "Hum",
    "ANT": "Ant",
    "ANTYODAYA": "Ant",
    "SUV": "Suv",
    "SUVIDHA": "Suv",
    "YPR": "Yuva",
    "YUVA": "Yuva",
    "MEX": "Exp",
    "MAIL/EXPRESS": "Exp",
    "EXP": "Exp",
    "EXPRESS": "Exp",
    "MAIL": "Mail",
    "TOD": "Spl",
    "SPL": "Spl",
    "TRST": "Spl",
    "SPECIAL": "Spl",
    "TOURIST": "Spl",
    "SUB": "Sub",
    "SUBURBAN": "Sub",
    "PAS": "Pass",
    "PASS": "Pass",
    "PASSENGER": "Pass",
    "MEMU": "MEMU",
    "DEMU": "DEMU",
    "DMU": "DEMU",
    "EMU": "EMU",
    "MMTS": "Hyd",
    "HYD": "Hyd",
    "DEL": "Sub",
    "KLKT": "Sub",
    "TOY": "Toy",
    "TOY TRAIN": "Toy",
    "": "Exp",
}


def canonical_station_code(code: str) -> str:
    c = (code or "").strip().upper()
    return CANONICAL_STATIONS[c][0] if c in CANONICAL_STATIONS else c


def canonical_station(code: str, name: str = "") -> Tuple[str, str]:
    c = (code or "").strip().upper()
    if c in CANONICAL_STATIONS:
        new_code, new_name = CANONICAL_STATIONS[c]
        return new_code, new_name
    clean_name = " ".join((name or "").split()) or c
    return c, clean_name


def valid_india_coord(lat: Optional[float], lng: Optional[float]) -> bool:
    if lat is None or lng is None:
        return False
    try:
        la = float(lat)
        lo = float(lng)
    except (TypeError, ValueError):
        return False
    return (
        math.isfinite(la)
        and math.isfinite(lo)
        and INDIA_BOUNDS[0] <= la <= INDIA_BOUNDS[1]
        and INDIA_BOUNDS[2] <= lo <= INDIA_BOUNDS[3]
    )


def haversine_km(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    r = 6371.0088
    p1 = math.radians(lat1)
    p2 = math.radians(lat2)
    dp = p2 - p1
    dl = math.radians(lon2 - lon1)
    a = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return 2 * r * math.asin(min(1.0, math.sqrt(a)))


def parse_hms(value: Optional[str]) -> Optional[int]:
    """Parse 'HH:MM' or 'HH:MM:SS' into minutes since midnight [0..1439+), or None."""
    if value is None:
        return None
    s = str(value).strip()
    if not s or s.lower() in ("none", "null", "--", "source", "dest", "destination"):
        return None
    parts = s.split(":")
    if len(parts) < 2:
        return None
    try:
        h = int(parts[0])
        m = int(parts[1])
        if h < 0 or m < 0 or m >= 60:
            return None
        return h * 60 + m
    except ValueError:
        return None


def fmt_hm(clock_min: Optional[int]) -> Optional[str]:
    if clock_min is None:
        return None
    m = clock_min % 1440
    return f"{m // 60:02d}:{m % 60:02d}:00"


def map_train_type(raw_type: Optional[str], train_name: str = "", train_no: str = "") -> Optional[str]:
    """Map an NTES type code or label to RailTrace's compact type; return None for parcel trains."""
    t = " ".join(str(raw_type or "").strip().upper().split())
    name_up = " ".join(str(train_name or "").strip().upper().split())
    no = str(train_no or "").strip()

    if t in PARCEL_TYPES:
        return None
    # ETI2's early exporter labeled PEXP as 'Premium Express'; in Indian Railways 00xxx is parcel.
    if t == "PREMIUM EXPRESS" and (no.startswith("00") or any(tok in name_up for tok in PARCEL_NAME_TOKENS)):
        return None
    if no.startswith("00") and any(tok in name_up for tok in PARCEL_NAME_TOKENS):
        return None

    mapped = TYPE_MAP.get(t)
    if mapped is not None:
        return mapped
    if "VANDE BHARAT" in name_up:
        return "VB"
    if "NAMO BHARAT" in name_up:
        return "NaMo"
    if "AMRIT BHARAT" in name_up:
        return "AB"
    return "Exp"


def parse_runs_days_mask(runs_days: Optional[str]) -> Optional[int]:
    """
    Convert railpull's `runs_days` string ('Daily', 'Mon,Wed,Fri', 'Unknown')
    to RailTrace's 7-bit weekday bitmask (Mon=1 .. Sun=64).
    """
    if runs_days is None:
        return None
    s = str(runs_days).strip()
    if not s or s.upper() in ("UNKNOWN", "NONE", "NULL"):
        return None
    if s.upper() in ("DAILY", "ALL", "1234567"):
        return DAILY_MASK
    mask = 0
    for part in s.replace("|", ",").replace("/", ",").replace(" ", ",").split(","):
        tok = part.strip().upper()[:3]
        if not tok:
            continue
        if tok in WEEKDAY_BITS:
            mask |= WEEKDAY_BITS[tok]
    return mask if mask > 0 else None


def eti2_days_to_iso_mask(eti2_mask: int) -> Optional[int]:
    """
    Convert ETI2's JS `getUTCDay()` mask (bit0=Sun, bit1=Mon .. bit6=Sat)
    to RailTrace's ISO mask (bit0=Mon=1 .. bit5=Sat=32, bit6=Sun=64).
    """
    m = int(eti2_mask) & 0x7F
    if m == 0:
        return None
    return ((m >> 1) & 0x3F) | ((m & 1) << 6)


def resolve_railpull_stops(raw_stops: List[dict]) -> Optional[Tuple[int, List[dict]]]:
    """
    Resolve a train's ordered stops from railpull where `day` is the DEPARTURE day of each stop.

    Key NTES caveat handled here:
      A stop with arrival 23:55 and departure 00:05 has `day = 2` (the day it leaves).
      Reading `day` naively as arrival day would place arrival at Day 2 23:55 (24h too late).
      When `arr_hm > dep_hm`, arrival occurred on `day - 1`.

    Returns `(origin_dep_clock, resolved_stops)` where each stop dict has:
      code, name, day (1-based schedule day), rel_arr, rel_dep, distance_km, untimed
    """
    if not raw_stops or len(raw_stops) < 2:
        return None

    first = raw_stops[0]
    first_dep_hm = parse_hms(first.get("dep") or first.get("departure"))
    if first_dep_hm is None:
        first_dep_hm = parse_hms(first.get("arr") or first.get("arrival"))
    if first_dep_hm is None:
        return None

    try:
        first_day = max(1, int(first.get("day") or 1))
    except (TypeError, ValueError):
        first_day = 1

    origin_clock = first_dep_hm % 1440
    origin_abs = (first_day - 1) * 1440 + first_dep_hm
    prev_abs = origin_abs

    resolved: List[dict] = []
    last_idx = len(raw_stops) - 1
    running_km = 0.0

    for i, st in enumerate(raw_stops):
        raw_code = st.get("code") or st.get("station_code") or ""
        raw_name = st.get("name") or st.get("station_name") or ""
        code, name = canonical_station(raw_code, raw_name)
        if not code:
            continue

        arr_hm = parse_hms(st.get("arr") or st.get("arrival"))
        dep_hm = parse_hms(st.get("dep") or st.get("departure"))
        try:
            day_num = int(st.get("day")) if st.get("day") not in (None, "") else None
        except (TypeError, ValueError):
            day_num = None
        if day_num is not None and day_num < 1:
            day_num = None

        try:
            dist_val = float(st.get("distance_km")) if st.get("distance_km") not in (None, "") else None
        except (TypeError, ValueError):
            dist_val = None
        if dist_val is not None and dist_val >= running_km:
            running_km = dist_val

        if i == 0:
            resolved.append({
                "code": code,
                "name": name,
                "day": 1,
                "rel_arr": None,
                "rel_dep": 0,
                "distance_km": 0.0 if dist_val is None else round(running_km, 1),
                "untimed": False,
            })
            continue

        if arr_hm is None and dep_hm is None:
            resolved.append({
                "code": code,
                "name": name,
                "day": None,
                "rel_arr": None,
                "rel_dep": None,
                "distance_km": None if dist_val is None else round(running_km, 1),
                "untimed": True,
            })
            continue

        if i == last_idx:
            hm = arr_hm if arr_hm is not None else dep_hm
            assert hm is not None
            base_day = (day_num - 1) if day_num is not None else (prev_abs // 1440)
            arr_abs = base_day * 1440 + hm
            guard = 0
            while arr_abs < prev_abs and guard < 4:
                arr_abs += 1440
                guard += 1
            rel_arr = max(0, arr_abs - origin_abs)
            stop_day = 1 + (origin_clock + rel_arr) // 1440
            prev_abs = arr_abs
            resolved.append({
                "code": code,
                "name": name,
                "day": stop_day,
                "rel_arr": rel_arr,
                "rel_dep": None,
                "distance_km": None if dist_val is None else round(running_km, 1),
                "untimed": False,
            })
            continue

        # Intermediate timed stop: `day_num` in NTES is the departure day.
        if dep_hm is not None:
            dep_day_idx = (day_num - 1) if day_num is not None else (prev_abs // 1440)
            dep_abs = dep_day_idx * 1440 + dep_hm
            if arr_hm is not None:
                arr_day_idx = dep_day_idx - 1 if arr_hm > dep_hm else dep_day_idx
                arr_abs = max(0, arr_day_idx) * 1440 + arr_hm
                guard = 0
                while arr_abs < prev_abs and guard < 4:
                    arr_abs += 1440
                    dep_abs += 1440
                    guard += 1
                if dep_abs < arr_abs:
                    dep_abs = arr_abs + ((dep_hm - arr_hm) % 1440)
            else:
                guard = 0
                while dep_abs < prev_abs and guard < 4:
                    dep_abs += 1440
                    guard += 1
                arr_abs = dep_abs
        else:
            assert arr_hm is not None
            arr_day_idx = (day_num - 1) if day_num is not None else (prev_abs // 1440)
            arr_abs = arr_day_idx * 1440 + arr_hm
            guard = 0
            while arr_abs < prev_abs and guard < 4:
                arr_abs += 1440
                guard += 1
            dep_abs = arr_abs

        rel_arr = max(0, arr_abs - origin_abs)
        rel_dep = max(rel_arr, dep_abs - origin_abs)
        stop_day = 1 + (origin_clock + rel_arr) // 1440
        prev_abs = dep_abs
        resolved.append({
            "code": code,
            "name": name,
            "day": stop_day,
            "rel_arr": rel_arr,
            "rel_dep": rel_dep,
            "distance_km": None if dist_val is None else round(running_km, 1),
            "untimed": False,
        })

    # Deduplicate consecutive identical station codes while preserving terminus arrival/origin departure.
    deduped: List[dict] = []
    for st in resolved:
        if deduped and deduped[-1]["code"] == st["code"] and not st["untimed"] and not deduped[-1]["untimed"]:
            if st["rel_dep"] is not None:
                deduped[-1]["rel_dep"] = st["rel_dep"]
            elif deduped[-1]["rel_arr"] is None:
                deduped[-1]["rel_arr"] = st["rel_arr"]
            if st["distance_km"] is not None:
                deduped[-1]["distance_km"] = st["distance_km"]
            continue
        deduped.append(st)

    timed = [s for s in deduped if not s["untimed"]]
    if len(timed) < 2:
        return None
    # Ensure origin has rel_arr=None, rel_dep=0 and terminus has rel_dep=None.
    timed[0]["rel_arr"] = None
    timed[0]["rel_dep"] = 0
    if timed[-1]["rel_arr"] is None:
        timed[-1]["rel_arr"] = timed[-1]["rel_dep"] or 0
    timed[-1]["rel_dep"] = None
    return origin_clock, deduped


def load_fallback_db(db_path: Path, overlay_sql: Optional[Path] = None):
    """
    Load stations, rail-corridor adjacency graph, and verified overlay routes (15126, 12791)
    from an existing RailTrace SQLite database.
    """
    with tempfile.TemporaryDirectory() as tmpdir:
        work_db = Path(tmpdir) / "fallback.db"
        with sqlite3.connect(f"file:{db_path}?mode=ro", uri=True) as src, sqlite3.connect(work_db) as conn:
            src.backup(conn)
            base_ver_row = conn.execute("SELECT value FROM meta WHERE key='db_version'").fetchone()
            base_ver = base_ver_row[0] if base_ver_row else ""
            if overlay_sql and overlay_sql.exists() and base_ver == "2026.12.2":
                conn.executescript(overlay_sql.read_text(encoding="utf-8"))
                conn.commit()

            stations: Dict[str, dict] = {}
            for code, name, lat, lng, state, zone in conn.execute(
                "SELECT station_code, name, lat, lng, state, zone FROM stations"
            ):
                c_code, c_name = canonical_station(code, name)
                if not c_code:
                    continue
                la = float(lat) if valid_india_coord(lat, lng) else None
                lo = float(lng) if valid_india_coord(lat, lng) else None
                existing = stations.get(c_code)
                if existing is None or (existing["lat"] is None and la is not None):
                    stations[c_code] = {
                        "code": c_code,
                        "name": c_name if code in CANONICAL_STATIONS else (" ".join(str(name or c_code).split())),
                        "lat": la,
                        "lng": lo,
                        "state": state or "",
                        "zone": zone or "",
                    }

            # Build rail adjacency graph between consecutive geocoded stops along existing routes.
            adj: Dict[str, Dict[str, float]] = {}
            cur = conn.execute("SELECT train_no, station_code FROM train_stops ORDER BY train_no, stop_seq")
            prev_tno = None
            prev_code = None
            for tno, raw_sc in cur:
                sc = canonical_station_code(raw_sc)
                if tno == prev_tno and prev_code and sc and sc != prev_code:
                    sa = stations.get(prev_code)
                    sb = stations.get(sc)
                    if sa and sb and sa["lat"] is not None and sb["lat"] is not None:
                        d = haversine_km(sa["lat"], sa["lng"], sb["lat"], sb["lng"])
                        if 0.1 <= d <= 45.0:
                            da = adj.setdefault(prev_code, {})
                            if d < da.get(sc, 1e9):
                                da[sc] = d
                            db_map = adj.setdefault(sc, {})
                            if d < db_map.get(prev_code, 1e9):
                                db_map[prev_code] = d
                prev_tno = tno
                prev_code = sc

            # Extract verified overlay trains (15126, 12791) with their exact geometry nodes.
            verified_trains: Dict[str, dict] = {}
            for v_no in ("15126", "12791"):
                trow = conn.execute(
                    "SELECT train_no, name, type, from_code, from_name, to_code, to_name, zone, "
                    "distance_km, duration_min, dep_clock, arr_clock, n_stops "
                    "FROM trains WHERE train_no=?",
                    (v_no,),
                ).fetchone()
                if not trow:
                    continue
                srows = conn.execute(
                    "SELECT stop_seq, station_code, day, arr_min, dep_min, distance_km "
                    "FROM train_stops WHERE train_no=? ORDER BY stop_seq",
                    (v_no,),
                ).fetchall()
                if len(srows) >= 2:
                    verified_trains[v_no] = {
                        "train": trow,
                        "stops": srows,
                    }

            train_zones: Dict[str, str] = {
                str(tno): (zone or "")
                for tno, zone in conn.execute("SELECT train_no, zone FROM trains")
                if zone
            }

    return stations, adj, verified_trains, train_zones


import tempfile  # placed near top-level helpers


def shortest_rail_corridor(
    adj: Dict[str, Dict[str, float]],
    start: str,
    goal: str,
    max_km: float,
    max_hops: int = 65,
) -> Optional[Tuple[List[str], float]]:
    """Bounded Dijkstra on the station adjacency graph. Returns ([intermediate_codes...], total_km)."""
    if start == goal or start not in adj or goal not in adj:
        return None
    dist = {start: 0.0}
    hops = {start: 0}
    parent: Dict[str, str] = {}
    pq: List[Tuple[float, str]] = [(0.0, start)]
    while pq:
        d_u, u = heapq.heappop(pq)
        if u == goal:
            path = []
            cur = goal
            while cur != start:
                cur = parent[cur]
                if cur != start:
                    path.append(cur)
            path.reverse()
            return path, d_u
        if d_u > dist.get(u, 1e18):
            continue
        hu = hops[u]
        if hu >= max_hops:
            continue
        for v, w in adj[u].items():
            nd = d_u + w
            if nd > max_km:
                continue
            if nd < dist.get(v, 1e18):
                dist[v] = nd
                hops[v] = hu + 1
                parent[v] = u
                heapq.heappush(pq, (nd, v))
    return None


def sanitize_outlier_station_coords(
    stations: Dict[str, dict],
    trains_stops: List[List[dict]],
    protected_codes: set,
) -> int:
    """
    Detect OSM name-collision geocoding outliers (e.g. a suburban station matched to a same-named
    town 1,000 km away) by checking whether a newly added station spikes >250 km away from BOTH
    of its immediate route neighbors while those neighbors are close to each other.
    """
    bad_votes: Dict[str, int] = {}
    good_votes: Dict[str, int] = {}
    for stops in trains_stops:
        pts = []
        for s in stops:
            code = s["code"]
            st = stations.get(code)
            if st and st["lat"] is not None and st["lng"] is not None:
                pts.append((code, st["lat"], st["lng"]))
        for i in range(1, len(pts) - 1):
            c_prev, la_p, lo_p = pts[i - 1]
            c_cur, la_c, lo_c = pts[i]
            c_next, la_n, lo_n = pts[i + 1]
            if c_cur in protected_codes:
                continue
            d_prev = haversine_km(la_p, lo_p, la_c, lo_c)
            d_next = haversine_km(la_c, lo_c, la_n, lo_n)
            d_span = haversine_km(la_p, lo_p, la_n, lo_n)
            if d_prev > 250.0 and d_next > 250.0 and (d_prev + d_next) > max(400.0, 3.5 * d_span):
                bad_votes[c_cur] = bad_votes.get(c_cur, 0) + 1
            else:
                good_votes[c_cur] = good_votes.get(c_cur, 0) + 1

    nulled = 0
    for code, bad in bad_votes.items():
        if bad > good_votes.get(code, 0):
            stations[code]["lat"] = None
            stations[code]["lng"] = None
            nulled += 1
    return nulled


def assign_stop_distances(stops: List[dict], stations: Dict[str, dict], official_km: float) -> Tuple[List[float], float]:
    """Ensure monotonically non-decreasing cumulative distances for all stops (timed + untimed)."""
    has_all_timed = all(s.get("distance_km") is not None for s in stops if not s.get("untimed"))
    if has_all_timed and (stops[-1].get("distance_km") or 0.0) > 0:
        # Anchor on timed-stop distances and interpolate any untimed geometry stops in between.
        dists = [0.0] * len(stops)
        timed_idxs = [i for i, s in enumerate(stops) if not s.get("untimed")]
        prev_d = 0.0
        for idx in timed_idxs:
            d = max(prev_d, float(stops[idx]["distance_km"] or 0.0))
            dists[idx] = d
            prev_d = d
        for a_pos, b_pos in zip(timed_idxs, timed_idxs[1:]):
            if b_pos - a_pos <= 1:
                continue
            d_a = dists[a_pos]
            d_b = dists[b_pos]
            seg_cum = [0.0]
            for k in range(a_pos, b_pos):
                sa = stations.get(stops[k]["code"])
                sb = stations.get(stops[k + 1]["code"])
                if sa and sb and sa["lat"] is not None and sb["lat"] is not None:
                    seg_cum.append(seg_cum[-1] + haversine_km(sa["lat"], sa["lng"], sb["lat"], sb["lng"]))
                else:
                    seg_cum.append(seg_cum[-1] + 1.0)
            tot = seg_cum[-1] or 1.0
            for offset in range(1, b_pos - a_pos):
                dists[a_pos + offset] = round(d_a + (d_b - d_a) * (seg_cum[offset] / tot), 1)
        total = max(dists[-1], float(official_km or 0.0))
        if total > dists[-1] and dists[-1] > 0:
            scale = total / dists[-1]
            dists = [round(d * scale, 1) for d in dists]
        return dists, round(max(dists[-1], total), 1)

    # Fallback: haversine cumulative scaled to official_km.
    cum = []
    prev_pt = None
    acc = 0.0
    for s in stops:
        st = stations.get(s["code"])
        pt = (st["lat"], st["lng"]) if st and st["lat"] is not None else None
        if pt is not None and prev_pt is not None:
            acc += haversine_km(prev_pt[0], prev_pt[1], pt[0], pt[1])
            prev_pt = pt
        elif pt is not None:
            prev_pt = pt
        cum.append(acc)
    raw_total = cum[-1]
    if official_km > 0 and raw_total > 1.0:
        scale = official_km / raw_total
        return [round(c * scale, 1) for c in cum], round(float(official_km), 1)
    total = official_km if official_km > 0 else raw_total
    return [round(c, 1) for c in cum], round(float(total), 1)


def enrich_with_corridor_geometry(
    stops: List[dict],
    stations: Dict[str, dict],
    adj: Dict[str, Dict[str, float]],
    cache: Dict[Tuple[str, str], Optional[List[str]]],
) -> List[dict]:
    """Insert untimed intermediate passing stations along known rail tracks between halts."""
    if not adj or len(stops) < 2:
        return stops
    existing_codes = {s["code"] for s in stops}
    out: List[dict] = [stops[0]]
    for prev_s, next_s in zip(stops, stops[1:]):
        a = prev_s["code"]
        b = next_s["code"]
        if not prev_s.get("untimed") and not next_s.get("untimed") and a != b:
            sa = stations.get(a)
            sb = stations.get(b)
            if sa and sb and sa["lat"] is not None and sb["lat"] is not None:
                chord_km = haversine_km(sa["lat"], sa["lng"], sb["lat"], sb["lng"])
                if 6.0 <= chord_km <= 450.0:
                    key = (a, b)
                    if key not in cache:
                        res = shortest_rail_corridor(adj, a, b, max_km=chord_km * 1.42 + 12.0)
                        cache[key] = res[0] if res and res[0] else None
                    mids = cache[key]
                    if mids:
                        for mc in mids:
                            if mc not in existing_codes:
                                mst = stations.get(mc)
                                out.append({
                                    "code": mc,
                                    "name": mst["name"] if mst else mc,
                                    "day": None,
                                    "rel_arr": None,
                                    "rel_dep": None,
                                    "distance_km": None,
                                    "untimed": True,
                                })
        out.append(next_s)
    return out


def load_from_railpull_dir(rp_dir: Path):
    """Load stations and raw train records from railpull's data/out/ folder."""
    stations: Dict[str, dict] = {}
    st_csv = rp_dir / "stations.csv"
    if st_csv.exists():
        with st_csv.open("r", encoding="utf-8", newline="") as fh:
            for row in csv.DictReader(fh):
                code, name = canonical_station(row.get("code", ""), row.get("name", ""))
                if not code:
                    continue
                lat = row.get("lat")
                lon = row.get("lon") or row.get("lng")
                la = float(lat) if lat not in (None, "") and valid_india_coord(lat, lon) else None
                lo = float(lon) if lon not in (None, "") and valid_india_coord(lat, lon) else None
                stations[code] = {"code": code, "name": name, "lat": la, "lng": lo, "state": "", "zone": ""}

    records = []
    jsonl_path = rp_dir / "schedules.jsonl"
    if jsonl_path.exists():
        with jsonl_path.open("r", encoding="utf-8") as fh:
            for line in fh:
                line = line.strip()
                if not line:
                    continue
                obj = json.loads(line)
                tno = str(obj.get("number") or "").strip()
                tname = " ".join(str(obj.get("name") or "").split())
                raw_type = obj.get("type") or obj.get("type_label") or ""
                mapped_type = map_train_type(raw_type, tname, tno)
                if not tno or mapped_type is None:
                    continue
                res = resolve_railpull_stops(obj.get("stops") or [])
                if res is None:
                    continue
                origin_clock, stops = res
                for s in stops:
                    if s["code"] not in stations:
                        stations[s["code"]] = {
                            "code": s["code"], "name": s["name"], "lat": None, "lng": None, "state": "", "zone": ""
                        }
                try:
                    official_km = float(obj.get("distance_km") or 0.0)
                except (TypeError, ValueError):
                    official_km = 0.0
                records.append({
                    "train_no": tno,
                    "name": tname or tno,
                    "type": mapped_type,
                    "run_days": parse_runs_days_mask(obj.get("runs_days")),
                    "official_km": official_km,
                    "origin_clock": origin_clock,
                    "stops": stops,
                })
        return stations, records

    # CSV mode: trains.csv + stops.csv
    trains_csv = rp_dir / "trains.csv"
    stops_csv = rp_dir / "stops.csv"
    if not trains_csv.exists() or not stops_csv.exists():
        raise FileNotFoundError(f"Expected schedules.jsonl or trains.csv+stops.csv in {rp_dir}")

    stops_by_train: Dict[str, List[dict]] = {}
    with stops_csv.open("r", encoding="utf-8", newline="") as fh:
        for row in csv.DictReader(fh):
            tno = str(row.get("train_number") or "").strip()
            if not tno:
                continue
            stops_by_train.setdefault(tno, []).append(row)

    for rows in stops_by_train.values():
        rows.sort(key=lambda r: int(r.get("seq") or 0))

    with trains_csv.open("r", encoding="utf-8", newline="") as fh:
        for row in csv.DictReader(fh):
            tno = str(row.get("number") or "").strip()
            tname = " ".join(str(row.get("name") or "").split())
            raw_type = row.get("type") or row.get("type_label") or ""
            mapped_type = map_train_type(raw_type, tname, tno)
            if not tno or mapped_type is None:
                continue
            res = resolve_railpull_stops(stops_by_train.get(tno) or [])
            if res is None:
                continue
            origin_clock, stops = res
            for s in stops:
                if s["code"] not in stations:
                    stations[s["code"]] = {
                        "code": s["code"], "name": s["name"], "lat": None, "lng": None, "state": "", "zone": ""
                    }
            try:
                official_km = float(row.get("distance_km") or 0.0)
            except (TypeError, ValueError):
                official_km = 0.0
            records.append({
                "train_no": tno,
                "name": tname or tno,
                "type": mapped_type,
                "run_days": parse_runs_days_mask(row.get("runs_days")),
                "official_km": official_km,
                "origin_clock": origin_clock,
                "stops": stops,
            })

    return stations, records


def load_from_eti2_dir(eti2_dir: Path):
    """Load stations and train records from compiled railpull v2 assets (ETI2)."""
    raw_stations = json.loads((eti2_dir / "stations.json").read_text(encoding="utf-8"))
    raw_meta = json.loads((eti2_dir / "trains-meta.json").read_text(encoding="utf-8"))
    buf = (eti2_dir / "trains.bin").read_bytes()

    magic, n_trains, _n_stops, _ = struct.unpack_from("<4I", buf, 0)
    if magic != 0x45544932:
        raise ValueError(f"Expected ETI2 magic (0x45544932), got 0x{magic:08x}")
    if n_trains != len(raw_meta):
        raise ValueError(f"ETI2 train count {n_trains} != trains-meta.json length {len(raw_meta)}")

    stations: Dict[str, dict] = {}
    idx_to_station: List[Tuple[str, str]] = []
    for st in raw_stations:
        code, name = canonical_station(st.get("c", ""), st.get("n", ""))
        idx_to_station.append((code, name))
        if not code:
            continue
        lat = st.get("y")
        lng = st.get("x")
        la = float(lat) if valid_india_coord(lat, lng) else None
        lo = float(lng) if valid_india_coord(lat, lng) else None
        stations[code] = {
            "code": code,
            "name": name,
            "lat": la,
            "lng": lo,
            "state": st.get("s") or "",
            "zone": "",
        }

    records = []
    offset = 16
    for i in range(n_trains):
        n_st, _cat, days_byte, km, _first_dep, _last_arr, _reserved = struct.unpack_from("<HBB4H", buf, offset)
        offset += 12
        raw_stops = []
        for _ in range(n_st):
            si, arr_abs, dep_abs = struct.unpack_from("<3H", buf, offset)
            offset += 6
            raw_stops.append((si, arr_abs, dep_abs))

        m = raw_meta[i]
        tno = str(m.get("no") or "").strip()
        tname = " ".join(str(m.get("n") or "").split())
        mapped_type = map_train_type(m.get("t"), tname, tno)
        if not tno or mapped_type is None or len(raw_stops) < 2:
            continue

        origin_abs = raw_stops[0][2]
        origin_clock = origin_abs % 1440
        stops: List[dict] = []
        last_k = len(raw_stops) - 1
        for k, (si, arr_abs, dep_abs) in enumerate(raw_stops):
            code, name = idx_to_station[si]
            if not code:
                continue
            if k == 0:
                rel_arr = None
                rel_dep = 0
                day_num = 1
            elif k == last_k:
                rel_arr = max(0, arr_abs - origin_abs)
                rel_dep = None
                day_num = 1 + (origin_clock + rel_arr) // 1440
            else:
                rel_arr = max(0, arr_abs - origin_abs)
                rel_dep = max(rel_arr, dep_abs - origin_abs)
                day_num = 1 + (origin_clock + rel_arr) // 1440
            if stops and stops[-1]["code"] == code:
                if rel_dep is not None:
                    stops[-1]["rel_dep"] = rel_dep
                continue
            stops.append({
                "code": code,
                "name": name,
                "day": day_num,
                "rel_arr": rel_arr,
                "rel_dep": rel_dep,
                "distance_km": None,
                "untimed": False,
            })

        if len(stops) < 2:
            continue
        stops[-1]["rel_dep"] = None
        if stops[-1]["rel_arr"] is None:
            continue

        records.append({
            "train_no": tno,
            "name": tname or tno,
            "type": mapped_type,
            "run_days": eti2_days_to_iso_mask(days_byte),
            "official_km": float(km),
            "origin_clock": origin_clock,
            "stops": stops,
        })

    return stations, records


def convert_and_write(
    out_dir: Path,
    railpull_dir: Optional[Path] = None,
    eti2_dir: Optional[Path] = None,
    fallback_db: Optional[Path] = None,
    overlay_sql: Optional[Path] = None,
    enrich_geometry: bool = True,
) -> dict:
    if bool(railpull_dir) == bool(eti2_dir):
        raise ValueError("Specify exactly one of --railpull-dir or --eti2-dir")

    if railpull_dir:
        src_stations, records = load_from_railpull_dir(railpull_dir)
        source_label = "NTES via railpull"
    else:
        assert eti2_dir is not None
        src_stations, records = load_from_eti2_dir(eti2_dir)
        source_label = "NTES via railpull (ETI2)"

    fb_stations: Dict[str, dict] = {}
    adj: Dict[str, Dict[str, float]] = {}
    verified_trains: Dict[str, dict] = {}
    train_zones: Dict[str, str] = {}
    if fallback_db and fallback_db.exists():
        fb_stations, adj, verified_trains, train_zones = load_fallback_db(fallback_db, overlay_sql)

    # Merge stations: prefer verified fallback coordinates/state/zone where present; add all new stations.
    merged_stations: Dict[str, dict] = dict(fb_stations)
    protected_codes = {c for c, s in fb_stations.items() if s["lat"] is not None}
    for code, st in src_stations.items():
        if code in merged_stations:
            cur = merged_stations[code]
            if cur["lat"] is None and st["lat"] is not None:
                cur["lat"] = st["lat"]
                cur["lng"] = st["lng"]
            if not cur["state"] and st.get("state"):
                cur["state"] = st["state"]
            if not cur["name"] or cur["name"] == code:
                cur["name"] = st["name"]
        else:
            merged_stations[code] = dict(st)

    outliers_nulled = sanitize_outlier_station_coords(
        merged_stations, [r["stops"] for r in records], protected_codes
    )

    corridor_cache: Dict[Tuple[str, str], Optional[List[str]]] = {}
    train_features = []
    schedule_rows = []
    seq_id = 1
    by_train_no = {r["train_no"]: r for r in records}

    # Apply verified 2026.12.3 routes (e.g. 15126 PNBE->BNRS, 12791 SC->DNR) while keeping NTES run_days.
    overridden_nos = set()
    for v_no, v_data in verified_trains.items():
        trow = v_data["train"]
        srows = v_data["stops"]
        ntes_rec = by_train_no.get(v_no)
        run_days = ntes_rec["run_days"] if ntes_rec and ntes_rec["run_days"] is not None else DAILY_MASK
        (
            tno, tname, ttype, from_code, from_name, to_code, to_name,
            zone, dist_km, dur_min, dep_clock, arr_clock, n_stops,
        ) = trow
        train_features.append({
            "type": "Feature",
            "geometry": None,
            "properties": {
                "number": tno,
                "name": tname,
                "type": ttype,
                "from_station_code": from_code,
                "from_station_name": from_name,
                "to_station_code": to_code,
                "to_station_name": to_name,
                "zone": zone or "",
                "distance": dist_km,
                "duration_min": dur_min,
                "dep_clock": dep_clock,
                "arr_clock": arr_clock,
                "n_stops": n_stops,
                "run_days": run_days,
                "departure": fmt_hm(dep_clock),
            },
        })
        for _stop_seq, sc, day, arr_min, dep_min, d_km in srows:
            schedule_rows.append({
                "id": seq_id,
                "train_number": tno,
                "station_code": sc,
                "day": day,
                "rel_arr": arr_min,
                "rel_dep": dep_min,
                "distance_km": d_km,
                "untimed": arr_min is None and dep_min is None,
                "precomputed": True,
            })
            seq_id += 1
        overridden_nos.add(v_no)

    for rec in sorted(records, key=lambda r: r["train_no"]):
        tno = rec["train_no"]
        if tno in overridden_nos:
            continue
        stops = rec["stops"]
        if enrich_geometry and adj:
            stops = enrich_with_corridor_geometry(stops, merged_stations, adj, corridor_cache)
        dists, total_km = assign_stop_distances(stops, merged_stations, rec["official_km"])

        timed_stops = [s for s in stops if not s.get("untimed")]
        if len(timed_stops) < 2:
            continue

        origin_clock = int(rec["origin_clock"]) % 1440
        last_arr_rel = int(timed_stops[-1]["rel_arr"] or 0)
        arr_clock = (origin_clock + last_arr_rel) % 1440
        duration_min = max(1, last_arr_rel)
        from_code = timed_stops[0]["code"]
        to_code = timed_stops[-1]["code"]
        from_st = merged_stations.get(from_code)
        to_st = merged_stations.get(to_code)
        from_name = (from_st["name"] if from_st else timed_stops[0]["name"]) or from_code
        to_name = (to_st["name"] if to_st else timed_stops[-1]["name"]) or to_code
        zone = train_zones.get(tno) or (from_st["zone"] if from_st and from_st["zone"] else "")

        train_features.append({
            "type": "Feature",
            "geometry": None,
            "properties": {
                "number": tno,
                "name": rec["name"],
                "type": rec["type"],
                "from_station_code": from_code,
                "from_station_name": from_name,
                "to_station_code": to_code,
                "to_station_name": to_name,
                "zone": zone,
                "distance": total_km,
                "duration_min": duration_min,
                "dep_clock": origin_clock,
                "arr_clock": arr_clock,
                "n_stops": len(timed_stops),
                "run_days": rec["run_days"],
                "departure": fmt_hm(origin_clock),
            },
        })

        for stop, d_km in zip(stops, dists):
            schedule_rows.append({
                "id": seq_id,
                "train_number": tno,
                "station_code": stop["code"],
                "day": stop["day"],
                "rel_arr": stop["rel_arr"],
                "rel_dep": stop["rel_dep"],
                "distance_km": d_km,
                "untimed": bool(stop.get("untimed")),
                "precomputed": True,
            })
            seq_id += 1

    station_features = []
    for code in sorted(merged_stations):
        st = merged_stations[code]
        geom = (
            {"type": "Point", "coordinates": [st["lng"], st["lat"]]}
            if st["lat"] is not None and st["lng"] is not None
            else None
        )
        station_features.append({
            "type": "Feature",
            "geometry": geom,
            "properties": {
                "code": st["code"],
                "name": st["name"],
                "state": st.get("state") or "",
                "zone": st.get("zone") or "",
            },
        })

    out_dir.mkdir(parents=True, exist_ok=True)
    (out_dir / "stations.json").write_text(
        json.dumps({"type": "FeatureCollection", "features": station_features}, ensure_ascii=False),
        encoding="utf-8",
    )
    (out_dir / "trains.json").write_text(
        json.dumps(
            {"type": "FeatureCollection", "source": source_label, "features": train_features},
            ensure_ascii=False,
        ),
        encoding="utf-8",
    )
    (out_dir / "schedules.json").write_text(
        json.dumps(schedule_rows, ensure_ascii=False),
        encoding="utf-8",
    )

    geocoded_stations = sum(1 for s in merged_stations.values() if s["lat"] is not None)
    timed_total = sum(1 for r in schedule_rows if not r["untimed"])
    summary = {
        "source": source_label,
        "trains": len(train_features),
        "stations": len(merged_stations),
        "geocoded_stations": geocoded_stations,
        "total_stop_rows": len(schedule_rows),
        "timed_halt_rows": timed_total,
        "geometry_only_rows": len(schedule_rows) - timed_total,
        "outliers_nulled": outliers_nulled,
    }
    return summary


def main():
    ap = argparse.ArgumentParser(description="Convert railpull / ETI2 NTES data for tools/build_db.py")
    src = ap.add_mutually_exclusive_group(required=True)
    src.add_argument("--railpull-dir", type=Path, help="Path to railpull data/out directory")
    src.add_argument("--eti2-dir", type=Path, help="Path to compiled ETI2 directory (trains.bin, trains-meta.json, stations.json)")
    ap.add_argument("--fallback-db", type=Path, default=None, help="Existing rail.db for fallback coords, zones & corridors")
    ap.add_argument("--overlay-sql", type=Path, default=None, help="Optional SQL overlay to apply to --fallback-db first")
    ap.add_argument("--no-enrich-geometry", action="store_true", help="Disable splicing untimed passing-station geometry")
    ap.add_argument("--out-dir", type=Path, required=True, help="Output directory for stations.json, trains.json, schedules.json")
    args = ap.parse_args()

    summary = convert_and_write(
        out_dir=args.out_dir,
        railpull_dir=args.railpull_dir,
        eti2_dir=args.eti2_dir,
        fallback_db=args.fallback_db,
        overlay_sql=args.overlay_sql,
        enrich_geometry=not args.no_enrich_geometry,
    )
    print(json.dumps(summary, indent=2))


if __name__ == "__main__":
    main()
