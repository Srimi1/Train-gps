-- RailTrace backend schema (Cloudflare D1 / SQLite).
-- Apply with:  wrangler d1 execute railtrace --remote --file=schema.sql

CREATE TABLE IF NOT EXISTS samples (
  device_id   TEXT    NOT NULL,
  radio       INTEGER NOT NULL,          -- 0=GSM 1=UMTS 2=LTE 3=NR
  mnc         INTEGER NOT NULL,
  area        INTEGER NOT NULL,          -- LAC / TAC
  cell        INTEGER NOT NULL,          -- CID / CI / NCI
  lat         REAL    NOT NULL,
  lng         REAL    NOT NULL,
  acc         REAL    NOT NULL,          -- GPS accuracy, metres
  ts          INTEGER NOT NULL,          -- sample time, epoch ms (phone clock)
  received_at INTEGER NOT NULL,          -- server time, epoch ms
  app_version TEXT
);

-- One sample per device + tower + timestamp: retries of the same upload are harmless.
CREATE UNIQUE INDEX IF NOT EXISTS idx_samples_unique
  ON samples(device_id, radio, mnc, area, cell, ts);

-- Tower aggregation scans.
CREATE INDEX IF NOT EXISTS idx_samples_tower
  ON samples(radio, mnc, area, cell);

CREATE TABLE IF NOT EXISTS devices (
  device_id   TEXT PRIMARY KEY,
  first_seen  INTEGER NOT NULL,
  last_seen   INTEGER NOT NULL,
  app_version TEXT,
  samples     INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS packs (
  version    TEXT PRIMARY KEY,
  url        TEXT NOT NULL,
  sha256     TEXT NOT NULL,
  size       INTEGER NOT NULL,
  notes      TEXT,
  published  INTEGER NOT NULL DEFAULT 1,
  created_at INTEGER NOT NULL
);
