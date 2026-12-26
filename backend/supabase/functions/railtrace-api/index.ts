/**
 * RailTrace v2.0.0 — Supabase Edge Function API (`railtrace-api`)
 *
 * Public endpoints:
 *   GET  /health               Liveness + service metadata
 *   POST /v1/samples           Upload opt-in cell-tower + GPS survey batch (max 1000 / 512 KB)
 *   GET  /v1/packs/latest      Latest published offline rail.db pack metadata (404 when none)
 *   GET  /v1/stats             Aggregate community counters (samples, devices, towers, pack)
 *
 * Admin endpoints (Authorization: Bearer <ADMIN_TOKEN>):
 *   GET    /v1/admin/samples   Paginated raw sample export for tools/aggregate_surveys.py
 *   POST   /v1/packs           Publish / update a database pack
 *   DELETE /v1/packs/:version  Unpublish a database pack
 */
import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { withCors } from "./cors.mjs";
import { createClient } from "npm:@supabase/supabase-js@2";

const SERVICE = "railtrace-supabase";
const VERSION = "2.0.0";
const MAX_BODY_BYTES = 512 * 1024;
const MAX_SAMPLES_PER_REQUEST = 1000;
const MAX_PACK_BYTES = 400 * 1024 * 1024;
const INDIA = { minLat: 6.0, maxLat: 38.5, minLng: 67.0, maxLng: 98.5 };

const JSON_HEADERS: Record<string, string> = {
  "content-type": "application/json; charset=utf-8",
  "cache-control": "no-store",
};

function json(data: unknown, status = 200, method = "GET"): Response {
  if (method === "HEAD") {
    return new Response(null, { status, headers: JSON_HEADERS });
  }
  return new Response(JSON.stringify(data), { status, headers: JSON_HEADERS });
}

function isInt(v: unknown, min: number, max: number): v is number {
  return typeof v === "number" && Number.isFinite(v) && Math.floor(v) === v && v >= min && v <= max;
}

function isNum(v: unknown, min: number, max: number): v is number {
  return typeof v === "number" && Number.isFinite(v) && v >= min && v <= max;
}

function constantTimeEquals(a: string, b: string): boolean {
  const enc = new TextEncoder();
  const ab = enc.encode(a);
  const bb = enc.encode(b);
  if (ab.length !== bb.length || ab.length === 0) return false;
  let diff = 0;
  for (let i = 0; i < ab.length; i++) {
    diff |= ab[i] ^ bb[i];
  }
  return diff === 0;
}

function requireAdmin(req: Request): Response | null {
  const adminToken = (Deno.env.get("ADMIN_TOKEN") || "").trim();
  if (!adminToken) {
    return json({ error: "admin_disabled", message: "No admin credential configured" }, 503);
  }
  const auth = req.headers.get("authorization") || "";
  const m = /^Bearer\s+(.+)$/i.exec(auth);
  const token = m ? m[1].trim() : "";
  if (!token) return json({ error: "unauthorized" }, 401);
  const matched = constantTimeEquals(token, adminToken);
  if (!matched) return json({ error: "unauthorized" }, 401);
  return null;
}

function getServiceClient() {
  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!supabaseUrl || !serviceRoleKey) {
    throw new Error("Missing SUPABASE_URL or SUPABASE_SERVICE_ROLE_KEY");
  }
  return createClient(supabaseUrl, serviceRoleKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });
}

function normalizePath(pathname: string): string {
  const stripped = pathname
    .replace(/^\/functions\/v1\/railtrace-api/i, "")
    .replace(/^\/railtrace-api/i, "")
    .replace(/\/+$/, "");
  return stripped || "/";
}

// Bound the actual stream, not just the optional Content-Length header.
async function readBoundedJson(req: Request, limit = MAX_BODY_BYTES): Promise<{ body?: Record<string, unknown>; error?: Response }> {
  const declared = req.headers.get("content-length");
  if (declared !== null && (!/^\d+$/.test(declared) || Number(declared) > limit)) {
    return { error: json({ error: "payload_too_large" }, 413) };
  }
  if (!req.body) return { error: json({ error: "invalid_body" }, 400) };
  const reader = req.body.getReader();
  const decoder = new TextDecoder("utf-8", { fatal: true });
  let bytes = 0;
  let text = "";
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      bytes += value.byteLength;
      if (bytes > limit) {
        await reader.cancel();
        return { error: json({ error: "payload_too_large" }, 413) };
      }
      text += decoder.decode(value, { stream: true });
    }
    text += decoder.decode();
    const parsed = JSON.parse(text);
    if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) return { error: json({ error: "invalid_body" }, 400) };
    return { body: parsed as Record<string, unknown> };
  } catch {
    return { error: json({ error: "invalid_json" }, 400) };
  } finally {
    reader.releaseLock();
  }
}

function validPackVersion(version: string): boolean {
  if (!/^[0-9]{4}\.(?:[1-9]|1[0-2])\.[1-9][0-9]{0,7}$/.test(version)) return false;
  const [year, month, seq] = version.split(".").map(Number);
  return year >= 2020 && year <= 9999 && month >= 1 && month <= 12 && seq > 0;
}

function validPackUrl(value: string): boolean {
  try {
    const url = new URL(value);
    if (url.protocol !== "https:" || url.username || url.password || url.hash || url.search) {
      return false;
    }
    const origin = new URL(Deno.env.get("SUPABASE_URL") || "");
    const sameOriginDbPack =
      url.origin === origin.origin &&
      url.pathname.startsWith("/storage/v1/object/public/db-packs/");
    const officialGithubDbPack =
      url.origin === "https://github.com" &&
      /^\/Srimi1\/Train-gps\/releases\/download\/[A-Za-z0-9._-]+\/[A-Za-z0-9._-]+\.db$/.test(
        url.pathname,
      );
    return sameOriginDbPack || officialGithubDbPack;
  } catch { return false; }
}

async function handleSamples(req: Request): Promise<Response> {
  // Public installations have no trustworthy device identity. Default to off until a
  // deployment has configured a suitable gateway quota and an abuse-monitoring policy.
  if (Deno.env.get("ENABLE_PUBLIC_SURVEY") !== "true") {
    return json({ error: "survey_disabled" }, 503);
  }
  const decoded = await readBoundedJson(req);
  if (decoded.error) return decoded.error;
  const body = decoded.body!;
  const deviceId = typeof body.device_id === "string" ? body.device_id.trim() : "";
  if (!/^[A-Za-z0-9_-]{8,64}$/.test(deviceId)) {
    return json({ error: "invalid_device_id" }, 400);
  }

  const appVersion = String(body.app_version ?? "").slice(0, 32);
  const rows = body.samples;
  if (!Array.isArray(rows)) {
    return json({ error: "samples_must_be_array" }, 400);
  }
  if (rows.length === 0) {
    return json({ accepted: 0, duplicates: 0, rejected: 0 });
  }
  if (rows.length > MAX_SAMPLES_PER_REQUEST) {
    return json({ error: "too_many_samples", max: MAX_SAMPLES_PER_REQUEST }, 413);
  }

  const now = Date.now();
  const minTs = Date.UTC(2020, 0, 1);
  const maxTs = now + 24 * 3600 * 1000;
  const good: Array<Record<string, number>> = [];
  let rejected = 0;
  const errors: Array<{ i: number; e: string }> = [];

  for (let i = 0; i < rows.length; i++) {
    const s = rows[i];
    if (!Array.isArray(s) || s.length < 8) {
      rejected++;
      if (errors.length < 5) errors.push({ i, e: "shape" });
      continue;
    }
    const [radio, mnc, area, cell, lat, lng, acc, ts] = s;
    const ok =
      isInt(radio, 0, 3) &&
      isInt(mnc, 0, 999) &&
      isInt(area, 0, 0xffffffff) &&
      isInt(cell, 0, 0xffffffff) &&
      isNum(lat, INDIA.minLat, INDIA.maxLat) &&
      isNum(lng, INDIA.minLng, INDIA.maxLng) &&
      isNum(acc, 0, 1000) &&
      isInt(ts, minTs, maxTs);
    if (!ok) {
      rejected++;
      if (errors.length < 5) errors.push({ i, e: "range" });
      continue;
    }
    good.push({
      radio,
      mnc,
      area,
      cell,
      lat: Math.round(lat * 1000) / 1000,
      lng: Math.round(lng * 1000) / 1000,
      acc: Math.max(150, acc),
      ts,
    });
  }

  let accepted = 0;
  let duplicates = 0;
  if (good.length > 0) {
    const sb = getServiceClient();
    const { data, error } = await sb.rpc("ingest_survey_samples", {
      p_device_id: deviceId,
      p_app_version: appVersion,
      p_received_at: now,
      p_samples: good,
    });
    if (error) {
      return json({ error: "db_error" }, 500);
    }
    const row = Array.isArray(data) ? data[0] : data;
    accepted = Number(row?.accepted ?? 0);
    duplicates = Number(row?.duplicates ?? Math.max(0, good.length - accepted));
  }

  return json({
    accepted,
    duplicates,
    rejected,
    errors: errors.length > 0 ? errors : undefined,
  });
}

async function handleLatestPack(method: string): Promise<Response> {
  const sb = getServiceClient();
  const { data, error } = await sb
    .from("packs")
    .select("version, url, sha256, size, notes, created_at")
    .eq("published", true)
    .order("created_at", { ascending: false })
    .limit(1)
    .maybeSingle();

  if (error) {
    return json({ error: "db_error" }, 500, method);
  }
  if (!data) {
    return json({ error: "no_pack" }, 404, method);
  }
  return json(
    {
      version: data.version,
      url: data.url,
      sha256: data.sha256,
      size: data.size,
      notes: data.notes || "",
      created_at: data.created_at,
    },
    200,
    method,
  );
}

async function handleStats(method: string): Promise<Response> {
  const sb = getServiceClient();
  const { data, error } = await sb.rpc("railtrace_stats");
  if (error) {
    return json({ error: "db_error" }, 500, method);
  }
  const row = Array.isArray(data) ? data[0] : data;
  return json(
    {
      service: SERVICE,
      version: VERSION,
      samples: Number(row?.samples ?? 0),
      devices: Number(row?.devices ?? 0),
      towers: Number(row?.towers ?? 0),
      last_sample_received_at: row?.last_sample_received_at ?? null,
      last_sample_ts: row?.last_sample_ts ?? null,
      pack_version: row?.pack_version ?? null,
      time: new Date().toISOString(),
    },
    200,
    method,
  );
}

async function handleAdminSamples(req: Request, url: URL): Promise<Response> {
  const denied = requireAdmin(req);
  if (denied) return denied;
  const after = Math.max(0, parseInt(url.searchParams.get("after") ?? "0", 10) || 0);
  const limit = Math.min(5000, Math.max(1, parseInt(url.searchParams.get("limit") ?? "1000", 10) || 1000));

  const sb = getServiceClient();
  const { data, error } = await sb
    .from("samples")
    .select("id, device_id, radio, mnc, area, cell, lat, lng, acc, ts, app_version")
    .gt("id", after)
    .order("id", { ascending: true })
    .limit(limit);

  if (error) {
    return json({ error: "db_error" }, 500);
  }
  const rows = data ?? [];
  return json({
    rows,
    next_after: rows.length > 0 ? rows[rows.length - 1].id : after,
    count: rows.length,
    done: rows.length < limit,
  });
}

async function handlePublishPack(req: Request): Promise<Response> {
  const denied = requireAdmin(req);
  if (denied) return denied;
  const decoded = await readBoundedJson(req, 16 * 1024);
  if (decoded.error) return decoded.error;
  const body = decoded.body!;

  const version = String(body.version ?? "").trim();
  const packUrl = String(body.url ?? "").trim();
  const sha256 = String(body.sha256 ?? "").trim().toLowerCase();
  const size = Number(body.size ?? 0);
  const notes = String(body.notes ?? "").slice(0, 500);

  if (!validPackVersion(version)) return json({ error: "invalid_version" }, 400);
  if (!validPackUrl(packUrl)) return json({ error: "invalid_url" }, 400);
  if (!/^[0-9a-f]{64}$/.test(sha256)) return json({ error: "invalid_sha256" }, 400);
  if (!isInt(size, 1, MAX_PACK_BYTES)) return json({ error: "invalid_size" }, 400);

  const sb = getServiceClient();
  const { error } = await sb.from("packs").upsert(
    {
      version,
      url: packUrl,
      sha256,
      size,
      notes,
      published: true,
      created_at: Date.now(),
    },
    { onConflict: "version" },
  );
  if (error) {
    return json({ error: "db_error" }, 500);
  }
  return json({ ok: true, version });
}

async function handleUnpublishPack(req: Request, version: string): Promise<Response> {
  const denied = requireAdmin(req);
  if (denied) return denied;
  const sb = getServiceClient();
  const { data, error } = await sb
    .from("packs")
    .update({ published: false })
    .eq("version", version)
    .select("version");
  if (error) {
    return json({ error: "db_error" }, 500);
  }
  return json({ ok: true, version, changes: data?.length ?? 0 });
}

const COMMUNITY_UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const COMMUNITY_TRIP = /^[A-Z]{2}:[A-Z0-9_-]{1,16}:[0-9]{5}:[0-9]{4}-[0-9]{2}-[0-9]{2}$/;
const COMMUNITY_CATALOG = /^[0-9]{4}\.(?:[1-9]|1[0-2])\.[1-9][0-9]{0,7}$/;

async function handleCommunity(req: Request, path: string, url: URL): Promise<Response> {
  const revoke = path === "/v1/community/stop";
  if (Deno.env.get("ENABLE_COMMUNITY_GPS") !== "true" && !revoke) {
    return json({ status: "disabled" }, 503);
  }
  const db = getServiceClient();
  if (path === "/v1/community/positions") {
    if (req.method !== "GET") return json({ error: "method_not_allowed" }, 405);
    const catalog = url.searchParams.get("catalog") || "";
    if (!COMMUNITY_CATALOG.test(catalog)) return json({ status: "invalid" }, 400);
    const { data, error } = await db.rpc("community_positions", { p_catalog: catalog });
    if (error || !data) return json({ status: "unavailable" }, 503);
    return json(data, data.status === "limit" ? 429 : data.status === "ok" ? 200 : 503);
  }
  if (req.method !== "POST") return json({ error: "method_not_allowed" }, 405);
  const { body, error: bodyError } = await readBoundedJson(req, 2_048);
  if (bodyError || !body) return bodyError || json({ status: "invalid" }, 400);
  const { code, ride, trip, catalog, samples } = body;
  if (typeof code !== "string" || !COMMUNITY_UUID.test(code) ||
      typeof ride !== "string" || !COMMUNITY_UUID.test(ride)) return json({ status: "invalid" }, 400);
  if (revoke) {
    const { error } = await db.rpc("community_revoke", { p_code: code, p_ride: ride });
    return json({ status: error ? "unavailable" : "ok" }, error ? 503 : 200);
  }
  if (typeof trip !== "string" || !COMMUNITY_TRIP.test(trip) ||
      typeof catalog !== "string" || !COMMUNITY_CATALOG.test(catalog) ||
      !Array.isArray(samples) || samples.length < 1 || samples.length > 4 ||
      !samples.every(sample => sample && isInt(sample.ts_ms, 0, Number.MAX_SAFE_INTEGER) &&
        isNum(sample.km, 0, 10000) && isNum(sample.acc, 1, 60))) {
    return json({ status: "invalid" }, 400);
  }
  const { data, error } = await db.rpc("community_report", {
    p_code: code, p_ride: ride, p_trip: trip, p_catalog: catalog, p_samples: samples,
  });
  if (error || !data) return json({ status: "unavailable" }, 503);
  const status = data.status;
  return json(data, status === "ok" ? 200 : status === "not_enrolled" ? 403 :
    status === "limit" || status === "slow_down" ? 429 : 503);
}

async function route(req: Request): Promise<Response> {
  const url = new URL(req.url);
  const path = normalizePath(url.pathname);
  const method = req.method.toUpperCase();

  try {
    if (path === "/" || path === "/health") {
      if (method !== "GET" && method !== "HEAD") return json({ error: "method_not_allowed" }, 405, method);
      return json(
        { ok: true, service: SERVICE, version: VERSION, time: new Date().toISOString() },
        200,
        method,
      );
    }

    if (["/v1/community/positions", "/v1/community/report", "/v1/community/stop"].includes(path)) {
      return await handleCommunity(req, path, url);
    }

    if (path === "/v1/samples") {
      if (method !== "POST") return json({ error: "method_not_allowed" }, 405);
      return await handleSamples(req);
    }

    if (path === "/v1/packs/latest") {
      if (method !== "GET" && method !== "HEAD") return json({ error: "method_not_allowed" }, 405, method);
      return await handleLatestPack(method);
    }

    if (path === "/v1/packs") {
      if (method !== "POST") return json({ error: "method_not_allowed" }, 405);
      return await handlePublishPack(req);
    }

    const packMatch = /^\/v1\/packs\/([A-Za-z0-9._-]+)$/.exec(path);
    if (packMatch) {
      if (method !== "DELETE") return json({ error: "method_not_allowed" }, 405);
      return await handleUnpublishPack(req, packMatch[1]);
    }

    if (path === "/v1/stats") {
      if (method !== "GET" && method !== "HEAD") return json({ error: "method_not_allowed" }, 405, method);
      return await handleStats(method);
    }

    if (path === "/v1/admin/samples") {
      if (method !== "GET") return json({ error: "method_not_allowed" }, 405);
      return await handleAdminSamples(req, url);
    }

    return json({ error: "not_found", path }, 404, method);
  } catch {
    return json({ error: "internal_error" }, 500);
  }
}

Deno.serve((req: Request) => withCors(req, Deno.env.get("ALLOWED_BROWSER_ORIGINS"), route));
