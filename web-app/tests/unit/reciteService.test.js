import { test } from 'node:test';
import assert from 'node:assert/strict';
import { downloadMegabytes, modelTier, offersAyah } from '../../static/js/services/recite.js';

const nav = (userAgent, more = {}) => ({ userAgent, ...more });
const WINDOWS = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/140.0 Safari/537.36';
const MAC = 'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 Version/18.0 Safari/605.1.15';
const IPHONE = 'Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 Mobile/15E148 Safari/604.1';
const ANDROID = 'Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 Chrome/140.0 Mobile Safari/537.36';

test('computers get the larger model; phones, tablets and small memories the smaller', () => {
  assert.equal(modelTier(nav(WINDOWS, { deviceMemory: 8, userAgentData: { mobile: false } })), 'full');
  assert.equal(modelTier(nav(MAC, { maxTouchPoints: 0 })), 'full');
  assert.equal(modelTier(nav(MAC, { maxTouchPoints: 5 })), 'lite', 'an iPad says it is a Mac');
  assert.equal(modelTier(nav(IPHONE)), 'lite');
  assert.equal(modelTier(nav(ANDROID, { deviceMemory: 8, userAgentData: { mobile: true } })), 'lite');
  assert.equal(modelTier(nav(WINDOWS, { deviceMemory: 2 })), 'lite');
});

test('the size stated before the download covers the model and the engine', () => {
  assert.equal(downloadMegabytes('full'), 91);
  assert.equal(downloadMegabytes('lite'), 48);
});

test('not offered where the reference divides the ayah differently', () => {
  assert.equal(offersAyah(2, 181), false);
  assert.equal(offersAyah(37, 130), false);
  assert.equal(offersAyah(112, 1), true);
});
