/**
 * RailTrace backend — Cloudflare Worker + D1 (free tier friendly).
 *
 *   GET  /health                  liveness + version
 *   POST /v1/samples              upload survey samples (opt-in in the app)
 *   GET  /v1/packs/latest         newest published database pack (404 when none)
 *   GET  /v1/stats                public aggregate counters
 *   GET  /v1/admin/samples        export samples for aggregation      [ADMIN_TOKEN]
 *   POST /v1/packs                publish / update a database pack     [ADMIN_TOKEN]
 *   DELETE /v1/packs/:version     unpublish a pack                     [ADMIN_TOKEN]
 *
 * Secrets:  wrangler secret put ADMIN_TOKEN
 * Vars:     ALLOWED_APP_VERSIONS (optional comma separated allow-list)
 */

const SERVICE = "railtrace-backend";
const VERSION = "1.0.0";

const MAX_BODY_BYTES = 512 * 1024;
const MAX_SAMPLES_PER_REQUEST = 1000;
const INDIA = { minLat: 6.0, maxLat: 38.5, minLng: 67.0, maxLng: 98.5 };

const JSON_HEADERS = {
  "content-type": "application/json; charset=utf-8",
  "cache-control": "no-store",
};

function json(data, status = 200, extraHeaders = {}) {
  return new Response(JSON.stringify(data), { status, headers: { ...JSON_HEADERS, ...extraHeaders } });
}

function nowMs() {
  return Date.now();
}

function isInt(v, min, max) {
  return typeof v === "number" && Number.isFinite(v) && Math.floor(v) === v && v >= min && v <= max;
}

function isNum(v, min, max) {
  return typeof v === "number" && Number.isFinite(v) && v >= min && v <= max;
}

function jsonBody(data, status, extraHeaders, req) {
  const headers = { ...JSON_HEADERS, ...extraHeaders };
  const body = typeof data === "string" ? data : JSON.stringify(data);
  if (req && req.method === "HEAD") return new Response(null, { status, headers });
  return new Response(body, { status, headers });
}

async function requireAdmin(request, env) {
  const token = env.ADMIN_TOKEN;
  if (!token) return json({ error: "admin_disabled", message: "ADMIN_TOKEN secret is not set on this worker" }, 503);
  const auth = request.headers.get("authorization") || "";
  const m = /^Bearer\s+(.+)$/i.exec(auth);
  if (!m || !await constantTimeEquals(m[1].trim(), token)) return json({ error: "unauthorized" }, 401);
  return null;
}

async function constantTimeEquals(a, b) {
  const enc = new TextEncoder();
  // Compare fixed-length digests instead of variable-length secret strings.
  const [aa, bb] = await Promise.all([a, b].map(async (v) =>
    new Uint8Array(await crypto.subtle.digest("SHA-256", enc.encode(v)))));
  let diff = 0;
  for (let i = 0; i < aa.length; i++) diff |= aa[i] ^ bb[i];
  return diff === 0;
}

async function readBoundedJson(req, limit = MAX_BODY_BYTES) {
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
    const body = JSON.parse(text + decoder.decode());
    if (!body || typeof body !== "object" || Array.isArray(body)) return { error: json({ error: "invalid_body" }, 400) };
    return { body };
  } catch {
    return { error: json({ error: "invalid_json" }, 400) };
  } finally {
    reader.releaseLock();
  }
}

function validPackVersion(version) {
  if (!/^[0-9]{4}\.(?:[1-9]|1[0-2])\.[1-9][0-9]{0,7}$/.test(version)) return false;
  const [year, month, seq] = version.split(".").map(Number);
  return year >= 2020 && year <= 9999 && month >= 1 && month <= 12 && seq > 0;
}

function validPackUrl(value) {
  try {
    const url = new URL(value);
    return url.protocol === "https:" && !!url.hostname && !url.username && !url.password && !url.hash;
  } catch { return false; }
}

function appVersionAllowed(env, version) {
  const allow = (env.ALLOWED_APP_VERSIONS || "")
    .split(",")
    .map((s) => s.trim())
    .filter(Boolean);
  if (allow.length === 0) return true;
  return allow.includes(String(version || ""));
}

// ---------------------------------------------------------------------------- handlers

async function handleHealth() {
  return json({ ok: true, service: SERVICE, version: VERSION, time: new Date().toISOString() });
}

/**
 * Body: { device_id: string, app_version: string, samples: [[radio,mnc,area,cell,lat,lng,acc,ts], ...] }
 * Response: { accepted, duplicates?, rejected, errors? }
 */
async function handleSamples(request, env) {
  if (env.ENABLE_PUBLIC_SURVEY !== "true") {
    return json({ error: "survey_disabled" }, 503);
  }
  const decoded = await readBoundedJson(request);
  if (decoded.error) return decoded.error;
  const body = decoded.body;
  const deviceId = typeof body.device_id === "string" ? body.device_id.trim() : "";
  if (!/^[A-Za-z0-9_-]{8,64}$/.test(deviceId)) return json({ error: "invalid_device_id" }, 400);

  const appVersion = String(body.app_version || "").slice(0, 32);
  if (!appVersionAllowed(env, appVersion)) {
    return json({ error: "app_version_not_allowed", app_version: appVersion }, 403);
  }

  const rows = body.samples;
  if (!Array.isArray(rows)) return json({ error: "samples_must_be_array" }, 400);
  if (rows.length === 0) return json({ accepted: 0, duplicates: 0, rejected: 0 });
  if (rows.length > MAX_SAMPLES_PER_REQUEST) return json({ error: "too_many_samples", max: MAX_SAMPLES_PER_REQUEST }, 413);

  const now = nowMs();
  const minTs = Date.UTC(2020, 0, 1);
  const maxTs = now + 24 * 3600 * 1000;
  const good = [];
  let rejected = 0;
  const errors = [];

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
    good.push([deviceId, radio, mnc, area, cell, Math.round(lat * 1000) / 1000, Math.round(lng * 1000) / 1000, Math.max(150, acc), ts, now, appVersion]);
  }

  let accepted = 0;
  if (good.length > 0) {
    const insert = env.DB.prepare(
      "INSERT OR IGNORE INTO samples(device_id,radio,mnc,area,cell,lat,lng,acc,ts,received_at,app_version) VALUES(?,?,?,?,?,?,?,?,?,?,?)"
    );
    // Chunk so each D1 batch stays small.
    for (let off = 0; off < good.length; off += 100) {
      const chunk = good.slice(off, off + 100);
      const results = await env.DB.batch(chunk.map((r) => insert.bind(...r)));
      for (const r of results) accepted += r.meta?.changes ?? 0;
    }
    await env.DB.prepare(
      `INSERT INTO devices(device_id, first_seen, last_seen, app_version, samples)
       VALUES(?, ?, ?, ?, ?)
       ON CONFLICT(device_id) DO UPDATE SET
         last_seen = excluded.last_seen,
         app_version = excluded.app_version,
         samples = devices.samples + excluded.samples`
    )
      .bind(deviceId, now, now, appVersion, accepted)
      .run();
  }

  return json({ accepted, duplicates: good.length - accepted, rejected, errors: errors.length ? errors : undefined });
}

async function handleLatestPack(env) {
  const row = await env.DB.prepare(
    "SELECT version, url, sha256, size, notes, created_at FROM packs WHERE published = 1 ORDER BY created_at DESC LIMIT 1"
  ).first();
  if (!row) return json({ error: "no_pack" }, 404);
  return json({
    version: row.version,
    url: row.url,
    sha256: row.sha256,
    size: row.size,
    notes: row.notes || "",
    created_at: row.created_at,
  });
}

async function handleStats(env) {
  const [samples, devices, towers, last, pack] = await Promise.all([
    env.DB.prepare("SELECT COUNT(*) AS n FROM samples").first(),
    env.DB.prepare("SELECT COUNT(*) AS n FROM devices").first(),
    env.DB.prepare("SELECT COUNT(*) AS n FROM (SELECT DISTINCT radio, mnc, area, cell FROM samples)").first(),
    env.DB.prepare("SELECT MAX(received_at) AS t, MAX(ts) AS ts FROM samples").first(),
    env.DB.prepare("SELECT version FROM packs WHERE published = 1 ORDER BY created_at DESC LIMIT 1").first(),
  ]);
  return json({
    service: SERVICE,
    samples: samples?.n ?? 0,
    devices: devices?.n ?? 0,
    towers: towers?.n ?? 0,
    last_sample_received_at: last?.t ?? null,
    last_sample_ts: last?.ts ?? null,
    pack_version: pack?.version ?? null,
    time: new Date().toISOString(),
  });
}

/** Admin: export raw samples after an id cursor, as JSON. */
async function handleAdminSamples(request, env, url) {
  const denied = await requireAdmin(request, env);
  if (denied) return denied;
  const after = Math.max(0, parseInt(url.searchParams.get("after") ?? "0", 10) || 0);
  const limit = Math.min(5000, Math.max(1, parseInt(url.searchParams.get("limit") ?? "1000", 10) || 1000));
  const { results } = await env.DB.prepare(
    "SELECT rowid AS id, device_id, radio, mnc, area, cell, lat, lng, acc, ts, app_version FROM samples WHERE rowid > ? ORDER BY rowid ASC LIMIT ?"
  )
    .bind(after, limit)
    .all();
  const rows = results || [];
  return json({
    rows,
    next_after: rows.length ? rows[rows.length - 1].id : after,
    count: rows.length,
    done: rows.length < limit,
  });
}

/** Admin: register or update a database pack. */
async function handlePublishPack(request, env) {
  const denied = await requireAdmin(request, env);
  if (denied) return denied;
  const decoded = await readBoundedJson(request, 16 * 1024);
  if (decoded.error) return decoded.error;
  const body = decoded.body;
  const version = String(body?.version || "").trim();
  const url = String(body?.url || "").trim();
  const sha256 = String(body?.sha256 || "").trim().toLowerCase();
  const size = Number(body?.size || 0);
  const notes = String(body?.notes || "").slice(0, 500);
  if (!validPackVersion(version)) return json({ error: "invalid_version" }, 400);
  if (!validPackUrl(url)) return json({ error: "invalid_url" }, 400);
  if (!/^[0-9a-f]{64}$/.test(sha256)) return json({ error: "invalid_sha256" }, 400);
  if (!isInt(size, 1, 400 * 1024 * 1024)) return json({ error: "invalid_size" }, 400);
  await env.DB.prepare(
    `INSERT INTO packs(version, url, sha256, size, notes, published, created_at)
     VALUES(?, ?, ?, ?, ?, 1, ?)
     ON CONFLICT(version) DO UPDATE SET
       url = excluded.url, sha256 = excluded.sha256, size = excluded.size,
       notes = excluded.notes, published = 1, created_at = excluded.created_at`
  )
    .bind(version, url, sha256, size, notes, nowMs())
    .run();
  return json({ ok: true, version });
}

async function handleUnpublishPack(request, env, version) {
  const denied = await requireAdmin(request, env);
  if (denied) return denied;
  const res = await env.DB.prepare("UPDATE packs SET published = 0 WHERE version = ?").bind(version).run();
  return json({ ok: true, version, changes: res.meta?.changes ?? 0 });
}

// ---------------------------------------------------------------------------- router

const worker = {
  async fetch(request, env) {
    const url = new URL(request.url);
    const path = url.pathname.replace(/\/+$/, "") || "/";
    const method = request.method.toUpperCase();

    try {
      if (method === "OPTIONS") {
        return new Response(null, {
          status: 204,
          headers: {
            "access-control-allow-origin": "*",
            "access-control-allow-methods": "GET,POST,DELETE,OPTIONS",
            "access-control-allow-headers": "content-type,authorization",
            "access-control-max-age": "86400",
          },
        });
      }

      if (path === "/" || path === "/health") {
        if (method !== "GET" && method !== "HEAD") return json({ error: "method_not_allowed" }, 405);
        return handleHealth();
      }

      if (path === "/v1/samples") {
        if (method !== "POST") return json({ error: "method_not_allowed" }, 405);
        return await handleSamples(request, env);
      }

      if (path === "/v1/packs/latest") {
        if (method !== "GET" && method !== "HEAD") return json({ error: "method_not_allowed" }, 405);
        return await handleLatestPack(env);
      }

      if (path === "/v1/packs") {
        if (method !== "POST") return json({ error: "method_not_allowed" }, 405);
        return await handlePublishPack(request, env);
      }

      const packMatch = /^\/v1\/packs\/([A-Za-z0-9._-]+)$/.exec(path);
      if (packMatch) {
        if (method !== "DELETE") return json({ error: "method_not_allowed" }, 405);
        return await handleUnpublishPack(request, env, packMatch[1]);
      }

      if (path === "/v1/stats") {
        if (method !== "GET" && method !== "HEAD") return json({ error: "method_not_allowed" }, 405);
        return await handleStats(env);
      }

      if (path === "/v1/admin/samples") {
        if (method !== "GET") return json({ error: "method_not_allowed" }, 405);
        return await handleAdminSamples(request, env, url);
      }

      return json({ error: "not_found", path }, 404);
    } catch {
      return json({ error: "internal_error" }, 500);
    }
  },
};

export default worker;
