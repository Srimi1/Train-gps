// Browser access is opt-in; native clients do not send Origin and need no CORS.
const METHODS = new Set(["GET", "HEAD", "POST", "DELETE"]);
const HEADERS = new Set(["content-type", "authorization", "apikey", "x-client-info"]);
function validOrigin(origin) {
  if (typeof origin !== "string" || origin.length > 512) return false;
  try {
    const url = new URL(origin);
    return url.protocol === "https:" && url.origin === origin;
  } catch { return false; }
}
function allowedOrigin(origin, configured) {
  if (!validOrigin(origin) || typeof configured !== "string" || configured.length > 8192) return false;
  return configured.split(",").map(value => value.trim()).some(value => value === origin && validOrigin(value));
}
export async function withCors(request, configured, handler) {
  const origin = request.headers.get("origin");
  const headers = new Headers({vary: "Origin"});
  if (origin !== null && !allowedOrigin(origin, configured)) {
    return new Response(null, {status: 403, headers});
  }
  if (origin !== null) headers.set("access-control-allow-origin", origin);
  if (request.method === "OPTIONS") {
    if (origin === null) return new Response(null, {status: 204, headers});
    headers.set("vary", "Origin, Access-Control-Request-Method, Access-Control-Request-Headers");
    const method = request.headers.get("access-control-request-method");
    const requested = request.headers.get("access-control-request-headers") || "";
    if (!METHODS.has(method) || requested.length > 512 ||
        (requested && requested.split(",").some(value => !HEADERS.has(value.trim().toLowerCase())))) {
      return new Response(null, {status: 403, headers});
    }
    headers.set("access-control-allow-methods", [...METHODS].join(", "));
    headers.set("access-control-allow-headers", [...HEADERS].join(", "));
    headers.set("access-control-max-age", "600");
    return new Response(null, {status: 204, headers});
  }
  const response = await handler(request);
  const result = new Headers(response.headers);
  const vary = result.get("vary");
  result.set("vary", vary ? vary + ", Origin" : "Origin");
  if (origin !== null) result.set("access-control-allow-origin", origin);
  return new Response(response.body, {status: response.status, statusText: response.statusText, headers: result});
}
