// Accounts by an emailed code, as on AWS: the page comes from server.py, and api/ and Amazon Cognito are
// answered here by a stand-in that keeps to the same contract (services/emailAuth.js).

import { applyPinChanges, pinnedAyahs } from '../../static/js/core/pins.js';
import { after, before, beforeEach, test } from 'node:test';
import assert from 'node:assert/strict';
import { launchBrowser, openApp, startServer } from './harness.js';

const COGNITO = 'https://cognito-idp.us-east-1.amazonaws.com/';
const EMAIL = 'student@example.com';
let server;
let browser;
let aws;

before(async () => {
  server = await startServer();
  browser = await launchBrowser();
});

after(async () => {
  await browser?.close();
  await server?.stop();
});

const b64 = (value) => Buffer.from(JSON.stringify(value)).toString('base64url');
const empty = () => ({ learned: [], bookmarks: [], pins: {}, settings: {}, progress: {}, revision: 0, updatedAt: null });

class Aws {
  users = new Map(); // email -> { sub, data }
  live = new Map(); // access token -> email
  refresh = new Map(); // refresh token -> email
  code = '12345678';
  slow = 0; // ms before it answers a GET
  down = 0; // the status every call to the API gets, such as 503
  seconds = 3600;
  made = 0;
  calls = [];

  tokens(email, withRefresh = true) {
    const access = `${b64({ alg: 'none' })}.${b64({ sub: this.users.get(email).sub, n: ++this.made })}.x`;
    this.live.set(access, email);
    const out = { AccessToken: access, IdToken: access, ExpiresIn: this.seconds };
    if (withRefresh) this.refresh.set(out.RefreshToken = `refresh-${this.made}`, email);
    return out;
  }

  cognito(action, body) {
    const no = (type) => [400, { __type: type, message: type }];
    assert.equal(body.ClientId, 'web-client');
    if (action === 'RevokeToken') return this.refresh.delete(body.Token) ? [200, {}] : no('NotAuthorizedException');
    if (action === 'RespondToAuthChallenge') {
      const { USERNAME, EMAIL_OTP_CODE } = body.ChallengeResponses;
      return EMAIL_OTP_CODE === this.code ? [200, { AuthenticationResult: this.tokens(USERNAME) }] : no('CodeMismatchException');
    }
    if (body.AuthFlow === 'USER_AUTH') return [200, { ChallengeName: 'EMAIL_OTP', Session: 's' }];
    const email = this.refresh.get(body.AuthParameters.REFRESH_TOKEN);
    return this.users.has(email) ? [200, { AuthenticationResult: this.tokens(email, false) }] : no('NotAuthorizedException');
  }

  api(method, path, headers, body) {
    if (this.down) return [this.down, { message: 'x' }];
    if (path === 'health') return [200, { ok: true, version: 't', audioProxy: false, registrationOpen: true, hasUsers: true, accounts: { kind: 'email', region: 'us-east-1', clientId: 'web-client' } }];
    if (path === 'account/start') {
      const email = body.email.toLowerCase();
      if (!/@.+\./.test(email)) return [400, { error: 'invalid_email', message: '' }];
      if (!this.users.has(email)) this.users.set(email, { sub: `sub-${this.users.size + 1}`, data: empty() });
      return [200, { email }];
    }
    const email = this.live.get((headers.authorization ?? '').replace('Bearer ', ''));
    const user = this.users.get(email);
    if (!user) return [401, { message: 'Unauthorized' }];
    if (path === 'account' && method === 'DELETE') { this.users.delete(email); return [200, { ok: true }]; }
    if (path !== 'data') return [404, { error: 'not_found', message: '' }];
    if (method === 'PUT') {
      const { changes = {}, ...whole } = body;
      Object.assign(user.data, whole);
      const { add = [], remove = [] } = changes.learned ?? {};
      user.data.learned = [...new Set([...user.data.learned.filter((id) => !remove.includes(id)), ...add])].sort((a, b) => a - b);
      if (changes.pins) user.data.pins = applyPinChanges(user.data.pins, changes.pins);
      user.data.bookmarks = pinnedAyahs(user.data.pins);
      Object.assign(user.data.settings, changes.settings);
      user.data.revision += 1;
      user.data.updatedAt = 'now';
    }
    return [200, user.data];
  }

  /** `context.route` for everything this stands in for. */
  setup = async (context) => {
    await context.route((url) => url.origin + url.pathname === server.url, async (route) => { // the page, with CloudFront's one addition to its policy
      const answer = await fetch(server.url);
      const headers = Object.fromEntries([...answer.headers].filter(([name]) => !/^(content-encoding|content-length|connection)$/.test(name)));
      headers['content-security-policy'] = headers['content-security-policy'].replace('connect-src ', `connect-src ${COGNITO.slice(0, -1)} `);
      return route.fulfill({ status: 200, headers, body: await answer.text() });
    });
    const cors = { 'access-control-allow-origin': '*', 'access-control-allow-headers': '*' };
    await context.route(COGNITO, async (route) => {
      const request = route.request();
      if (request.method() === 'OPTIONS') return route.fulfill({ status: 200, headers: cors });
      const action = request.headers()['x-amz-target'].split('.').pop();
      this.calls.push(action);
      const [status, body] = this.cognito(action, request.postDataJSON());
      return route.fulfill({ status, headers: cors, json: body });
    });
    await context.route(`${server.url}api/**`, async (route) => {
      const request = route.request();
      if (this.slow && request.method() === 'GET') await new Promise((resolve) => { setTimeout(resolve, this.slow); });
      const [status, body] = this.api(request.method(), request.url().split('/api/')[1], request.headers(), request.postDataJSON());
      return route.fulfill({ status, json: body });
    });
  };
}

beforeEach(() => { aws = new Aws(); });

const open = (options = {}) => openApp(browser, server, { path: 'surahs', query: '?test', setup: aws.setup, ...options });
const store = async (page, work, arg) => (await page.evaluateHandle(() => window.__app.store)).evaluate(work, arg);
const learned = (page) => store(page, (s) => [...s.learned].sort((a, b) => a - b));

async function signIn(page, email = EMAIL, { answer = null } = {}) {
  await page.evaluate(() => { location.hash = '#/account'; });
  await page.fill('[data-testid=email]', email);
  await page.click('[data-testid=auth-submit]');
  await page.fill('[data-testid=code]', aws.code);
  await page.click('[data-testid=auth-submit]');
  if (answer) await page.click(`.dialog button:has-text("${answer}")`);
  await page.waitForSelector('.player');
}

test('a new account keeps what the browser had, and brings it to another device', async () => {
  const a = await open({ learned: [1, 2, 3] });
  await signIn(a.page, ' Student@Example.com ');
  assert.deepEqual(aws.users.get(EMAIL).data.learned, [1, 2, 3]);
  const b = await open();
  await signIn(b.page);
  assert.deepEqual(await learned(b.page), [1, 2, 3]);
  // Marks made on both at once all stay.
  await store(a.page, (s) => { s.toggleLearned(10); return s.flush(); });
  await store(b.page, (s) => { s.toggleLearned(1); return s.flush(); });
  assert.deepEqual(aws.users.get(EMAIL).data.learned, [2, 3, 10]);
  // Reloaded, it is still signed in.
  await a.page.reload();
  await a.page.waitForSelector('.player');
  assert.deepEqual([await store(a.page, (s) => s.user.username), await learned(a.page)], [EMAIL, [2, 3, 10]]);
  for (const x of [a, b]) {
    assert.deepEqual(x.errors, []);
    await x.context.close();
  }
});

test('pins made before signing in to an older account are offered on their own too', async () => {
  aws.users.set(EMAIL, { sub: 's', data: { ...empty(), learned: [50], settings: { seenIntro: true }, revision: 3, updatedAt: 'then' } });
  const { page, context, errors } = await open();
  await store(page, (s) => s.addPin(300, 'Mine'));
  await page.evaluate(() => { location.hash = '#/account'; });
  await page.fill('[data-testid=email]', EMAIL);
  await page.click('[data-testid=auth-submit]');
  await page.fill('[data-testid=code]', aws.code);
  await page.click('[data-testid=auth-submit]');
  await page.click('.dialog button:text-is("Add")');
  await page.waitForSelector('.player');
  assert.deepEqual(await store(page, (s) => s.listPins().map((pin) => [pin.ayah, pin.name])), [[300, 'Mine']]);
  assert.deepEqual(errors, []);
  await context.close();
});

test('an older account asks before adding this browser’s ayahs', async () => {
  aws.users.set(EMAIL, { sub: 's', data: { ...empty(), learned: [50], settings: { seenIntro: true }, revision: 3, updatedAt: 'then' } });
  const { page, context, errors } = await open({ learned: [1, 2] });
  await page.evaluate(() => { location.hash = '#/account'; });
  await page.fill('[data-testid=email]', EMAIL);
  await page.click('[data-testid=auth-submit]');
  await page.fill('[data-testid=code]', aws.code);
  await page.click('[data-testid=auth-submit]');
  await page.click('.dialog button:has-text("Add 2 ayahs")');
  await page.waitForSelector('.player');
  await store(page, (s) => s.flush());
  assert.deepEqual(aws.users.get(EMAIL).data.learned, [1, 2, 50]);
  assert.deepEqual(errors, []);
  await context.close();
});

test('mistakes are explained: a wrong address, a wrong code, a new code, another address', async () => {
  const { page, context, errors } = await open({ path: 'account' });
  const error = () => page.textContent('[data-testid=auth-error]:not([hidden])');
  await page.fill('[data-testid=email]', 'a@b');
  await page.click('[data-testid=auth-submit]');
  assert.match(await error(), /Check the email address/);
  await page.fill('[data-testid=email]', EMAIL);
  aws.down = 429;
  await page.click('[data-testid=auth-submit]');
  await page.waitForSelector('[data-testid=auth-error]:has-text("Too many tries")');
  aws.down = 0;
  await page.click('[data-testid=auth-submit]');
  await page.waitForSelector('[data-testid=code]');
  assert.match(await page.textContent('#view'), /We sent a code to student@example\.com/);
  await page.fill('[data-testid=code]', '00000000');
  await page.click('[data-testid=auth-submit]');
  assert.match(await error(), /That code is not right/);
  await page.click('[data-testid=auth-again]');
  await page.waitForSelector('.toast:has-text("A new code")');
  await page.click('[data-testid=auth-back]');
  assert.equal(await page.inputValue('[data-testid=email]'), EMAIL);
  assert.equal(await store(page, (s) => s.user), null);
  assert.equal(await page.locator('input[type=password]').count(), 0);
  assert.deepEqual(errors, []);
  await context.close();
});

test('a token that ran out is renewed, and one ended early does not sign anyone out', async () => {
  aws.seconds = 30; // less than what is left for the way
  const { page, context, errors } = await open({ learned: [1] });
  await signIn(page);
  await store(page, (s) => { s.toggleLearned(5); return s.flush(); });
  assert.ok(aws.calls.filter((c) => c === 'InitiateAuth').length > 1, 'renewed');
  aws.seconds = 3600;
  await store(page, (s) => s.pull());
  aws.live.clear();
  await store(page, (s) => { s.toggleLearned(6); return s.flush(); });
  assert.deepEqual([aws.users.get(EMAIL).data.learned, await store(page, (s) => s.syncState)], [[1, 5, 6], 'synced']);
  assert.deepEqual(errors, []);
  await context.close();
});

test('with the server down a guest carries on, and someone signed in keeps the list and saves later', async () => {
  const { page, context, errors } = await open({ learned: [1] });
  await signIn(page);
  aws.down = 404; // the accounts disconnected from the site
  await page.reload();
  await page.waitForSelector('.player');
  assert.deepEqual([await store(page, (s) => s.user.username), await learned(page)], [EMAIL, [1]]);
  aws.down = 503;
  await page.reload();
  await page.waitForSelector('.player');
  await store(page, (s) => { s.toggleLearned(9); return s.flush(); });
  assert.deepEqual([await store(page, (s) => s.user.username), await learned(page)], [EMAIL, [1, 9]]);
  aws.down = 0;
  await store(page, (s) => s.reconnect());
  assert.deepEqual(aws.users.get(EMAIL).data.learned, [1, 9]);
  assert.deepEqual(errors, []);
  await context.close();

  aws.down = 503;
  const guest = await open({ learned: [4] });
  assert.deepEqual([await store(guest.page, (s) => s.user), await learned(guest.page)], [null, [4]]);
  assert.equal(await guest.page.locator('[data-testid=nav-account]').count(), 0);
  assert.deepEqual(guest.errors, []);
  await guest.context.close();
});

test('a slow server: the list on this device shows at once, and the place from another device is still taken up', async () => {
  const { page, context, errors } = await open({ learned: [1, 2, 3] });
  await signIn(page);
  await store(page, (s) => s.flush());
  Object.assign(aws.users.get(EMAIL).data, { learned: [1, 2, 3, 300], progress: { lastGlobalId: 300 } });
  aws.users.get(EMAIL).data.revision += 1;
  aws.slow = 6000;
  await page.reload();
  await page.waitForSelector('.player', { timeout: 5500 });
  assert.deepEqual(await learned(page), [1, 2, 3]);
  await page.waitForFunction(() => window.__app.engine.track?.globalId === 300, null, { timeout: 15_000 });
  assert.deepEqual(await learned(page), [1, 2, 3, 300]);
  assert.deepEqual(errors, []);
  await context.close();
});

test('signing out ends the session on the server and takes the account’s list off this device', async () => {
  const { page, context, errors } = await open({ learned: [1, 2] });
  await signIn(page);
  await store(page, (s) => s.noteMistake({ id: 1, word: 0, kind: 'forgotten' }));
  await page.evaluate(() => { location.hash = '#/account'; });
  await page.click('[data-testid=sign-out]');
  await page.waitForSelector('[data-testid=email]');
  await page.waitForTimeout(200);
  assert.equal(aws.refresh.size, 0);
  const kept = await page.evaluate(() => Object.keys(localStorage).filter((key) => /tokens|user:/.test(key)));
  assert.deepEqual(kept, []);
  assert.deepEqual(aws.users.get(EMAIL).data.learned, [1, 2], 'the account keeps its own');
  assert.deepEqual(errors, []);
  await context.close();
});

test('deleting asks for a new code; other devices are then signed out', async () => {
  const a = await open({ learned: [1] });
  await signIn(a.page);
  const b = await open();
  await signIn(b.page);
  await a.page.evaluate(() => { location.hash = '#/account'; });
  await a.page.click('[data-testid=delete-account]');
  await a.page.fill('.dialog [data-testid=code]', '1');
  await a.page.click('.dialog .btn.danger');
  await a.page.waitForSelector('.dialog [data-testid=auth-error]:not([hidden])');
  assert.ok(aws.users.has(EMAIL), 'a wrong code deletes nothing');
  await a.page.fill('.dialog [data-testid=code]', aws.code);
  await a.page.click('.dialog .btn.danger');
  await a.page.waitForSelector('[data-testid=email]');
  assert.ok(!aws.users.has(EMAIL));
  await store(b.page, (s) => s.pull());
  assert.equal(await store(b.page, (s) => s.user), null);
  for (const x of [a, b]) {
    assert.deepEqual(x.errors, []);
    await x.context.close();
  }
});

test('two tabs: whoever signs in next in one never gets what the other had marked for its own account', async () => {
  const one = await open({ learned: [1] });
  await signIn(one.page);
  const two = await open({ context: one.context });
  assert.equal(await store(two.page, (s) => s.user.username), EMAIL);
  aws.down = 503; // so that the mark waits
  await store(two.page, (s) => { s.toggleLearned(77); return s.flush(); });
  aws.down = 0;
  await one.page.evaluate(() => { location.hash = '#/account'; });
  await one.page.click('[data-testid=sign-out]');
  await one.page.waitForSelector('[data-testid=email]');
  // The list this browser had went into the first account: whoever comes next is asked, and says no.
  await signIn(one.page, 'other@example.com', { answer: 'Keep account as is' });
  assert.deepEqual(aws.users.get('other@example.com').data.learned, []);
  await store(two.page, (s) => s.reconnect());
  assert.equal(await store(two.page, (s) => s.user), null);
  await two.page.waitForSelector('.toast:has-text("You have been signed out")');
  await store(one.page, (s) => { s.toggleLearned(5); return s.flush(); });
  assert.ok(!aws.users.get('other@example.com').data.learned.includes(77));
  assert.equal(await store(one.page, (s) => s.user.username), 'other@example.com', 'that sign-in stands');
  await signIn(two.page);
  assert.ok(aws.users.get(EMAIL).data.learned.includes(77), 'kept for the account it was meant for');
  assert.deepEqual([one.errors, two.errors], [[], []]);
  await one.context.close();
});

test('a sign-in that ended while the app was closed says so, and what was marked since comes back', async () => {
  const { page, context, errors } = await open({ learned: [1] });
  await signIn(page);
  aws.down = 503;
  await store(page, (s) => { s.toggleLearned(9); return s.flush(); });
  aws.down = 0;
  aws.live.clear();
  aws.refresh.clear();
  await page.reload();
  await page.waitForSelector('.toast:has-text("You have been signed out")');
  await signIn(page);
  assert.deepEqual([aws.users.get(EMAIL).data.learned, await learned(page)], [[1, 9], [1, 9]]);
  assert.deepEqual(errors, []);
  await context.close();
});

test('making a video and settings do not take this server for one that relays audio', async () => {
  const { page, context, errors } = await open({ learned: [1] });
  await page.evaluate(() => { location.hash = '#/settings'; });
  await page.waitForSelector('[data-testid=export]');
  assert.doesNotMatch(await page.textContent('#view'), /Stream directly from everyayah/);
  assert.deepEqual(errors, []);
  await context.close();
});

test('both steps and the account fit a small phone in every language', async () => {
  for (const locale of ['en-GB', 'ur', 'ar', 'id']) {
    aws = new Aws();
    const context = await browser.newContext({ serviceWorkers: 'block', locale, viewport: { width: 320, height: 640 }, isMobile: true, hasTouch: true });
    await context.addInitScript(() => localStorage.getItem('la:v1:guest') ?? localStorage.setItem('la:v1:guest', '{"learned":[1],"settings":{"seenIntro":true}}'));
    const { page, errors } = await open({ context, path: 'account' });
    const fits = async (name) => {
      assert.ok(await page.evaluate(() => document.documentElement.scrollWidth) <= 320, `${locale}: ${name}`);
      if (process.env.SHOTS) await page.screenshot({ path: `${process.env.SHOTS}/acc-${locale}-${name}.png` });
    };
    await page.waitForSelector('[data-testid=email]');
    await fits('1');
    await page.fill('[data-testid=email]', 'a.rather.long.name.for.an.address@students.example.com');
    await page.click('[data-testid=auth-submit]');
    await page.waitForSelector('[data-testid=code]');
    await fits('2');
    await page.fill('[data-testid=code]', aws.code);
    await page.click('[data-testid=auth-submit]');
    await page.waitForSelector('.player');
    await page.evaluate(() => { location.hash = '#/account'; });
    await page.waitForSelector('[data-testid=sign-out]');
    await fits('3');
    await page.click('[data-testid=delete-account]');
    await page.waitForSelector('.dialog [data-testid=code]');
    await fits('4');
    await page.click('.dialog .btn:not(.danger)');
    assert.deepEqual(errors, []);
    await context.close();
  }
});
