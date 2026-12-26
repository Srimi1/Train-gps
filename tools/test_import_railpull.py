#!/usr/bin/env python3
"""
Unit and integration tests for tools/import_railpull.py and tools/build_db.py.

Run: python3 tools/test_import_railpull.py
"""
import json
import sqlite3
import struct
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))

import import_railpull as irp  # noqa: E402


class TestImportRailpull(unittest.TestCase):
    def test_type_mapping_and_parcel_exclusion(self):
        self.assertEqual(irp.map_train_type("VNDB", "NDLS SVDK VANDE BHARAT", "22439"), "VB")
        self.assertEqual(irp.map_train_type("VNDS", "Vande Bharat Sleeper", "22999"), "VBS")
        self.assertEqual(irp.map_train_type("VNDM", "Namo Bharat Rapid Rail", "94801"), "NaMo")
        self.assertEqual(irp.map_train_type("Vande Bharat Metro", "Namo Bharat", "94802"), "NaMo")
        self.assertEqual(irp.map_train_type("AMTB", "Darbhanga Amrit Bharat", "15557"), "AB")
        self.assertEqual(irp.map_train_type("SUF", "Karnataka SF", "12627"), "SF")
        self.assertEqual(irp.map_train_type("MEX", "Doon Express", "13010"), "Exp")
        self.assertEqual(irp.map_train_type("DRNT", "Sealdah Duronto", "12259"), "Drnt")
        self.assertEqual(irp.map_train_type("GBR", "Garib Rath", "12909"), "GR")
        self.assertEqual(irp.map_train_type("SUB", "EMU Local", "37211"), "Sub")

        # Parcel services must be dropped (return None)
        self.assertIsNone(irp.map_train_type("PEXP", "SGTY-AJNI PARCEL", "00112"))
        self.assertIsNone(irp.map_train_type("Parcel Express", "PARCEL SPL", "00901"))
        self.assertIsNone(irp.map_train_type("Premium Express", "KKF-SGTY RAPID CARGO", "00907"))
        self.assertIsNone(irp.map_train_type("Premium Express", "RU-NZM", "00761"))

    def test_run_days_masks_and_eti2_rotation(self):
        self.assertEqual(irp.parse_runs_days_mask("Daily"), 127)
        self.assertEqual(irp.parse_runs_days_mask("Mon,Wed,Fri"), 1 | 4 | 16)
        self.assertEqual(irp.parse_runs_days_mask("Sun"), 64)
        self.assertEqual(irp.parse_runs_days_mask("Mon,Tue,Thu,Fri,Sat,Sun"), 127 - 4)
        self.assertIsNone(irp.parse_runs_days_mask("Unknown"))
        self.assertIsNone(irp.parse_runs_days_mask(""))

        # ETI2 mask uses JS getUTCDay(): bit0=Sun .. bit6=Sat.
        # 0x77 = 0b1110111 = Sun,Mon,Tue,Thu,Fri,Sat (no Wed=bit3).
        # In RailTrace ISO mask (Mon=1..Sun=64), Wed=4, so expected = 127 - 4 = 123.
        self.assertEqual(irp.eti2_days_to_iso_mask(0x77), 123)
        self.assertEqual(irp.eti2_days_to_iso_mask(0x7F), 127)
        self.assertEqual(irp.eti2_days_to_iso_mask(0x01), 64)  # Sunday only
        self.assertEqual(irp.eti2_days_to_iso_mask(0x02), 1)   # Monday only
        self.assertIsNone(irp.eti2_days_to_iso_mask(0x00))

    def test_midnight_crossing_departure_day_semantics(self):
        # Origin departs Day 1 at 22:00 (1320).
        # Stop 2 arrives at 23:55 and departs at 00:05; NTES lists Day=2 (the departure day).
        # Stop 3 arrives Day 2 at 06:30.
        raw_stops = [
            {"code": "NDLS", "name": "New Delhi", "day": 1, "arr": "", "dep": "22:00", "distance_km": 0},
            {"code": "MGS", "name": "Mughal Sarai", "day": 2, "arr": "23:55", "dep": "00:05", "distance_km": 115},
            {"code": "ALD", "name": "Allahabad", "day": 2, "arr": "06:30", "dep": "", "distance_km": 420},
        ]
        res = irp.resolve_railpull_stops(raw_stops)
        self.assertIsNotNone(res)
        origin_clock, stops = res
        self.assertEqual(origin_clock, 22 * 60)
        self.assertEqual([s["code"] for s in stops], ["NDLS", "DDU", "PRYJ"])

        # Origin: arr=None, dep=0
        self.assertIsNone(stops[0]["rel_arr"])
        self.assertEqual(stops[0]["rel_dep"], 0)
        self.assertEqual(stops[0]["day"], 1)

        # Stop 2: 23:55 on Day 1 is +115 min; 00:05 on Day 2 is +125 min (NOT +1555 min!)
        self.assertEqual(stops[1]["rel_arr"], 115)
        self.assertEqual(stops[1]["rel_dep"], 125)
        self.assertEqual(stops[1]["day"], 1)

        # Stop 3: 06:30 on Day 2 is +510 min, dep=None at terminus
        self.assertEqual(stops[2]["rel_arr"], 510)
        self.assertIsNone(stops[2]["rel_dep"])
        self.assertEqual(stops[2]["day"], 2)

    def test_end_to_end_csv_fallback_and_tower_reuse(self):
        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            old_db = tmp_path / "old_rail.db"
            conn = sqlite3.connect(old_db)
            conn.executescript(
                """
                CREATE TABLE meta(key TEXT PRIMARY KEY, value TEXT) WITHOUT ROWID;
                CREATE TABLE stations(station_code TEXT PRIMARY KEY, name TEXT, lat REAL, lng REAL, state TEXT, zone TEXT) WITHOUT ROWID;
                CREATE TABLE trains(train_no TEXT PRIMARY KEY, name TEXT, type TEXT, from_code TEXT, from_name TEXT,
                    to_code TEXT, to_name TEXT, zone TEXT, distance_km REAL, duration_min INTEGER,
                    dep_clock INTEGER, arr_clock INTEGER, n_stops INTEGER) WITHOUT ROWID;
                CREATE TABLE train_stops(train_no TEXT NOT NULL, stop_seq INTEGER NOT NULL, station_code TEXT NOT NULL,
                    day INTEGER, arr_min INTEGER, dep_min INTEGER, distance_km REAL, PRIMARY KEY(train_no, stop_seq)) WITHOUT ROWID;
                CREATE TABLE cell_towers(radio INTEGER NOT NULL, mnc INTEGER NOT NULL, area INTEGER NOT NULL, cell INTEGER NOT NULL,
                    station_code TEXT NOT NULL, dist_m INTEGER NOT NULL, samples INTEGER NOT NULL,
                    PRIMARY KEY(radio, mnc, area, cell)) WITHOUT ROWID;
                INSERT INTO meta VALUES ('db_version', '2026.12.3');
                INSERT INTO stations VALUES ('NDLS', 'NEW DELHI', 28.6429, 77.2191, 'Delhi', 'NR');
                INSERT INTO stations VALUES ('UMB', 'AMBALA CANT JN', 30.3372, 76.8266, 'Haryana', 'NR');
                INSERT INTO stations VALUES ('SVDK', 'S M V D KATRA', 32.9820, 74.9354, 'Jammu & Kashmir', 'NR');
                INSERT INTO stations VALUES ('MGS', 'MUGHAL SARAI', 25.2788, 83.1197, 'Uttar Pradesh', 'ECR');
                INSERT INTO cell_towers VALUES (2, 45, 100, 99901, 'MGS', 420, 15);
                INSERT INTO cell_towers VALUES (2, 45, 101, 99902, 'NDLS', 180, 32);
                """
            )
            conn.commit()
            conn.close()

            rp_dir = tmp_path / "rp_out"
            rp_dir.mkdir()
            (rp_dir / "trains.csv").write_text(
                "number,name,type,type_label,runs_days,source_code,source,dest_code,destination,distance_km,travel_time,num_stops\n"
                "22439,NDLS SVDK VANDE BHARAT,VNDB,Vande Bharat,\"Mon,Tue,Thu,Fri,Sat,Sun\",NDLS,New Delhi,SVDK,Katra,655,08:20,3\n"
                "00112,PARCEL SPL,PEXP,Parcel Express,Daily,NDLS,New Delhi,SVDK,Katra,655,12:00,2\n",
                encoding="utf-8",
            )
            (rp_dir / "stops.csv").write_text(
                "train_number,seq,station_code,station_name,day,arrival,departure,halt_min,distance_km\n"
                "22439,1,NDLS,New Delhi,1,,06:00,0,0\n"
                "22439,2,UMB,Ambala Cant Jn,1,08:10,08:12,2,199\n"
                "22439,3,SVDK,S M V D Katra,1,14:20,,0,655\n"
                "00112,1,NDLS,New Delhi,1,,01:00,0,0\n"
                "00112,2,SVDK,S M V D Katra,1,13:00,,0,655\n",
                encoding="utf-8",
            )
            # Station csv leaves coords blank — fallback DB must supply them.
            (rp_dir / "stations.csv").write_text(
                "code,name,lat,lon\nNDLS,New Delhi,,\nUMB,Ambala Cant Jn,,\nSVDK,S M V D Katra,,\nNEWST,Unmapped Halt,,\n",
                encoding="utf-8",
            )

            norm_dir = tmp_path / "norm"
            summary = irp.convert_and_write(
                out_dir=norm_dir,
                railpull_dir=rp_dir,
                fallback_db=old_db,
                enrich_geometry=True,
            )
            self.assertEqual(summary["trains"], 1)  # 00112 parcel excluded

            out_db = tmp_path / "new_rail.db"
            subprocess.run(
                [
                    sys.executable,
                    str(ROOT / "tools" / "build_db.py"),
                    "--stations", str(norm_dir / "stations.json"),
                    "--trains", str(norm_dir / "trains.json"),
                    "--schedules", str(norm_dir / "schedules.json"),
                    "--reuse-towers-from", str(old_db),
                    "--out", str(out_db),
                ],
                check=True,
                capture_output=True,
                text=True,
            )

            verify = sqlite3.connect(out_db)
            self.assertEqual(verify.execute("PRAGMA integrity_check").fetchone(), ("ok",))
            self.assertEqual(verify.execute("SELECT value FROM meta WHERE key='db_version'").fetchone(), ("2026.12.4",))
            row = verify.execute("SELECT train_no, type, n_stops, run_days FROM trains WHERE train_no='22439'").fetchone()
            self.assertEqual(row, ("22439", "VB", 3, 123))
            self.assertIsNone(verify.execute("SELECT 1 FROM trains WHERE train_no='00112'").fetchone())
            # MGS cell tower remapped to canonical DDU and station exists
            self.assertEqual(
                verify.execute("SELECT station_code FROM cell_towers WHERE cell=99901").fetchone(),
                ("DDU",),
            )
            self.assertIsNotNone(verify.execute("SELECT lat FROM stations WHERE station_code='NDLS'").fetchone()[0])
            self.assertIsNone(verify.execute("SELECT lat FROM stations WHERE station_code='NEWST'").fetchone()[0])
            verify.close()

    def test_eti2_binary_roundtrip(self):
        with tempfile.TemporaryDirectory() as tmp:
            eti_dir = Path(tmp)
            stations = [
                {"c": "NDLS", "n": "New Delhi", "s": "Delhi", "x": 77.2191, "y": 28.6429, "d": 1},
                {"c": "SVDK", "n": "Katra", "s": "JK", "x": 74.9354, "y": 32.9820, "d": 1},
            ]
            meta = [{"no": "22439", "n": "VANDE BHARAT EX", "t": "Vande Bharat"}]
            (eti_dir / "stations.json").write_text(json.dumps(stations), encoding="utf-8")
            (eti_dir / "trains-meta.json").write_text(json.dumps(meta), encoding="utf-8")
            buf = bytearray()
            buf += struct.pack("<4I", 0x45544932, 1, 2, 0)
            buf += struct.pack("<HBB4H", 2, 0, 0x77, 655, 360, 860, 0)
            buf += struct.pack("<3H", 0, 360, 360)
            buf += struct.pack("<3H", 1, 860, 860)
            (eti_dir / "trains.bin").write_bytes(bytes(buf))

            st_map, recs = irp.load_from_eti2_dir(eti_dir)
            self.assertEqual(len(recs), 1)
            self.assertEqual(recs[0]["train_no"], "22439")
            self.assertEqual(recs[0]["type"], "VB")
            self.assertEqual(recs[0]["run_days"], 123)
            self.assertIsNone(recs[0]["stops"][0]["rel_arr"])
            self.assertEqual(recs[0]["stops"][0]["rel_dep"], 0)
            self.assertEqual(recs[0]["stops"][1]["rel_arr"], 500)
            self.assertIsNone(recs[0]["stops"][1]["rel_dep"])


if __name__ == "__main__":
    unittest.main()
