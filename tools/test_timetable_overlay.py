"""Regression test the exact APK overlay against the actual bundled base asset.

Run: python3 tools/test_timetable_overlay.py
"""
import sqlite3
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DB = ROOT / "app/src/main/assets/db/rail.db"
OVERLAY = ROOT / "app/src/main/assets/db/timetable-overlay-2026.12.3.sql"

with tempfile.TemporaryDirectory() as directory:
    temp = Path(directory) / "rail.db"
    with sqlite3.connect(f"file:{DB}?mode=ro", uri=True) as old, sqlite3.connect(temp) as db:
        old.backup(db)
        db.executescript(OVERLAY.read_text())
        assert db.execute("PRAGMA quick_check").fetchone() == ("ok",)
        assert db.execute("SELECT value FROM meta WHERE key='db_version'").fetchone() == ("2026.12.3",)
        assert db.execute("SELECT from_code,to_code,dep_clock,arr_clock,duration_min,n_stops FROM trains WHERE train_no='15126'").fetchone() == ("PNBE", "BNRS", 1000, 1345, 345, 11)
        assert db.execute("SELECT from_code,to_code,dep_clock,arr_clock,duration_min,n_stops FROM trains WHERE train_no='12791'").fetchone() == ("SC", "DNR", 565, 1095, 1970, 29)
        for train, count in [("15126", 11), ("12791", 29)]:
            rows = db.execute("""SELECT stop_seq,station_code,arr_min,dep_min,distance_km
                              FROM train_stops WHERE train_no=? ORDER BY stop_seq""", (train,)).fetchall()
            actual = [row for row in rows if row[2] is not None or row[3] is not None]
            assert len(actual) == count
            assert len(rows) > count  # retained geometry-only nodes
            assert all(a[4] <= b[4] for a, b in zip(rows, rows[1:]))
            assert all((a[3] if a[3] is not None else a[2]) <= (b[2] if b[2] is not None else b[3]) for a,b in zip(actual,actual[1:]))
        # Same station-to-station query semantics as repository: non-call endpoints excluded.
        sql = """SELECT a.dep_min,b.arr_min FROM train_stops a JOIN train_stops b
                 ON a.train_no=b.train_no AND a.stop_seq<b.stop_seq
                 WHERE a.train_no=? AND a.station_code=? AND b.station_code=?
                 AND (a.arr_min IS NOT NULL OR a.dep_min IS NOT NULL)
                 AND (b.arr_min IS NOT NULL OR b.dep_min IS NOT NULL)"""
        assert db.execute(sql,("15126","PNBE","BNRS")).fetchone() == (0,345)
        assert db.execute(sql,("15126","DNR","BNRS")).fetchone() is None
        assert db.execute(sql,("12791","BSB","DNR")).fetchone() == (1690,1970)
        for new, oldcode in [("BNRS","MUV"),("DDU","MGS"),("PRYJ","ALD"),("PRRB","ALY")]:
            assert db.execute("SELECT lat,lng FROM stations WHERE station_code=?",(new,)).fetchone() == old.execute("SELECT lat,lng FROM stations WHERE station_code=?",(oldcode,)).fetchone()
            assert db.execute("SELECT station_code FROM stations WHERE station_code=?",(oldcode,)).fetchone() is None
            assert db.execute("SELECT 1 FROM train_stops WHERE station_code=? LIMIT 1",(oldcode,)).fetchone() is None
            assert db.execute("SELECT 1 FROM cell_towers WHERE station_code=? LIMIT 1",(oldcode,)).fetchone() is None
        assert db.execute("SELECT COUNT(*) FROM train_stops s LEFT JOIN stations st ON st.station_code=s.station_code WHERE s.train_no='15126' AND (st.lat IS NULL OR st.lng IS NULL)").fetchone() == (0,)
        print("Timetable overlay integrity, timed stops, route ordering, alias coordinates, and both journeys verified.")
