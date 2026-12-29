// Pins: places in the Qur'an that a person marks, names and moves. Pure, so it is unit-tested.
//
//   { "p3k9x0ab": { ayah: 262, name: "Morning", made: 1767040000000 }, "b255": { ayah: 255, name: "", made: 0 } }
//
// A pin has an id of its own, so that a new name from one device and a move from another both hold, and two
// pins can be on one ayah. `name` is empty until it is given one: it then shows its ayah, and follows it.
// `made` is when, which only a new pin is sent with: what is known of an older one is only what changed.
//
// Before pins there were bookmarks, a list of ayahs. Pages from then, still open or not updated, know only that
// list, and so does an older server. For them it is kept beside the pins, and what they do to it is done to the
// pins (`followBookmarks`). A pin made from a bookmark is called after its ayah ("b255"), so that every page and
// server makes the same one of it.
//
// server.py and the accounts API do the same as this file; Android's is data/PinsStore.kt.

import { isValidGlobalId } from './quran.js';

export const MAX_NAME = 40;
const ID = /^[bp][0-9a-z-]{1,23}$/;

/** A name as it is kept: one line, no spaces around it, not longer than MAX_NAME characters. */
export const cleanName = (name) => [...String(name ?? '').replace(/[\s\p{Cc}]+/gu, ' ').trim()].slice(0, MAX_NAME).join('').trim();

export function newPinId() {
  const letters = '0123456789abcdefghijklmnopqrstuvwxyz';
  return `p${[...crypto.getRandomValues(new Uint8Array(10))].map((n) => letters[n % 36]).join('')}`;
}

function cleanPin(pin) {
  if (!isValidGlobalId(pin?.ayah) || !Number.isSafeInteger(pin.made) || pin.made < 0) return null;
  return { ayah: pin.ayah, name: cleanName(typeof pin.name === 'string' ? pin.name : ''), made: pin.made };
}

export function cleanPins(raw) {
  const out = {};
  for (const [id, pin] of Object.entries(raw && typeof raw === 'object' ? raw : {})) {
    const clean = ID.test(id) ? cleanPin(pin) : null;
    if (clean) out[id] = clean;
  }
  return out;
}

/** The ayahs that have a pin, in order: the bookmarks, for those who know no pins. */
export const pinnedAyahs = (pins) => [...new Set(Object.values(pins).map((pin) => pin.ayah))].sort((a, b) => a - b);

/** Pins in the order they are listed: that of the Qur'an, and on one ayah the older first. */
export const listPins = (pins) => Object.entries(pins)
  .map(([id, pin]) => ({ id, ...pin }))
  .sort((a, b) => a.ayah - b.ayah || a.made - b.made || (a.id < b.id ? -1 : 1));

/** Bookmarks added and removed by a page that knows no pins. */
export function followBookmarks(pins, { add = [], remove = [] }) {
  const gone = new Set(remove);
  const out = Object.fromEntries(Object.entries(pins).filter(([, pin]) => !gone.has(pin.ayah)));
  const pinned = new Set(pinnedAyahs(out));
  for (const ayah of [...new Set(add)].filter((id) => isValidGlobalId(id) && !pinned.has(id)).sort((a, b) => a - b)) {
    let id = `b${ayah}`;
    for (let n = 2; id in out; n++) id = `b${ayah}-${n}`; // the pin of that name has been moved elsewhere
    out[id] = { ayah, name: '', made: 0 };
  }
  return out;
}

/** The pins once `bookmarks`, the whole list, is what such a page or server says is there. */
export const matchBookmarks = (pins, bookmarks) => {
  const there = new Set(bookmarks);
  return followBookmarks(pins, { add: [...there], remove: pinnedAyahs(pins).filter((id) => !there.has(id)) });
};

/** What turns `before` into `after`: a new pin whole, of the others only what changed. Null when nothing does. */
export function pinChanges(before, after) {
  const set = {};
  for (const [id, pin] of Object.entries(after)) {
    const was = before[id];
    const fields = Object.entries(pin).filter(([key, value]) => was?.[key] !== value);
    if (fields.length) set[id] = Object.fromEntries(fields);
  }
  const remove = Object.keys(before).filter((id) => !(id in after));
  return Object.keys(set).length || remove.length ? { set, remove } : null;
}

export function applyPinChanges(pins, { set = {}, remove = [] }) {
  const out = { ...pins };
  for (const id of remove) delete out[id];
  for (const [id, fields] of Object.entries(set)) {
    // A change to a pin that was removed elsewhere has no `made`, and is dropped: removed is removed.
    const pin = ID.test(id) ? cleanPin({ ...out[id], ...fields }) : null;
    if (pin) out[id] = pin;
  }
  return out;
}

/** `first`, and then `then`, as one. */
export function bothPinChanges(first, then) {
  const set = {};
  for (const [id, fields] of Object.entries(first.set)) if (!then.remove.includes(id)) set[id] = fields;
  for (const [id, fields] of Object.entries(then.set)) set[id] = { ...set[id], ...fields };
  return { set, remove: [...new Set([...first.remove.filter((id) => !(id in then.set)), ...then.remove])] };
}
