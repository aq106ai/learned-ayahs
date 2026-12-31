// The translation and word meanings that go with the app's language (core/contentLanguage.js); the same cases as
// LanguageContentTest.kt.
import test, { beforeEach } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import path from 'node:path';
import { contentFor, contentIsBehind, contentIsHidden, followLanguage, languageChosen } from '../../static/js/core/contentLanguage.js';
import { TapChoice, chooseTap, tapChoice } from '../../static/js/views/tapMenu.js';
import { ASSETS } from './helpers.js';

const catalog = JSON.parse(readFileSync(path.join(ASSETS, 'content_catalog.json'), 'utf8'));
const ENGLISH = { translationEdition: 'en-saheeh', wordMeaningLanguage: 'en', showWordTranslations: true, showAyahTranslation: false };
const fakeStore = (settings) => ({ settings: { ...settings }, setSetting(key, value) { this.settings = { ...this.settings, [key]: value }; } });

beforeEach(() => {
  const kept = new Map();
  globalThis.localStorage = { getItem: (k) => kept.get(k) ?? null, setItem: (k, v) => kept.set(k, String(v)), removeItem: (k) => kept.delete(k) };
});

test('each language brings its own, and another edition in the same language stays', () => {
  assert.deepEqual(contentFor(catalog, 'ur', ENGLISH).settings, { translationEdition: 'qc-234', wordMeaningLanguage: 'ur' });
  assert.deepEqual(contentFor(catalog, 'id', ENGLISH).settings, { translationEdition: 'qc-33', wordMeaningLanguage: 'id' });
  assert.deepEqual(contentFor(catalog, 'ur', { ...ENGLISH, translationEdition: 'qc-54' }).settings, { wordMeaningLanguage: 'ur' });
  assert.deepEqual(contentFor(catalog, 'en', { ...ENGLISH, translationEdition: 'qc-54' }).settings, { translationEdition: 'en-saheeh', wordMeaningLanguage: 'en' });
});

test('Arabic hides both, and the next language shows what was shown before', () => {
  const store = fakeStore({ ...ENGLISH, showWordTranslations: false, showAyahTranslation: true });
  followLanguage(store, catalog, 'ar');
  assert.deepEqual([store.settings.showWordTranslations, store.settings.showAyahTranslation, contentIsHidden()], [false, false, true]);
  languageChosen(); // Arabic once more
  assert.equal(contentIsBehind('ar'), true);
  followLanguage(store, catalog, 'ar');
  followLanguage(store, catalog, 'ur');
  assert.deepEqual([store.settings.showWordTranslations, store.settings.showAyahTranslation, contentIsHidden()], [false, true, false]);
});

test('they are behind for someone new, when the language changes and when it is chosen again, and never at an update', () => {
  assert.equal(contentIsBehind('ur', { fresh: false }), false, 'someone from before');
  assert.equal(contentIsBehind('ur'), false);
  assert.equal(contentIsBehind('id'), true, 'the browser has another language now');
  followLanguage(fakeStore(ENGLISH), catalog, 'id');
  assert.equal(contentIsBehind('id'), false);
  languageChosen();
  assert.equal(contentIsBehind('id'), true);
  localStorage.removeItem('la.contentLanguage');
  assert.equal(contentIsBehind('en', { fresh: true }), false);
  localStorage.removeItem('la.contentLanguage');
  assert.equal(contentIsBehind('ur', { fresh: true }), true);
  assert.equal(contentIsBehind('ur', { fresh: false }), true, 'until it is done, at a later visit too');
});

test('a tap has three answers, whatever was saved before there were three', () => {
  assert.equal(tapChoice({ tapToAdvance: true, tapAsks: true }), TapChoice.OPTIONS);
  assert.equal(tapChoice({ tapToAdvance: true, tapAsks: false }), TapChoice.NEXT);
  assert.equal(tapChoice({ tapToAdvance: false, tapAsks: false }), TapChoice.NOTHING);
  assert.equal(tapChoice({ tapToAdvance: false, tapAsks: true }), TapChoice.NOTHING);
  const store = fakeStore({ tapToAdvance: false, tapAsks: false });
  for (const choice of [TapChoice.OPTIONS, TapChoice.NEXT, TapChoice.NOTHING, TapChoice.OPTIONS]) {
    chooseTap(store, choice);
    assert.equal(tapChoice(store.settings), choice);
  }
});
