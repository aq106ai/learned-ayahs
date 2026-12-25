// When the web app may offer the Android app (core/androidApp.js).
import test from 'node:test';
import assert from 'node:assert/strict';
import { CLOSED_FOR_MS, PLAY_URL, TAKEN, TESTERS_GROUP_URL, isAndroidBrowser, mayOffer, wasAnswered } from '../../static/js/core/androidApp.js';

const PHONE = 'Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Mobile Safari/537.36';

test('only a browser on an Android device counts', () => {
  for (const ua of [
    PHONE,
    PHONE.replace(' Mobile', ''), // a tablet
    'Mozilla/5.0 (Android 14; Mobile; rv:146.0) Gecko/146.0 Firefox/146.0',
  ]) assert.equal(isAndroidBrowser(ua), true, ua);
  for (const ua of [
    'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36',
    'Mozilla/5.0 (X11; CrOS x86_64 14541.0.0) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36',
    'Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1',
    'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15', // also an iPad
    'Mozilla/5.0 (Linux; Android 14; Pixel 8 Build/UD1A; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/143.0.0.0 Mobile Safari/537.36',
    '', undefined,
  ]) assert.equal(isAndroidBrowser(ua), false, String(ua));
});

test('closed, it stays away for thirty days; taken, for good', () => {
  const now = Date.UTC(2026, 11, 25);
  const day = 24 * 60 * 60 * 1000;
  assert.equal(CLOSED_FOR_MS, 30 * day);
  assert.equal(wasAnswered(null, now), false);
  assert.equal(wasAnswered('rubbish', now), false);
  assert.equal(wasAnswered(String(now), now), true);
  assert.equal(wasAnswered(String(now - 30 * day + 1), now), true);
  assert.equal(wasAnswered(String(now - 30 * day), now), false);
  assert.equal(wasAnswered(TAKEN, now + 10000 * day), true);
});

test('it keeps out of the way', () => {
  const free = { userAgent: PHONE, installed: false, saved: null, now: 1e12, route: 'player', welcome: false, reciting: false, playing: false };
  assert.equal(mayOffer(free), true);
  assert.equal(mayOffer({ ...free, route: 'surahs' }), true);
  for (const change of [
    { installed: true }, { welcome: true }, { reciting: true }, { playing: true },
    { route: 'android' }, { route: 'video' }, { saved: TAKEN }, { saved: String(1e12 - 1) }, { userAgent: 'X11; Linux x86_64' },
  ]) assert.equal(mayOffer({ ...free, ...change }), false, JSON.stringify(change));
});

test('the links are the group and this app on Google Play', () => {
  assert.equal(new URL(TESTERS_GROUP_URL).host, 'groups.google.com');
  assert.equal(new URL(PLAY_URL).host, 'play.google.com');
  assert.match(PLAY_URL, /com\.quran\.learnedayahs$/);
});
