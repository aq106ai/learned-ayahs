// App state: who is signed in, their learned ayahs, pins, settings and progress.
//
// Local-first, like the Android app: a guest keeps everything in this browser. When server.py is
// present and the user signs in, their account becomes the source of truth and every change is
// saved to it (debounced), while a local copy keeps the app working offline.
//
// Two devices may use one account at once. So what is sent is what changed here since the account's
// data was last seen (`base`), never the whole list, and what comes back is taken with the changes made
// here meanwhile on top. `base` is kept with the local copy: a change made offline outlives a restart.
//
// Two tabs of one browser share the local copy in the same way: each has read it once and holds its own.
// So a tab never writes what it holds over it: it takes in what is there now, puts what was changed in
// this tab since it last looked (`seen`) on top, and writes that. An open tab hears of the others' writes
// (`catchUp`, from main.js), but nothing rests on it, since a phone may have frozen the page.
//
// A session can end by itself, with changes the account has not got yet. They wait on this device
// (`unsaved:…`) for the next sign-in to that account.
//
// Pins (core/pins.js) took the place of bookmarks. A page from before them may still be open: it writes the
// local copy without the pins it does not know, so these have a copy of their own (`pins:…`), and the `pins`
// mark in the other one says that it was written by a page that knows them.
//
// The learned list is the user's and only the user's: nothing is ever marked on their behalf.

import { api, ApiError, soon } from '../services/api.js';
import { emailAuth } from '../services/emailAuth.js';
import { applyPinChanges, bothPinChanges, cleanName, cleanPins, followBookmarks, listPins, matchBookmarks, newPinId, pinChanges, pinnedAyahs } from '../core/pins.js';
import { isValidGlobalId } from '../core/quran.js';

export const DEFAULT_SETTINGS = Object.freeze({
  // Playback (PlayerSettings.kt defaults)
  playbackMode: 'REVISE',
  repeatMode: 'OFF',
  revisionDelaySeconds: 0,
  reciter: 'MAHER_AL_MUAIQLY',
  wordReciter: 'QURAN_COM',
  // Word clips: each word from Quran.com, one at a time, in place of the ayah reciter.
  useWordClips: false,
  // Repeat: Word (the footer's fourth repeat choice): the word being recited repeats.
  repeatWord: false,
  // The reader shows one word at a time instead of the whole ayah.
  wordView: false,
  seekInsideAyahAudio: false,
  // Reading
  // Light for someone new; a saved choice (or an older visit's saved Dark) is kept.
  theme: 'LIGHT',
  showWordTranslations: true,
  ayahOverflowMode: 'AUTO_SCROLL',
  // The whole ayah's translation under the Arabic, in translationEdition.
  showAyahTranslation: false,
  // Content choices, by catalog id (core/catalog.js): never a display name.
  translationEdition: 'en-saheeh',
  wordMeaningLanguage: 'en',
  tafsirEdition: '',
  mushafStyle: 'uthmani-madinah',
  // What the player shows behind the ayah: 'plain', 'matched', 'photos', or one theme key.
  playerBackground: 'plain',
  // Gestures
  swipeToNavigate: true,
  tapToAdvance: true,
  // A tap on the ayah asks what to do (views/tapMenu.js), until "always" is chosen there or in Settings.
  tapAsks: true,
  // Recite & review, web only: shows the microphone button. Nothing is downloaded, and no
  // microphone opened, until it is pressed and the student agrees.
  recite: true,
  // Onboarding
  seenIntro: false,
  // The one-time tips: for someone with nothing marked, at the microphone and at Mark (views/firstTips.js) and
  // in Recite & review (views/tip.js); and for everyone, that a swipe moves between ayahs.
  seenStartTip: false,
  seenReciteTip: false,
  seenSwipeTip: false,
  // Web only: stream from everyayah.com directly instead of the server's audio cache.
  streamDirect: false,
});

export const REVISION_DELAY_CHOICES = [0, 3, 5, 10];

const STORAGE_PREFIX = 'la:v1:';
/** The account that the guest's list of this browser went into when it was made. */
const GUEST_IN = 'guest-in';
/** Before a profile's key: its pins. */
const PINS = 'pins:';
const SAVE_DELAY_MS = 600;
const RETRY_DELAY_MS = 15000;
/** The place moves on with every ayah: two saves a minute will do, and leaving the page saves it too (main.js). */
const PLACE_DELAY_MS = 30000;
/** Words to look at again after Recite & review; the oldest make room. */
const MAX_MISTAKES = 200;
/** Marks a local copy written by a tab that took in the others' changes first; pages from before did not. */
const TABS_MERGED = 2;

function sanitizeIds(values) {
  const out = new Set();
  for (const v of values ?? []) if (isValidGlobalId(v)) out.add(v);
  return out;
}

function sanitizeMistakes(values) {
  return (Array.isArray(values) ? values : [])
    .filter((m) => isValidGlobalId(m?.id) && Number.isInteger(m.word) && m.word >= 0 && typeof m.kind === 'string')
    .map(({ id, word, kind, times }) => ({ id, word, kind, times: Number.isInteger(times) && times > 0 ? times : 1 }))
    .filter((m, i, all) => all.findIndex((o) => o.id === m.id && o.word === m.word) === i)
    .slice(0, MAX_MISTAKES);
}

function sanitizeSettings(raw) {
  const out = { ...DEFAULT_SETTINGS };
  for (const [k, v] of Object.entries(raw ?? {})) {
    if (k in DEFAULT_SETTINGS && typeof v === typeof DEFAULT_SETTINGS[k]) out[k] = v;
  }
  if (!REVISION_DELAY_CHOICES.includes(out.revisionDelaySeconds)) out.revisionDelaySeconds = 0;
  return out;
}

/** The account's data as last seen; an account nothing was ever saved to has none, not even settings. */
const NOTHING_SAVED = { learned: [], pins: {}, settings: {}, progress: {} };

function snapshot({ learned, pins, settings, progress }) {
  return { learned: [...learned], pins: { ...pins }, settings: { ...settings }, progress: { ...progress } };
}

/** What turns `before` into `after`, as PUT /api/data takes it; an empty object when nothing does. */
function changesBetween(before, after) {
  const changes = {};
  const had = new Set(before.learned);
  const has = new Set(after.learned);
  const add = [...has].filter((id) => !had.has(id)).sort((a, b) => a - b);
  const remove = [...had].filter((id) => !has.has(id)).sort((a, b) => a - b);
  if (add.length || remove.length) changes.learned = { add, remove };
  const pins = pinChanges(before.pins, after.pins);
  if (pins) changes.pins = pins;
  const settings = Object.entries(after.settings).filter(([key, value]) => before.settings[key] !== value);
  if (settings.length) changes.settings = Object.fromEntries(settings);
  if (after.progress.lastGlobalId !== (before.progress.lastGlobalId ?? 0)) changes.progress = after.progress;
  return changes;
}

/** `first`, and then `then`, as one. */
function bothChanges(first, then) {
  const out = { ...first, ...then };
  if (first.settings && then.settings) out.settings = { ...first.settings, ...then.settings };
  if (first.pins && then.pins) out.pins = bothPinChanges(first.pins, then.pins);
  for (const field of ['learned', 'bookmarks']) { // bookmarks: kept by a page from before the pins
    if (!first[field] || !then[field]) continue;
    const after = (list, undone, more) => [...new Set([...list.filter((id) => !undone.includes(id)), ...more])];
    out[field] = {
      add: after(first[field].add, then[field].remove, then[field].add),
      remove: after(first[field].remove, then[field].add, then[field].remove),
    };
  }
  return out;
}

function withChanges(data, changes) {
  const learned = sanitizeIds(data.learned);
  changes.learned?.remove.forEach((id) => learned.delete(id));
  changes.learned?.add.forEach((id) => learned.add(id));
  // A server from before the pins answers with bookmarks alone.
  let pins = data.pins ? cleanPins(data.pins) : matchBookmarks({}, sanitizeIds(data.bookmarks));
  if (changes.bookmarks) pins = followBookmarks(pins, changes.bookmarks);
  if (changes.pins) pins = applyPinChanges(pins, changes.pins);
  return {
    learned,
    pins,
    settings: sanitizeSettings({ ...data.settings, ...changes.settings }),
    progress: { lastGlobalId: 0, ...data.progress, ...changes.progress },
  };
}

/** A local copy that a page from before [TABS_MERGED] wrote, to know it again; null for any other. */
const oldCopy = (saved) => (saved && saved.v !== TABS_MERGED ? JSON.stringify(saved) : null);

function readLocal(key) {
  try {
    return JSON.parse(localStorage.getItem(STORAGE_PREFIX + key) ?? 'null');
  } catch {
    return null;
  }
}

function removeLocal(key) {
  try {
    localStorage.removeItem(STORAGE_PREFIX + key);
  } catch {
    // Nothing stored, or storage unavailable.
  }
}

/** Whether it was written. */
function writeLocal(key, value) {
  try {
    localStorage.setItem(STORAGE_PREFIX + key, JSON.stringify(value));
    return true;
  } catch {
    return false; // Private mode / quota: the session still works, it just won't persist locally.
  }
}

/** A profile's local copy, with its pins put back; null when there is none. */
function readProfile(key) {
  const saved = readLocal(key);
  if (!saved) return null;
  const kept = readLocal(PINS + key);
  const pins = cleanPins(kept?.pins);
  const base = saved.base && { ...saved.base, pins: matchBookmarks(cleanPins(kept?.base), sanitizeIds(saved.base.bookmarks)) };
  if (saved.pins === true) return { ...saved, pins, ...(base ? { base } : {}) };
  // Written by a page that knows bookmarks only: what it did to them is done to the pins. One from before
  // [TABS_MERGED] writes its whole old list, and has removed nothing by it.
  const bookmarks = sanitizeIds(saved.bookmarks);
  const now = saved.v === TABS_MERGED ? matchBookmarks(pins, bookmarks) : followBookmarks(pins, { add: [...bookmarks] });
  return { ...saved, pins: now, ...(base ? { base } : {}) };
}

/** Whether it was written. The bookmarks are for a page that knows no pins. */
function writeProfileCopy(key, { pins, base, ...data }) {
  const old = ({ pins: its, ...rest }) => ({ ...rest, bookmarks: pinnedAyahs(its) });
  return writeLocal(PINS + key, { pins, ...(base ? { base: base.pins } : {}) })
    && writeLocal(key, { v: TABS_MERGED, ...old({ ...data, pins }), ...(base ? { base: old(base) } : {}), pins: true });
}

export class Store extends EventTarget {
  constructor() {
    super();
    this.server = { available: false, registrationOpen: false };
    this.user = null;
    this.learned = new Set();
    this.pins = {}; // by id (core/pins.js); never changed in place
    this.settings = { ...DEFAULT_SETTINGS };
    this.progress = { lastGlobalId: 0 };
    this.mistakes = []; // newest first; on this device only, never part of an account's data
    this.checks = []; // likewise: words that were not clear, which may be fine
    this.base = snapshot(this);
    this.seen = null; // the profile's local copy as this tab last read or wrote it: { key, data, old }
    this.revision = 0; // of the account's data in `base`
    this.saveTimer = null;
    this.saving = null; // the save under way, if any
    this.saves = 0;
    this.arrival = null; // of a sign-in that this start finished
    this.following = false;
    this.starting = null; // what is left of a start on a slow connection
    this.ended = false; // the last session here ended without anybody asking for it
    this.syncState = 'local'; // local | synced | saving | offline | error
  }

  /** The fields with changes the account does not have yet. */
  get dirty() {
    return new Set(this.user ? Object.keys(changesBetween(this.base, this)) : []);
  }

  get profileKey() {
    return this.user ? `user:${this.user.id}` : 'guest';
  }

  emit(what) {
    this.dispatchEvent(new CustomEvent('change', { detail: what }));
  }

  on(fn) {
    const listener = (e) => fn(e.detail);
    this.addEventListener('change', listener);
    return () => this.removeEventListener('change', listener);
  }

  // -- boot / profiles -------------------------------------------------------------------

  async init(server) {
    this.server = server;
    emailAuth.use(server.available ? server.accounts : null);
    if (emailAuth.active) {
      // The tokens on this device say who it is, with or without a connection.
      const user = emailAuth.user();
      if (user && !readLocal(`user:${user.id}`)) {
        this.loadLocal();
        if (server.reachable) await this.startWith(this.finishSignIn(user));
        return;
      }
      this.user = user;
      this.loadLocal();
      if (!this.user) return;
      if (server.reachable) await this.startWith(this.pull());
      else this.setSync('offline');
      return;
    }
    if (server.available) {
      try {
        if (!server.reachable) throw new ApiError(0, 'offline', 'offline');
        const me = await api('GET', 'auth/me');
        this.server.registrationOpen = me.registrationOpen;
        this.rememberSession(me.user);
        if (me.user) {
          this.user = me.user;
          this.loadLocal(); // instant start from the local copy...
          await this.startWith(this.pull()); // ...then the account's data
          return;
        }
      } catch (err) {
        // Offline: carry on as whoever was signed in here, from their local copy; changes are
        // saved to the account once the server answers again.
        const saved = err.status === 0 ? readLocal('session') : null;
        if (saved?.id) {
          this.user = saved;
          this.loadLocal();
          this.setSync('offline');
          return;
        }
      }
    }
    this.loadLocal();
  }

  /**
   * On a slow connection the start goes on with this device's copy. `starting` is then the rest of `work`,
   * and 'late' says that it is done.
   */
  async startWith(work) {
    let waiting = true;
    this.starting = work.then(() => {
      this.starting = null;
      if (!waiting) this.emit('late');
    });
    await soon(this.starting);
    waiting = false;
  }

  /**
   * The page went away between the code and the account's data: signed in, with nothing taken in yet. Until
   * the server answers this stays the guest's, and the next start tries again. `arrival` is what enter() found.
   */
  async finishSignIn(user) {
    this.following = true;
    try {
      this.arrival = await this.enter(user);
      this.emit('arrival');
    } catch (err) {
      if (err.status === 401) emailAuth.signOut();
    } finally {
      this.following = false;
    }
  }

  /** Signed in from another tab while this one was a guest's: into the same account, or marks made here would stay behind. */
  async followSignIn() {
    // One whose own session ended says so, and waits to be asked.
    if (this.user || this.ended || this.following || !emailAuth.active) return;
    const user = emailAuth.user();
    if (!user || !readLocal(`user:${user.id}`)) return; // nobody, or that tab is still at it
    this.following = true;
    try {
      await this.enter(user);
    } catch {
      // Out of reach: when this tab is looked at again.
    } finally {
      this.following = false;
    }
  }

  /** Who is signed in on this device, so an offline start opens their profile. */
  rememberSession(user) {
    if (user) writeLocal('session', user);
    else removeLocal('session');
  }

  /** Back online: save what changed meanwhile, then pick up changes from other devices. */
  async reconnect() {
    if (!this.user) return;
    await this.flush();
    await this.pull();
  }

  loadLocal() {
    const saved = readProfile(this.profileKey);
    this.learned = sanitizeIds(saved?.learned);
    this.pins = saved?.pins ?? {};
    this.settings = sanitizeSettings(saved?.settings);
    this.progress = { lastGlobalId: 0, ...(saved?.progress ?? {}) };
    this.base = saved?.base ? snapshot({ ...NOTHING_SAVED, ...saved.base }) : snapshot(this);
    this.revision = saved?.revision ?? 0;
    this.seen = { key: this.profileKey, data: snapshot(this), old: oldCopy(saved) };
    this.loadMistakes();
    this.syncState = this.user ? 'synced' : 'local';
    this.emit('all');
  }

  persistLocal() {
    const others = this.takeInSaved();
    this.writeProfile();
    if (others) this.emit('all');
  }

  /** Writes the local copy as it is here: only right after [takeInSaved], or for a profile new to this tab. */
  writeProfile() {
    const data = snapshot(this);
    const written = writeProfileCopy(this.profileKey, { ...data, ...(this.user ? { base: this.base, revision: this.revision } : {}) });
    // Storage that is full keeps the older copy: what it lacks is still a change made here.
    if (written) this.seen = { key: this.profileKey, data };
  }

  /**
   * Takes in what other tabs saved since this one last looked, with the changes made here since then on
   * top. True when that changed the list, the pins or a setting here.
   */
  takeInSaved() {
    if (this.seen?.key !== this.profileKey) return false; // just signed in: what is here is to be written
    const saved = readProfile(this.profileKey);
    if (!saved) return false;
    const before = snapshot(this);
    // A page that was open before tabs did this writes its whole old copy. What is missing from that was
    // not removed by anyone, so everything here is kept. The copy this tab itself started from is no such write.
    const old = oldCopy(saved);
    const since = old === null || old === this.seen.old ? this.seen.data : NOTHING_SAVED;
    Object.assign(this, withChanges(saved, changesBetween(since, before)));
    if (this.user && saved.base) {
      this.base = snapshot({ ...NOTHING_SAVED, ...saved.base });
      this.revision = saved.revision ?? this.revision;
    }
    this.seen = { key: this.profileKey, data: snapshot(withChanges(saved, {})), old };
    const others = changesBetween(before, this);
    return Boolean(others.learned || others.pins || others.settings);
  }

  /** Another tab wrote `key`, or this one is back on screen and may have missed it. */
  catchUp(key = STORAGE_PREFIX + this.profileKey) {
    if (!this.user) this.followSignIn();
    // Only the pins' copy changes when one is renamed.
    if (![this.profileKey, PINS + this.profileKey].some((mine) => key === STORAGE_PREFIX + mine)) return;
    const saved = readLocal(this.profileKey);
    if (!saved) return; // signed out there, or the browser's data cleared: not to be written back
    const others = this.takeInSaved();
    if (saved.v !== TABS_MERGED || saved.pins !== true) this.writeProfile(); // put back what an old page left out
    if (others) this.emit('all');
  }

  /**
   * The account's data, with the changes made here since `before` on top. `asked` is the revision known
   * when it was asked for: if another tab has been given a newer one meanwhile, that one stays.
   */
  applyRemote(data, before = this, asked = this.revision) {
    if (this.revision === asked || this.revision <= data.revision) {
      const now = withChanges(data, changesBetween(before, this));
      Object.assign(this, now);
      this.base = snapshot(withChanges(data, {}));
      this.revision = data.revision;
    }
    this.writeProfile();
  }

  /** Refreshes from the account (on sign-in, and when the tab regains focus). */
  async pull() {
    if (!this.user) return;
    if (this.saving) { await this.saving; return; } // its answer is the account's data too
    const { user, saves, revision } = this;
    try {
      const data = await api('GET', 'data');
      if (this.user !== user || this.saving || this.saves !== saves) return; // a save since then knows better
      this.takeInSaved();
      if (data.revision === 0 && !data.updatedAt) {
        // A brand-new account: what this device has for it is all there is, its settings included.
        this.base = snapshot(NOTHING_SAVED);
        this.revision = 0;
        this.writeProfile();
      } else {
        this.applyRemote(data, this.base, revision);
        this.emit('all');
      }
      if (this.dirty.size) this.scheduleSave();
      this.setSync('synced');
    } catch (err) {
      if (this.user !== user) return;
      if (err instanceof ApiError && err.status === 401) {
        this.forgetSession({ ended: true }); // signed out elsewhere, password changed, or account disabled
      } else {
        this.setSync('offline');
        if (this.dirty.size) this.scheduleSave(RETRY_DELAY_MS);
      }
    }
  }

  setSync(state) {
    this.syncState = state;
    this.emit('sync');
  }

  // -- saving ------------------------------------------------------------------------------

  touch(field) {
    this.persistLocal();
    if (this.user) this.scheduleSave();
    this.emit(field);
  }

  scheduleSave(delay = SAVE_DELAY_MS) {
    clearTimeout(this.saveTimer);
    this.saveTimer = setTimeout(() => {
      this.saveTimer = null;
      this.flush();
    }, delay);
  }

  /** Saves what changed here, one save at a time. `leaving`: the page may be gone before the answer. */
  async flush({ leaving = false } = {}) {
    while (this.saving) await this.saving;
    if (!this.dirty.size) return;
    this.saving = this.save({ leaving });
    try {
      await this.saving;
    } finally {
      this.saving = null;
    }
  }

  async save({ leaving = false } = {}) {
    const { user, revision } = this;
    const sent = snapshot(this);
    const { progress, ...changes } = changesBetween(this.base, sent);
    this.setSync('saving');
    try {
      const data = await api('PUT', 'data', { ...(Object.keys(changes).length ? { changes } : {}), ...(progress ? { progress } : {}) }, { leaving });
      this.saves++;
      if (this.user !== user) return;
      this.takeInSaved();
      // A server from before the pins has not taken them: they are still to be saved.
      this.applyRemote(data, data.pins ? sent : { ...sent, pins: this.base.pins }, revision);
      // Another device's changes came back with ours.
      const others = changesBetween(sent, this);
      if (others.learned || others.pins || others.settings) this.emit('all');
      const left = this.dirty;
      left.delete('progress'); // it waits its turn
      this.setSync(left.size ? 'saving' : 'synced');
    } catch (err) {
      if (this.user !== user) return;
      if (err instanceof ApiError && err.status === 401) {
        this.forgetSession({ ended: true }); // the session ended on the server; nothing to retry
        return;
      }
      this.setSync(err.status === 0 ? 'offline' : 'error');
      this.scheduleSave(RETRY_DELAY_MS);
    }
  }

  // -- learned ayahs -----------------------------------------------------------------------

  isLearned(id) {
    return this.learned.has(id);
  }

  setLearnedIds(ids) {
    this.learned = sanitizeIds(ids);
    this.touch('learned');
  }

  toggleLearned(id) {
    if (this.learned.has(id)) this.learned.delete(id);
    else if (isValidGlobalId(id)) this.learned.add(id);
    this.touch('learned');
  }

  addLearned(ids) {
    let added = 0;
    for (const id of ids) {
      if (isValidGlobalId(id) && !this.learned.has(id)) {
        this.learned.add(id);
        added++;
      }
    }
    this.touch('learned');
    return added;
  }

  removeLearned(ids) {
    for (const id of ids) this.learned.delete(id);
    this.touch('learned');
  }

  // -- pins (core/pins.js) -----------------------------------------------------------------

  setPins(pins) {
    this.pins = pins;
    this.touch('pins');
  }

  isPinned(ayah) {
    return Object.values(this.pins).some((pin) => pin.ayah === ayah);
  }

  /** The pins on an ayah, or all of them, in the order they are listed. */
  listPins(ayah = null) {
    return listPins(this.pins).filter((pin) => ayah === null || pin.ayah === ayah);
  }

  /** A new pin; its id, or null for no such ayah. */
  addPin(ayah, name = '') {
    if (!isValidGlobalId(ayah)) return null;
    const id = newPinId();
    this.setPins({ ...this.pins, [id]: { ayah, name: cleanName(name), made: Date.now() } });
    return id;
  }

  /** Gives a pin another name, another ayah, or both. */
  editPin(id, { name = this.pins[id]?.name, ayah = this.pins[id]?.ayah }) {
    const pin = this.pins[id];
    if (!pin || !isValidGlobalId(ayah)) return; // removed meanwhile, on another device
    this.setPins({ ...this.pins, [id]: { ...pin, name: cleanName(name), ayah } });
  }

  removePin(id) {
    const { [id]: gone, ...rest } = this.pins;
    if (gone) this.setPins(rest);
  }

  /** Puts back what Undo is for: pins as they were, by id; null for one that was not there. */
  restorePins(were) {
    const pins = { ...this.pins };
    for (const [id, pin] of Object.entries(were)) {
      if (pin) pins[id] = pin;
      else delete pins[id];
    }
    this.setPins(pins);
  }

  /** Of `list` ([{ayah, name}], from a file or a link), those that are not here already. */
  newPins(list) {
    const all = Object.values(this.pins);
    const fresh = [];
    for (const { ayah, name } of list) {
      const pin = { ayah, name: cleanName(name) };
      const here = all.filter((other) => other.ayah === ayah);
      if (!isValidGlobalId(ayah) || (pin.name ? here.some((other) => other.name === pin.name) : here.length)) continue;
      all.push(pin);
      fresh.push(pin);
    }
    return fresh;
  }

  /** Adds them; never moves or removes one. */
  addPins(list) {
    const fresh = this.newPins(list).map((pin) => [newPinId(), { ...pin, made: Date.now() }]);
    if (fresh.length) this.setPins({ ...this.pins, ...Object.fromEntries(fresh) });
  }

  // -- Recite & review: words to look at again ---------------------------------------------

  get mistakesKey() {
    return `mistakes:${this.profileKey}`;
  }

  /** Words that were not clear are a list of their own, so that a doubt is never counted as a mistake. */
  get checksKey() {
    return `checks:${this.profileKey}`;
  }

  loadMistakes() {
    this.mistakes = sanitizeMistakes(readLocal(this.mistakesKey));
    this.checks = sanitizeMistakes(readLocal(this.checksKey));
  }

  saveMistakes(list) {
    this.mistakes = sanitizeMistakes(list);
    if (this.mistakes.length) writeLocal(this.mistakesKey, this.mistakes);
    else removeLocal(this.mistakesKey);
    this.emit('mistakes');
  }

  /** `kind`: a Reason of core/reciteJudge.js, 'forgotten' for a word the app had to say, or 'peeked' for one the student asked to see. */
  noteMistake({ id, word, kind, again = false }) {
    const same = (m) => m.id === id && m.word === word;
    const times = (this.mistakes.find(same)?.times ?? 0) + (again ? 0 : 1) || 1;
    this.saveMistakes([{ id, word, kind, times }, ...this.mistakes.filter((m) => !same(m))]);
    this.removeCheck(id, word); // a word is in one list only
  }

  removeMistake(id, word) {
    this.saveMistakes(this.mistakes.filter((m) => m.id !== id || m.word !== word));
  }

  clearMistakes() {
    this.saveMistakes([]);
  }

  saveChecks(list) {
    this.checks = sanitizeMistakes(list);
    if (this.checks.length) writeLocal(this.checksKey, this.checks);
    else removeLocal(this.checksKey);
    this.emit('mistakes');
  }

  /** A word that was not clear, unless it is among the mistakes already. `kind`: why, a Reason. */
  noteCheck({ id, word, kind }) {
    const same = (m) => m.id === id && m.word === word;
    if (this.mistakes.some(same)) return;
    const times = (this.checks.find(same)?.times ?? 0) + 1;
    this.saveChecks([{ id, word, kind, times }, ...this.checks.filter((m) => !same(m))]);
  }

  removeCheck(id, word) {
    const rest = this.checks.filter((m) => m.id !== id || m.word !== word);
    if (rest.length < this.checks.length) this.saveChecks(rest);
  }

  clearChecks() {
    this.saveChecks([]);
  }

  // -- settings / progress -----------------------------------------------------------------

  setSetting(key, value) {
    if (!(key in DEFAULT_SETTINGS) || this.settings[key] === value) return;
    this.settings = sanitizeSettings({ ...this.settings, [key]: value });
    this.touch('settings');
  }

  setLastGlobalId(id) {
    if (!isValidGlobalId(id) || this.progress.lastGlobalId === id) return;
    this.progress = { ...this.progress, lastGlobalId: id };
    // Progress changes on every ayah; save it, but don't wake every listener for it.
    this.persistLocal();
    if (this.user && !this.saveTimer) this.scheduleSave(PLACE_DELAY_MS);
  }

  // -- accounts ----------------------------------------------------------------------------

  get unsavedKey() {
    return `unsaved:${this.profileKey}`;
  }

  async signIn(username, password, { register = false, displayName = '' } = {}) {
    const body = register ? { username, password, displayName } : { username, password };
    await this.flush();
    const { user } = await api('POST', register ? 'auth/register' : 'auth/login', body);
    return this.enter(user);
  }

  /** The same with a code from an email (services/emailAuth.js). */
  async signInWithCode(sent, code) {
    await this.flush();
    const user = await emailAuth.finish(sent, code);
    try {
      return await this.enter(user);
    } catch (err) {
      emailAuth.signOut(); // or the next start would find someone signed in who saw this fail
      throw err;
    }
  }

  async enter(user) {
    // Fetch the account before switching to it, so the app never shows a half-loaded profile.
    const data = await api('GET', 'data');
    // Only now: an ayah may have been marked in the meantime.
    const wasGuest = !this.user;
    const guestLearned = new Set(this.learned);
    const guestPins = this.listPins().map(({ ayah, name }) => ({ ayah, name }));
    const { mistakes, checks } = this;
    const accountIsNew = data.revision === 0 && !data.updatedAt;
    this.user = user;
    this.seen = null; // that was another profile's
    this.revision = 0;
    // What the account has not got yet: from a session that ended by itself, or another tab signed in to it.
    const local = readProfile(this.profileKey);
    const unsaved = bothChanges(readLocal(this.unsavedKey) ?? {}, local?.base ? changesBetween(snapshot({ ...NOTHING_SAVED, ...local.base }), withChanges(local, {})) : {});
    this.loadMistakes();
    if (!emailAuth.active) this.rememberSession(user); // the tokens remember it
    // The guest's list stays here after it has started an account. The next person to make one on this
    // browser is asked about it, as for an account that is not new.
    const startedFrom = readLocal(GUEST_IN);
    const startsHere = accountIsNew && wasGuest && (startedFrom === null || startedFrom === user.id);
    if (accountIsNew) {
      // A new account starts from what this browser had as a guest: its ayahs, pins and
      // settings (so, for one, the welcome is not shown again).
      if (startsHere && (this.learned.size || Object.keys(this.pins).length)) writeLocal(GUEST_IN, user.id);
      if (!startsHere) {
        this.learned = new Set();
        this.pins = {};
      } else {
        if (mistakes.length && !this.mistakes.length) this.saveMistakes(mistakes);
        if (checks.length && !this.checks.length) this.saveChecks(checks);
      }
      this.base = snapshot(NOTHING_SAVED);
    } else {
      this.applyRemote(data);
    }
    Object.assign(this, withChanges(this, unsaved));
    this.writeProfile();
    if (this.seen) removeLocal(this.unsavedKey); // it is in the local copy now
    await this.flush();
    this.emit('all');
    if (!this.dirty.size) this.setSync('synced');
    this.emit('session');
    return { guestLearned: wasGuest ? guestLearned : new Set(), guestPins: wasGuest ? guestPins : [], accountIsNew: startsHere };
  }

  async signOut() {
    await this.flush();
    if (!emailAuth.active) {
      try {
        await api('POST', 'auth/logout');
      } catch {
        // Signing out locally still works if the server is unreachable.
      }
    }
    this.forgetSession();
  }

  /**
   * Leaves the account on this device: back to the guest profile, the account's copy removed. When nobody
   * asked for it (`ended`), what only this device has stays for the next sign-in to that account.
   */
  forgetSession({ ended = false } = {}) {
    clearTimeout(this.saveTimer);
    this.saveTimer = null;
    if (!this.user) return; // it had ended already: what is here now is the guest's
    if (ended) {
      this.takeInSaved();
      const changes = bothChanges(readLocal(this.unsavedKey) ?? {}, changesBetween(this.base, this));
      if (Object.keys(changes).length) writeLocal(this.unsavedKey, changes);
    } else {
      removeLocal(this.unsavedKey);
      removeLocal(this.mistakesKey);
      removeLocal(this.checksKey);
    }
    removeLocal(this.profileKey);
    removeLocal(PINS + this.profileKey);
    this.rememberSession(null);
    emailAuth.signOut();
    this.user = null;
    this.loadLocal();
    this.emit('session');
    this.ended = ended;
    if (ended) this.emit('ended');
  }

  /** Merge a guest list into the signed-in account (union), used after sign-in. */
  mergeLearned(ids) {
    return this.addLearned(ids);
  }
}

export const store = new Store();
