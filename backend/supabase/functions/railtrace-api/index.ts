/**
 * RailTrace v2.0.0 — Supabase Edge Function API (`railtrace-api`)
 *
 * Public endpoints:
 *   GET  /health               Liveness + service metadata
 *   POST /v1/samples           Upload opt-in cell-tower + GPS survey batch (max 1000 / 512 KB)
 *   GET  /v1/packs/latest      Latest published offline rail.db pack metadata (404 when none)
 *   GET  /v1/stats             Aggregate community counters (samples, devices, towers, pack)
 *
 * Admin endpoints (Authorization: Bearer <ADMIN_TOKEN or SUPABASE_SERVICE_ROLE_KEY>):
 *   GET    /v1/admin/samples   Paginated raw sample export for tools/aggregate_surveys.py
 *   POST   /v1/packs           Publish / update a database pack
 *   DELETE /v1/packs/:version  Unpublish a database pack
 */
import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "npm:@supabase/supabase-js@2";

const SERVICE = "railtrace-supabase";
const VERSION = "2.0.0";
const MAX_BODY_BYTES = 512 * 1024;
const MAX_SAMPLES_PER_REQUEST = 1000;
const MAX_PACK_BYTES = 400 * 1024 * 1024;
const INDIA = { minLat: 6.0, maxLat: 38.5, minLng: 67.0, maxLng: 98.5 };

const CORS_HEADERS: Record<string, string> = {
  "access-control-allow-origin": "*",
  "access-control-allow-methods": "GET,POST,DELETE,OPTIONS,HEAD",
  "access-control-allow-headers": "content-type,authorization,apikey,x-client-info",
  "access-control-max-age": "86400",
};

const JSON_HEADERS: Record<string, string> = {
  ...CORS_HEADERS,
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
  const serviceKey = (Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") || "").trim();
  if (!adminToken && !serviceKey) {
    return json({ error: "admin_disabled", message: "No admin credential configured" }, 503);
  }
  const auth = req.headers.get("authorization") || "";
  const m = /^Bearer\s+(.+)$/i.exec(auth);
  const token = m ? m[1].trim() : "";
  if (!token) return json({ error: "unauthorized" }, 401);
  const matched =
    (adminToken.length > 0 && constantTimeEquals(token, adminToken)) ||
    (serviceKey.length > 0 && constantTimeEquals(token, serviceKey));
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

async function handleSamples(req: Request): Promise<Response> {
  const declaredLen = Number(req.headers.get("content-length") || "0");
  if (declaredLen > MAX_BODY_BYTES) {
    return json({ error: "payload_too_large" }, 413);
  }
  const rawBytes = new Uint8Array(await req.arrayBuffer());
  if (rawBytes.byteLength > MAX_BODY_BYTES) {
    return json({ error: "payload_too_large" }, 413);
  }

  let body: Record<string, unknown>;
  try {
    const parsed = JSON.parse(new TextDecoder().decode(rawBytes));
    if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) {
      return json({ error: "invalid_body" }, 400);
    }
    body = parsed as Record<string, unknown>;
  } catch {
    return json({ error: "invalid_json" }, 400);
  }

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
      isNum(ts, minTs, maxTs);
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
      lat,
      lng,
      acc,
      ts: Math.round(ts),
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
      return json({ error: "db_error", message: error.message.slice(0, 160) }, 500);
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
    return json({ error: "db_error", message: error.message.slice(0, 160) }, 500, method);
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
    return json({ error: "db_error", message: error.message.slice(0, 160) }, 500, method);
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
    return json({ error: "db_error", message: error.message.slice(0, 160) }, 500);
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
  let body: Record<string, unknown>;
  try {
    const parsed = JSON.parse(await req.text());
    if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) {
      return json({ error: "invalid_body" }, 400);
    }
    body = parsed as Record<string, unknown>;
  } catch {
    return json({ error: "invalid_json" }, 400);
  }

  const version = String(body.version ?? "").trim();
  const packUrl = String(body.url ?? "").trim();
  const sha256 = String(body.sha256 ?? "").trim().toLowerCase();
  const size = Number(body.size ?? 0);
  const notes = String(body.notes ?? "").slice(0, 500);

  if (!/^[A-Za-z0-9._-]{1,32}$/.test(version)) return json({ error: "invalid_version" }, 400);
  if (!/^https?:\/\//i.test(packUrl)) return json({ error: "invalid_url" }, 400);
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
    return json({ error: "db_error", message: error.message.slice(0, 160) }, 500);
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
    return json({ error: "db_error", message: error.message.slice(0, 160) }, 500);
  }
  return json({ ok: true, version, changes: data?.length ?? 0 });
}

Deno.serve(async (req: Request) => {
  const url = new URL(req.url);
  const path = normalizePath(url.pathname);
  const method = req.method.toUpperCase();

  try {
    if (method === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS_HEADERS });
    }

    if (path === "/" || path === "/health") {
      if (method !== "GET" && method !== "HEAD") return json({ error: "method_not_allowed" }, 405, method);
      return json(
        { ok: true, service: SERVICE, version: VERSION, time: new Date().toISOString() },
        200,
        method,
      );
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
  } catch (err) {
    const message = err instanceof Error ? err.message : String(err);
    return json({ error: "internal_error", message: message.slice(0, 200) }, 500);
  }
});
