// The portable "learned-ayahs" file shared with the Android app (port of LearnedAyahsExport.kt):
//
//   { "format": "learned-ayahs", "version": 1, "exportedAt": "2026-07-17T06:00:00Z",
//     "count": 1842, "ayahs": ["1", "2:255", "36:1-83"] }
//
// References rather than raw ids, so the file stays readable, hand-editable and writable by an
// LLM. Parsing is deliberately lenient: anything the reference grammar understands is accepted,
// including a bare list of ids or refs.
//
// Pins come with it in "pins": [{ "ayah": "2:255", "name": "Morning" }], and their ayahs once more in "bookmarks"
// (same reference grammar), which is all that an app from before the pins knows of them, and all that its files have.

import { TOTAL_AYAHS, globalToSurahAyah, isValidGlobalId } from './quran.js';
import { formatRefs, parseRefs } from './ayahRef.js';
import { cleanName, pinnedAyahs } from './pins.js';

export const FORMAT = 'learned-ayahs';
export const VERSION = 1;

const utcStamp = (now) => now.toISOString().replace(/\.\d{3}Z$/, 'Z');

/**
 * @param {Iterable<number>} ids learned global ids
 * @param {{now?: Date, pins?: Array<{ayah: number, name: string}>}} [options]
 */
export function exportLearned(ids, { now = new Date(), pins = [] } = {}) {
  const set = new Set(ids);
  const doc = {
    format: FORMAT,
    version: VERSION,
    exportedAt: utcStamp(now),
    count: set.size,
    ayahs: formatRefs(set),
  };
  if (pins.length) {
    doc.bookmarks = formatRefs(new Set(pinnedAyahs(pins)));
    doc.pins = pins.map(({ ayah, name }) => ({ ayah: globalToSurahAyah(ayah).join(':'), ...(name ? { name } : {}) }));
  }
  return JSON.stringify(doc, null, 2);
}

/** Suggested download name, e.g. LearnedAyahs-2026-10-05.json (local date, like Android). */
export function suggestedFileName(now = new Date()) {
  const pad = (n) => String(n).padStart(2, '0');
  return `LearnedAyahs-${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}.json`;
}

function fromArray(array) {
  const ids = new Set();
  const unparsed = [];
  for (const value of array) {
    if (typeof value === 'number' && Number.isInteger(value)) {
      if (value >= 1 && value <= TOTAL_AYAHS) ids.add(value);
      else unparsed.push(String(value));
    } else if (typeof value === 'string') {
      const parsed = parseRefs(value);
      parsed.ids.forEach((id) => ids.add(id));
      unparsed.push(...parsed.unparsed);
    } else {
      unparsed.push(String(value));
    }
  }
  return { ids: new Set([...ids].sort((a, b) => a - b)), unparsed };
}

function tryJson(text) {
  try {
    return { ok: true, value: JSON.parse(text) };
  } catch {
    return { ok: false };
  }
}

const isPlainObject = (v) => v !== null && typeof v === 'object' && !Array.isArray(v);

/** The pins of a file, and one for each bookmark that has none: a file from before the pins has only these. */
function parsePins(doc) {
  const pins = [];
  for (const pin of Array.isArray(doc.pins) ? doc.pins : []) {
    const ids = [...fromArray([pin?.ayah]).ids];
    if (ids.length === 1) pins.push({ ayah: ids[0], name: cleanName(typeof pin.name === 'string' ? pin.name : '') });
  }
  const named = new Set(pinnedAyahs(pins));
  const bookmarks = Array.isArray(doc.bookmarks) ? [...fromArray(doc.bookmarks).ids] : [];
  return [...pins, ...bookmarks.filter((ayah) => !named.has(ayah)).map((ayah) => ({ ayah, name: '' }))];
}

/** Same contract as the Android parser: learned ids plus the tokens it could not read. */
export function parseLearned(text) {
  const json = tryJson(text);
  if (json.ok && isPlainObject(json.value)) {
    for (const key of ['ayahs', 'learnedAyahs']) {
      if (Array.isArray(json.value[key])) return fromArray(json.value[key]);
    }
  }
  if (json.ok && Array.isArray(json.value)) return fromArray(json.value);
  // Free text: a pasted LLM reply or a hand-typed list. The grammar strips JSON punctuation.
  return parseRefs(text);
}

/**
 * Learned ayahs from the Qur'an-app library export that the project's original (since removed) desktop player read
 * (`quran_library … .json`): every non-deleted folder titled "… Every Learned Ayah …".
 */
function parseQuranLibrary(doc) {
  const folders = new Set(
    doc.folders
      .filter((f) => f && !f.is_deleted && String(f.title ?? '').includes('Every Learned Ayah'))
      .map((f) => f.id),
  );
  const ids = new Set();
  for (const item of doc.items) {
    if (item && !item.is_deleted && folders.has(item.folder_id) && isValidGlobalId(item.id)) {
      ids.add(item.id);
    }
  }
  return { ids: new Set([...ids].sort((a, b) => a - b)), unparsed: [] };
}

/**
 * Everything an import file can carry. Recognises, in order: this app's / the Android app's
 * export, a quran_library export, a bare array, and finally free text.
 *
 * @returns {{kind: string, learned: {ids: Set<number>, unparsed: string[]},
 *            pins: Array<{ayah: number, name: string}>}}
 */
export function parseImport(text) {
  const json = tryJson(text);
  if (json.ok && isPlainObject(json.value)) {
    const doc = json.value;
    if (Array.isArray(doc.folders) && Array.isArray(doc.items)) {
      return { kind: 'quran-library', learned: parseQuranLibrary(doc), pins: [] };
    }
    return { kind: doc.format === FORMAT ? FORMAT : 'json', learned: parseLearned(text), pins: parsePins(doc) };
  }
  return { kind: json.ok ? 'list' : 'text', learned: parseLearned(text), pins: [] };
}

/** The prompt the "Add by description" screen copies; mirrors the Android wording. */
export function llmPrompt() {
  return [
    "I am tracking which ayahs of the Qur'an I have memorised.",
    '',
    'Convert my description below into JSON of exactly this shape, and reply with the JSON only:',
    '',
    '{',
    `  "format": "${FORMAT}",`,
    `  "version": ${VERSION},`,
    '  "ayahs": ["2:255", "36:1-83", "112", "78-114"]',
    '}',
    '',
    'Reference rules:',
    '- "2:255"    a single ayah (surah:ayah)',
    '- "36:1-83"  a range of ayahs within a surah',
    '- "112"      an entire surah',
    '- "78-114"   a range of entire surahs',
    'Use surah numbers (1-114), not names. Do not include ayahs I did not mention.',
    '',
    'My description:',
    '',
  ].join('\n');
}
