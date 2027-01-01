// Recite & review's options, and what they make of the end of an ayah. Android: recite/ReciteOptions.kt;
// change both, with their tests.
//
// Left alone they are what Recite & review always did: words hidden, and on to the next ayah.

export const ReciteWords = Object.freeze({ HIDDEN: 'HIDDEN', DIMMED: 'DIMMED' });
export const ReciteRepeat = Object.freeze({ OFF: 'OFF', AYAH: 'AYAH', SURAH: 'SURAH' });
/** Only asked with a repeat on: until the student stops, or until a time round without a mistake. */
export const ReciteUntil = Object.freeze({ STOP: 'STOP', CLEAN: 'CLEAN' });

/** After this many times round with a mistake, there is a way on. */
export const TRIES = 3;

const oneOf = (kinds, value, fallback) => (Object.values(kinds).includes(value) ? value : fallback);

/** As saved, or what it was before there was a choice. */
export const reciteOptions = (settings) => ({
  words: oneOf(ReciteWords, settings.reciteWords, ReciteWords.HIDDEN),
  repeat: oneOf(ReciteRepeat, settings.reciteRepeat, ReciteRepeat.OFF),
  until: oneOf(ReciteUntil, settings.reciteUntil, ReciteUntil.STOP),
});

/**
 * What the player has around an ayah. `surah`: the ayahs of its surah that are being recited, in order.
 * `following`: the ayah after it, or null. `beyond`: the first one after its surah, or null.
 * @typedef {{surah: object[], following: object|null, beyond: object|null}} Around
 */

/**
 * The ayah to go on to without being asked, once `track` is over, or null to end there. It may be the same
 * one. `clean`: no word of it was wrong, given or looked at. `pass`: this time round the surah, this ayah
 * included: `whole` when it began at the surah's first ayah, `clean` as for an ayah. `offers(track)`: not
 * every ayah can be recited here; a surah on repeat goes past those, anything else ends there.
 */
export function afterAyah({ repeat, until }, track, { surah, following, beyond }, { clean, pass, offers }) {
  const open = (t) => (t && offers(t) ? t : null);
  if (repeat === ReciteRepeat.AYAH && (until === ReciteUntil.STOP || !clean)) return track;
  if (repeat === ReciteRepeat.SURAH) {
    const ayahs = surah.filter(offers);
    const next = ayahs.find((t) => t.globalId > track.globalId);
    if (next) return next;
    return until === ReciteUntil.CLEAN && pass.whole && pass.clean ? open(beyond) : ayahs[0] ?? null;
  }
  return open(following);
}

/** Where "go on" leads someone whose tries keep having a mistake in them, or null while it is not offered. */
export function wayOn({ repeat, until }, { following, beyond }, { tries, offers }) {
  if (repeat === ReciteRepeat.OFF || until !== ReciteUntil.CLEAN || tries < TRIES) return null;
  const to = repeat === ReciteRepeat.AYAH ? following : beyond;
  return to && offers(to) ? to : null;
}
