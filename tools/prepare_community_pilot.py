"""Prepare a private RailTrace pilot from the bundled passenger timetable."""

import argparse
import datetime
import hashlib
import json
import os
from pathlib import Path
import re
import sqlite3
import uuid
from zoneinfo import ZoneInfo


def write_private(path, text):
    with os.fdopen(os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600), "w") as output:
        output.write(text)


def main():
    root = Path(__file__).resolve().parent.parent
    ist = ZoneInfo("Asia/Kolkata")
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--train", required=True)
    parser.add_argument("--origin-date", type=datetime.date.fromisoformat, required=True)
    parser.add_argument("--output", type=Path, required=True, help="A new private directory outside Git")
    parser.add_argument("--simulate-now", action="store_true", help="Open a three-hour simulator-only window")
    args = parser.parse_args()
    train = args.train
    if not re.fullmatch(r"[0-9]{5}", train):
        parser.error("Enter a five-digit train number")
    with sqlite3.connect(f"file:{root / 'app/src/main/assets/db/rail.db'}?mode=ro", uri=True) as db:
        version = db.execute("SELECT value FROM meta WHERE key='db_version'").fetchone()[0]
        service = db.execute(
            "SELECT dep_clock, duration_min, run_days FROM trains WHERE train_no=?",
            (train,),
        ).fetchone()
        distance = db.execute(
            "SELECT max(distance_km) FROM train_stops WHERE train_no=?",
            (train,),
        ).fetchone()[0]
    if service is None or distance is None:
        parser.error("This train is missing from the bundled timetable")
    departure_minute, duration, days = service
    if not days or not (days & (1 << args.origin_date.weekday())):
        parser.error("The bundled timetable has no scheduled run on the selected origin date")
    if not 0 <= departure_minute < 1440 or not 1 <= duration <= 10080 or not 0 < distance <= 10000:
        parser.error("This service has no usable pilot timetable")
    if not re.fullmatch(r"[0-9]{4}\.[0-9]{1,2}\.[0-9]{1,8}", version):
        parser.error("Unrecognized database version")
    origin = datetime.datetime.combine(args.origin_date, datetime.time(), ist)
    scheduled_departure = origin + datetime.timedelta(minutes=departure_minute)
    if args.simulate_now:
        opening = datetime.datetime.now(ist)
        closing = opening + datetime.timedelta(hours=3)
    else:
        opening = scheduled_departure - datetime.timedelta(minutes=30)
        closing = scheduled_departure + datetime.timedelta(minutes=duration + 120)
        if closing <= datetime.datetime.now(ist):
            parser.error("This pilot window has already ended. Choose a later journey.")
    trip = f"IN:IR:{train}:{args.origin_date}"
    invites = [str(uuid.uuid4()) for _ in range(3)]
    viewer = str(uuid.uuid4())
    digest = hashlib.sha256(viewer.encode()).hexdigest()
    entries = ",\n".join(f"('{code}', '{trip}')" for code in invites)
    output = args.output.resolve()
    if output == root or root in output.parents:
        parser.error("Put the private pilot files outside the repository")
    output.mkdir(mode=0o700, parents=False, exist_ok=False)
    write_private(output / "enroll.sql", f"""begin;
insert into community_private.journeys(trip,catalog,total_km,opens_at,closes_at,simulated)
values ('{trip}','{version}',{distance},'{opening.isoformat()}','{closing.isoformat()}',{str(args.simulate_now).lower()});
insert into community_private.invites(code,trip) values {entries};
insert into community_private.viewer_passes(digest,trip) values (decode('{digest}','hex'),'{trip}');
update community_private.config set enabled=true, monthly_call_limit=12000 where id;
commit;
""")
    write_private(output / "codes.json", json.dumps({
        "trip": trip, "catalog": version, "simulated": args.simulate_now,
        "opens_at": opening.isoformat(), "closes_at": closing.isoformat(),
        "rider_invites": invites, "viewer_code": viewer,
    }, indent=2) + "\n")
    print(f"Prepared three rider invites and one viewer code for {trip}.")
    print(f"Window {opening.isoformat()} to {closing.isoformat()}.")
    print(f"Files written to {output}.")


if __name__ == "__main__":
    main()
