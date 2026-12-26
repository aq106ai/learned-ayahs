// Moving house: the web app's own address, and taking a list there from its first one on GitHub Pages.
// A browser keeps a list for one address only, so the list travels in the link, after the "#": browsers
// send that part to no server. Pure, so it is unit-tested; views/move.js draws the card and asks.

import { WEB_APP_URL } from '../video/plan.js';
import { formatRefs, parseRefs } from './ayahRef.js';

/** Where the app lived first. It stays up: shared videos and images carry its QR code. */
const OLD_HOST = 'aq106ai.github.io';

/** The route that a list arrives by: #/bring/<learned>/<bookmarks>. */
export const BRING = 'bring';
const NONE = '-';

export const isOldAddress = (hostname) => hostname === OLD_HOST;

/** The new address, with the list when there is one: the same references as in an export. */
export function moveUrl({ learned, bookmarks }) {
  if (!learned.size && !bookmarks.size) return WEB_APP_URL;
  const part = (ids) => formatRefs(ids).join(',') || NONE;
  return `${WEB_APP_URL}#/${BRING}/${part(learned)}/${part(bookmarks)}`;
}

/** What a link brought. Anyone can write one, so only real ayahs count, and views/move.js asks first. */
export function readBrought([learned = NONE, bookmarks = NONE] = []) {
  return { learned: parseRefs(learned).ids, bookmarks: parseRefs(bookmarks).ids };
}
