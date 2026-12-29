// Moving house: the web app's own address, and taking a list there from its first one on GitHub Pages.
// A browser keeps a list for one address only, so the list travels in the link, after the "#": browsers
// send that part to no server. Pure, so it is unit-tested; views/move.js draws the card and asks.

import { WEB_APP_URL } from '../video/plan.js';
import { formatRefs, parseRefs } from './ayahRef.js';
import { cleanName, pinnedAyahs } from './pins.js';
import { globalToSurahAyah } from './quran.js';

/** Where the app lived first. It stays up: shared videos and images carry its QR code. */
const OLD_HOST = 'aq106ai.github.io';

/** The route that a list arrives by: #/bring/<learned>/<pinned ayahs>/<names of pins, as 2:255=Morning>. */
export const BRING = 'bring';
const NONE = '-';

export const isOldAddress = (hostname) => hostname === OLD_HOST;

/** The new address, with the list when there is one: the same references as in an export. */
export function moveUrl({ learned, pins }) {
  if (!learned.size && !pins.length) return WEB_APP_URL;
  const part = (ids) => formatRefs(ids).join(',') || NONE;
  // The router takes a part of the address apart once, and a name must not be cut at a comma of its own.
  const names = pins.filter((pin) => pin.name).map((pin) => `${globalToSurahAyah(pin.ayah).join(':')}=${encodeURIComponent(pin.name)}`);
  return `${WEB_APP_URL}#/${BRING}/${part(learned)}/${part(new Set(pinnedAyahs(pins)))}${names.length ? `/${encodeURIComponent(names.join(','))}` : ''}`;
}

/** What a link brought. Anyone can write one, so only real ayahs count, and views/move.js asks first. */
export function readBrought([learned = NONE, bookmarks = NONE, names = ''] = []) {
  const pins = [];
  for (const [, ref, name] of names.matchAll(/([\d:]+)=([^,]*)/g)) {
    const ids = [...parseRefs(ref).ids];
    if (ids.length === 1) pins.push({ ayah: ids[0], name: cleanName(decoded(name)) });
  }
  const named = new Set(pinnedAyahs(pins));
  for (const ayah of parseRefs(bookmarks).ids) if (!named.has(ayah)) pins.push({ ayah, name: '' });
  return { learned: parseRefs(learned).ids, pins };
}

function decoded(text) {
  try {
    return decodeURIComponent(text);
  } catch {
    return '';
  }
}
