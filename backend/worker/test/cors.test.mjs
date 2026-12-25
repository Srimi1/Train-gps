import test from 'node:test';
import assert from 'node:assert/strict';
import worker from '../src/index.js';
import {withCors as edgeCors} from '../../supabase/functions/railtrace-api/cors.mjs';
const allowed = 'https://app.example.test';
const env = {ALLOWED_BROWSER_ORIGINS: allowed + ', https://second.example.test'};
const adapters = {
  worker: (req, config) => worker.fetch(req, config),
  edge: (req, config) => edgeCors(req, config.ALLOWED_BROWSER_ORIGINS,
    () => new Response('{"ok":true}', {headers:{'content-type':'application/json'}})),
};
for (const [name, invoke] of Object.entries(adapters)) {
  const req = (headers = {}, method = 'GET') =>
    new Request('https://api.example.test/health', {headers, method});
  test(name + ': native client works without Origin', async () => {
    const response = await invoke(req(), {});
    assert.equal(response.status, 200);
    assert.equal(response.headers.get('access-control-allow-origin'), null);
    assert.match(response.headers.get('vary'), /Origin/);
    assert.equal((await response.json()).ok, true);
  });
  test(name + ': browser default deny; exact https allowlist only', async () => {
    for (const origin of [allowed, allowed + '.evil.test', 'null', 'http://app.example.test']) {
      const response = await invoke(req({origin}), {});
      assert.equal(response.status, 403);
      assert.equal(response.headers.get('access-control-allow-origin'), null);
    }
    for (const origin of [allowed + '.evil.test', 'null', 'http://app.example.test']) {
      const response = await invoke(req({origin}), env);
      assert.equal(response.status, 403);
      assert.equal(response.headers.get('access-control-allow-origin'), null);
    }
    const response = await invoke(req({origin: allowed}), env);
    assert.equal(response.status, 200);
    assert.equal(response.headers.get('access-control-allow-origin'), allowed);
    assert.match(response.headers.get('vary'), /Origin/);
    assert.equal(response.headers.get('access-control-allow-credentials'), null);
  });
  test(name + ': preflight allows only bounded known methods/headers', async () => {
    const preflight = (origin, method, requested) => req({
      origin, 'access-control-request-method': method,
      'access-control-request-headers': requested
    }, 'OPTIONS');
    const accepted = await invoke(preflight(allowed, 'POST', 'Authorization,Content-Type'), env);
    assert.equal(accepted.status, 204);
    assert.equal(accepted.headers.get('access-control-max-age'), '600');
    assert.match(accepted.headers.get('vary'), /Access-Control-Request-Headers/);
    for (const [origin, meth, head] of [
      [allowed + '.evil.test', 'POST', 'authorization'],
      [allowed, 'PATCH', 'authorization'],
      [allowed, 'POST', 'x-unapproved'],
      [allowed, 'POST', 'authorization,'.repeat(50)]
    ]) {
      assert.equal((await invoke(preflight(origin, meth, head), env)).status, 403);
    }
  });
}
