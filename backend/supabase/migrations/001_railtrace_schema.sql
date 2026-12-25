-- RailTrace v2.0.0 — Supabase Postgres Schema, RLS Policies, Storage & RPCs
-- Migration: 001_railtrace_schema.sql

-- 1. Survey samples uploaded by opt-in users (strict India bounding box & range checks)
CREATE TABLE IF NOT EXISTS public.samples (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    device_id   TEXT             NOT NULL CHECK (char_length(device_id) BETWEEN 8 AND 64),
    radio       SMALLINT         NOT NULL CHECK (radio BETWEEN 0 AND 3),          -- 0=GSM 1=UMTS 2=LTE 3=NR
    mnc         SMALLINT         NOT NULL CHECK (mnc BETWEEN 0 AND 999),
    area        BIGINT           NOT NULL CHECK (area BETWEEN 0 AND 4294967295),  -- LAC / TAC
    cell        BIGINT           NOT NULL CHECK (cell BETWEEN 0 AND 4294967295),  -- CID / CI / NCI
    lat         DOUBLE PRECISION NOT NULL CHECK (lat >= 6.0 AND lat <= 38.5),
    lng         DOUBLE PRECISION NOT NULL CHECK (lng >= 67.0 AND lng <= 98.5),
    acc         REAL             NOT NULL CHECK (acc >= 0.0 AND acc <= 1000.0),   -- GPS accuracy in metres
    ts          BIGINT           NOT NULL,                                        -- phone epoch ms
    received_at BIGINT           NOT NULL,                                        -- server epoch ms
    app_version TEXT             NOT NULL DEFAULT ''
);

-- Deduplicate retries of the same device + tower + timestamp
CREATE UNIQUE INDEX IF NOT EXISTS idx_samples_unique
    ON public.samples (device_id, radio, mnc, area, cell, ts);

-- Fast tower aggregation scans
CREATE INDEX IF NOT EXISTS idx_samples_tower
    ON public.samples (radio, mnc, area, cell);

-- 2. Participating anonymous device counters (random per-install UUID, no PII)
CREATE TABLE IF NOT EXISTS public.devices (
    device_id   TEXT   PRIMARY KEY CHECK (char_length(device_id) BETWEEN 8 AND 64),
    first_seen  BIGINT NOT NULL,
    last_seen   BIGINT NOT NULL,
    app_version TEXT   NOT NULL DEFAULT '',
    samples     BIGINT NOT NULL DEFAULT 0
);

-- 3. Over-the-air offline database packs (full rail.db replacements)
CREATE TABLE IF NOT EXISTS public.packs (
    version    TEXT    PRIMARY KEY CHECK (version ~ '^[A-Za-z0-9._-]{1,32}$'),
    url        TEXT    NOT NULL CHECK (url ~ '^https?://'),
    sha256     TEXT    NOT NULL CHECK (sha256 ~ '^[0-9a-f]{64}$'),
    size       BIGINT  NOT NULL CHECK (size > 0 AND size <= 419430400),
    notes      TEXT    NOT NULL DEFAULT '',
    published  BOOLEAN NOT NULL DEFAULT TRUE,
    created_at BIGINT  NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_packs_published_created
    ON public.packs (published, created_at DESC);

-- 4. Enable Row Level Security (strict least-privilege)
ALTER TABLE public.samples ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.devices ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.packs   ENABLE ROW LEVEL SECURITY;

-- Deny all direct public/anon table access to raw samples and devices
REVOKE ALL ON TABLE public.samples FROM PUBLIC, anon, authenticated;
REVOKE ALL ON TABLE public.devices FROM PUBLIC, anon, authenticated;
REVOKE ALL ON TABLE public.packs   FROM PUBLIC, anon, authenticated;

-- Allow public read ONLY on published database packs
GRANT SELECT ON TABLE public.packs TO anon, authenticated;

DROP POLICY IF EXISTS "Public can read published packs" ON public.packs;
CREATE POLICY "Public can read published packs"
    ON public.packs
    FOR SELECT
    TO anon, authenticated
    USING (published = TRUE);

-- 5. Atomic server-side RPCs (service_role only, hardened search_path)
CREATE OR REPLACE FUNCTION public.ingest_survey_samples(
    p_device_id   TEXT,
    p_app_version TEXT,
    p_received_at BIGINT,
    p_samples     JSONB
)
RETURNS TABLE(accepted INTEGER, duplicates INTEGER)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
    v_total    INTEGER := 0;
    v_inserted INTEGER := 0;
BEGIN
    SELECT jsonb_array_length(p_samples) INTO v_total;
    IF v_total IS NULL OR v_total = 0 THEN
        RETURN QUERY SELECT 0, 0;
        RETURN;
    END IF;

    WITH inserted AS (
        INSERT INTO public.samples (
            device_id, radio, mnc, area, cell, lat, lng, acc, ts, received_at, app_version
        )
        SELECT
            p_device_id,
            (elem->>'radio')::SMALLINT,
            (elem->>'mnc')::SMALLINT,
            (elem->>'area')::BIGINT,
            (elem->>'cell')::BIGINT,
            (elem->>'lat')::DOUBLE PRECISION,
            (elem->>'lng')::DOUBLE PRECISION,
            (elem->>'acc')::REAL,
            (elem->>'ts')::BIGINT,
            p_received_at,
            COALESCE(p_app_version, '')
        FROM jsonb_array_elements(p_samples) AS elem
        ON CONFLICT (device_id, radio, mnc, area, cell, ts) DO NOTHING
        RETURNING 1
    )
    SELECT COUNT(*)::INTEGER INTO v_inserted FROM inserted;

    INSERT INTO public.devices (device_id, first_seen, last_seen, app_version, samples)
    VALUES (p_device_id, p_received_at, p_received_at, COALESCE(p_app_version, ''), v_inserted)
    ON CONFLICT (device_id) DO UPDATE SET
        last_seen   = EXCLUDED.last_seen,
        app_version = EXCLUDED.app_version,
        samples     = public.devices.samples + EXCLUDED.samples;

    RETURN QUERY SELECT v_inserted, (v_total - v_inserted);
END;
$$;

REVOKE ALL ON FUNCTION public.ingest_survey_samples(TEXT, TEXT, BIGINT, JSONB) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.ingest_survey_samples(TEXT, TEXT, BIGINT, JSONB) TO service_role;

CREATE OR REPLACE FUNCTION public.railtrace_stats()
RETURNS TABLE(
    samples                 BIGINT,
    devices                 BIGINT,
    towers                  BIGINT,
    last_sample_received_at BIGINT,
    last_sample_ts          BIGINT,
    pack_version            TEXT
)
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
    SELECT
        (SELECT COUNT(*) FROM public.samples)::BIGINT AS samples,
        (SELECT COUNT(*) FROM public.devices)::BIGINT AS devices,
        (SELECT COUNT(*) FROM (SELECT DISTINCT radio, mnc, area, cell FROM public.samples) t)::BIGINT AS towers,
        (SELECT MAX(received_at) FROM public.samples)::BIGINT AS last_sample_received_at,
        (SELECT MAX(ts) FROM public.samples)::BIGINT AS last_sample_ts,
        (SELECT version FROM public.packs WHERE published = TRUE ORDER BY created_at DESC LIMIT 1) AS pack_version;
$$;

REVOKE ALL ON FUNCTION public.railtrace_stats() FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.railtrace_stats() TO service_role;

-- 6. Public-read Storage bucket `db-packs` for OTA rail.db packs (admin/service_role write only)
INSERT INTO storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
VALUES (
    'db-packs',
    'db-packs',
    TRUE,
    419430400,
    ARRAY['application/octet-stream', 'application/x-sqlite3', 'application/vnd.sqlite3']
)
ON CONFLICT (id) DO UPDATE SET
    public = TRUE,
    file_size_limit = 419430400;

DROP POLICY IF EXISTS "Public read access for db-packs" ON storage.objects;
CREATE POLICY "Public read access for db-packs"
    ON storage.objects
    FOR SELECT
    TO public
    USING (bucket_id = 'db-packs');
