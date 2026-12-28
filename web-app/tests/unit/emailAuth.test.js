// Whose tokens a page uses (services/emailAuth.js), against a stand-in for Amazon Cognito. The whole way through
// the pages is in tests/e2e/emailAccounts.test.js.

import assert from 'node:assert/strict';
import { beforeEach, test } from 'node:test';

const KEY = 'la:v1:tokens';
const stored = new Map();
globalThis.localStorage = { getItem: (k) => stored.get(k) ?? null, setItem: (k, v) => stored.set(k, v), removeItem: (k) => stored.delete(k) };

let calls;
let during; // happens while Cognito is answering
let refused;
globalThis.fetch = async (url, { headers, body }) => {
  const action = headers['X-Amz-Target'].split('.').pop();
  calls.push([action, JSON.parse(body)]);
  during?.();
  const [status, answer] = refused ? [400, { __type: 'NotAuthorizedException' }] : [200, { AuthenticationResult: { AccessToken: 'renewed', ExpiresIn: 3600 } }];
  return { ok: status === 200, status, text: async () => JSON.stringify(answer) };
};

const { emailAuth } = await import('../../static/js/services/emailAuth.js');

const save = (id, { until = Date.now() + 3600_000, refresh = `refresh-${id}`, access = `access-${id}` } = {}) => stored.set(KEY, JSON.stringify({ id, email: `${id}@example.com`, access, refresh, until }));
const refusal = { status: 401, code: 'signed_out' };

beforeEach(() => {
  stored.clear();
  calls = [];
  during = null;
  refused = false;
  save('a');
  emailAuth.use({ kind: 'email', region: 'us-east-1', clientId: 'c' });
  assert.equal(emailAuth.user().id, 'a');
});

test('a page never uses the tokens of somebody who signed in meanwhile in another tab', async () => {
  assert.equal(await emailAuth.token(), 'access-a');
  save('b');
  await assert.rejects(emailAuth.token(), refusal);
  await assert.rejects(emailAuth.token({ fresh: true }), refusal);
  assert.deepEqual(calls, [], 'and does not renew them');
  emailAuth.signOut(); // what the store does next
  assert.equal(JSON.parse(stored.get(KEY)).id, 'b', 'b stays signed in');
  assert.deepEqual(calls, []);
});

test('nor when that happens while its own are being renewed', async () => {
  save('a', { until: 0 });
  during = () => save('b');
  await assert.rejects(emailAuth.token(), refusal);
  assert.equal(JSON.parse(stored.get(KEY)).access, 'access-b');
});

test('the same person signed in again in another tab: this page carries on with the new tokens', async () => {
  save('a', { until: 0 });
  refused = true; // the old session was ended there
  during = () => save('a', { refresh: 'second', access: 'access-2' });
  assert.equal(await emailAuth.token(), 'access-2');
  during = null;
  save('a', { until: 0 });
  await assert.rejects(emailAuth.token(), refusal, 'ended, with nothing newer');
});

test('tokens that ran out are renewed once, however many ask, and signing out ends them', async () => {
  save('a', { until: 0 });
  assert.deepEqual(await Promise.all([emailAuth.token(), emailAuth.token()]), ['renewed', 'renewed']);
  assert.equal(calls.length, 1);
  assert.equal(JSON.parse(stored.get(KEY)).refresh, 'refresh-a', 'the long-lived one stays');
  emailAuth.signOut();
  assert.equal(stored.has(KEY), false);
  assert.deepEqual(calls.at(-1), ['RevokeToken', { ClientId: 'c', Token: 'refresh-a' }]);
});
