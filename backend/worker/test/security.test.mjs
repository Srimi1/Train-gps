import test from 'node:test';
import assert from 'node:assert/strict';
import worker from '../src/index.js';
const base = 'https://worker.example';
const admin = { authorization: 'Bearer strong-test-secret' };
const secret = 'strong-test-secret';

test('public survey disabled unless deployment explicitly opts in', async () => {
  const response = await worker.fetch(new Request(base + '/v1/samples', {method: 'POST', body: '{}'}), {});
  assert.equal(response.status, 503);
  assert.equal((await response.json()).error, 'survey_disabled');
});
test('streamed oversized bodies are rejected even without content-length', async () => {
  const body = new ReadableStream({start(controller) {
    controller.enqueue(new Uint8Array(300 * 1024));
    controller.enqueue(new Uint8Array(300 * 1024));
    controller.close();
  }});
  const request = new Request(base + '/v1/samples', {method: 'POST', body, duplex: 'half'});
  const response = await worker.fetch(request, {ENABLE_PUBLIC_SURVEY: 'true'});
  assert.equal(response.status, 413);
});
test('admin auth does not accept arbitrary token', async () => {
  const response = await worker.fetch(new Request(base + '/v1/packs', {method: 'POST', body: '{}', headers: {authorization: 'Bearer wrong'}}), {ADMIN_TOKEN: secret});
  assert.equal(response.status, 401);
});
test('pack publication rejects traversals, insecure URLs and missing checksums', async () => {
  for (const pack of [
    {version: '../../escape', url: base + '/pack', sha256: 'a'.repeat(64), size: 4096},
    {version: '2026.12.4', url: 'http://worker.example/pack', sha256: 'a'.repeat(64), size: 4096},
    {version: '2026.12.4', url: 'https://user@worker.example/pack', sha256: 'a'.repeat(64), size: 4096},
    {version: '2026.12.4', url: base + '/pack', size: 4096}
  ]) {
    const response = await worker.fetch(new Request(base + '/v1/packs', {method: 'POST', headers: admin, body: JSON.stringify(pack)}), {ADMIN_TOKEN: secret});
    assert.equal(response.status, 400);
  }
});
test('internal DB error does not disclose error details', async () => {
  const response = await worker.fetch(new Request(base + '/v1/packs/latest'), {DB: {prepare() { throw Error('sensitive config value'); }}});
  assert.equal(response.status, 500);
  assert.deepEqual(await response.json(), {error: 'internal_error'});
});
test('survey coordinates are minimized on server too', async () => {
  let values;
  const statement = {bind(...v) { values = v; return this; }};
  const db = {prepare(sql) {
    if (sql.startsWith('INSERT OR IGNORE')) return statement;
    return {bind() {return this;}, async run() {}};
  }, async batch() {return [{meta: {changes: 1}}];}};
  const payload = {device_id: 'anon-abcd', samples: [[2,1,3,4,25.602345,85.136789,11,Date.now()]]};
  const response = await worker.fetch(new Request(base + '/v1/samples', {method: 'POST', body: JSON.stringify(payload)}), {ENABLE_PUBLIC_SURVEY: 'true', DB: db});
  assert.equal(response.status, 200);
  assert.deepEqual(values.slice(5, 8), [25.602, 85.137, 150]);
});
