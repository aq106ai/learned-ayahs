// App state: who is signed in, their learned ayahs, bookmarks, settings and progress.
//
// Local-first, like the Android app: a guest keeps everything in this browser. When server.py is
// present and the user signs in, their account becomes the source of truth and every change is
// saved to it (debounced), while a local copy keeps the app working offline.
//
// Two devices may use one account at once. So what is sent is what changed here since the account's
// data was last seen (`base`), never the whole list, and what comes back is taken with the changes made
// here meanwhile on top. `base` is kept with the local copy: a change made offline outlives a restart.
//
// The learned list is the user's and only the user's: nothing is ever marked on their behalf.

import { api, ApiError } from '../services/api.js';
import { emailAuth } from '../services/emailAuth.js';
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
  theme: 'DARK',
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
  // Recite & review, web only: shows the microphone button. Nothing is downloaded, and no
  // microphone opened, until it is pressed and the student agrees.
  recite: true,
  // Onboarding
  seenIntro: false,
  // Web only: stream from everyayah.com directly instead of the server's audio cache.
  streamDirect: false,
});

export const REVISION_DELAY_CHOICES = [0, 3, 5, 10];

const STORAGE_PREFIX = 'la:v1:';
const SAVE_DELAY_MS = 600;
const RETRY_DELAY_MS = 15000;
/** Words to look at again after Recite & review; the oldest make room. */
const MAX_MISTAKES = 200;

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
const NOTHING_SAVED = { learned: [], bookmarks: [], settings: {}, progress: {} };

function snapshot({ learned, bookmarks, settings, progress }) {
  return { learned: [...learned], bookmarks: [...bookmarks], settings: { ...settings }, progress: { ...progress } };
}

/** What turns `before` into `after`, as PUT /api/data takes it; an empty object when nothing does. */
function changesBetween(before, after) {
  const changes = {};
  for (const field of ['learned', 'bookmarks']) {
    const had = new Set(before[field]);
    const has = new Set(after[field]);
    const add = [...has].filter((id) => !had.has(id)).sort((a, b) => a - b);
    const remove = [...had].filter((id) => !has.has(id)).sort((a, b) => a - b);
    if (add.length || remove.length) changes[field] = { add, remove };
  }
  const settings = Object.entries(after.settings).filter(([key, value]) => before.settings[key] !== value);
  if (settings.length) changes.settings = Object.fromEntries(settings);
  if (after.progress.lastGlobalId !== (before.progress.lastGlobalId ?? 0)) changes.progress = after.progress;
  return changes;
}

function withChanges(data, changes) {
  const ids = (field) => {
    const out = sanitizeIds(data[field]);
    changes[field]?.remove.forEach((id) => out.delete(id));
    changes[field]?.add.forEach((id) => out.add(id));
    return out;
  };
  return {
    learned: ids('learned'),
    bookmarks: ids('bookmarks'),
    settings: sanitizeSettings({ ...data.settings, ...changes.settings }),
    progress: { lastGlobalId: 0, ...data.progress, ...changes.progress },
  };
}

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

function writeLocal(key, value) {
  try {
    localStorage.setItem(STORAGE_PREFIX + key, JSON.stringify(value));
  } catch {
    // Private mode / quota: the session still works, it just won't persist locally.
  }
}

export class Store extends EventTarget {
  constructor() {
    super();
    this.server = { available: false, registrationOpen: false };
    this.user = null;
    this.learned = new Set();
    this.bookmarks = new Set();
    this.settings = { ...DEFAULT_SETTINGS };
    this.progress = { lastGlobalId: 0 };
    this.mistakes = []; // newest first; on this device only, never part of an account's data
    this.checks = []; // likewise: words that were not clear, which may be fine
    this.base = snapshot(this);
    this.saveTimer = null;
    this.saving = null; // the save under way, if any
    this.saves = 0;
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
      this.user = emailAuth.user();
      this.loadLocal();
      if (!this.user) return;
      if (server.reachable) await this.pull();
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
          await this.pull(); // ...then the account's data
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
    const saved = readLocal(this.profileKey);
    this.learned = sanitizeIds(saved?.learned);
    this.bookmarks = sanitizeIds(saved?.bookmarks);
    this.settings = sanitizeSettings(saved?.settings);
    this.progress = { lastGlobalId: 0, ...(saved?.progress ?? {}) };
    this.base = saved?.base ? snapshot({ ...NOTHING_SAVED, ...saved.base }) : snapshot(this);
    this.loadMistakes();
    this.syncState = this.user ? 'synced' : 'local';
    this.emit('all');
  }

  persistLocal() {
    writeLocal(this.profileKey, { ...snapshot(this), ...(this.user ? { base: this.base } : {}) });
  }

  /** The account's data, with the changes made here since `before` on top. */
  applyRemote(data, before = this) {
    const now = withChanges(data, changesBetween(before, this));
    Object.assign(this, now);
    this.base = snapshot(withChanges(data, {}));
    this.revision = data.revision;
    this.persistLocal();
  }

  /** Refreshes from the account (on sign-in, and when the tab regains focus). */
  async pull() {
    if (!this.user) return;
    if (this.saving) { await this.saving; return; } // its answer is the account's data too
    const { user, saves } = this;
    try {
      const data = await api('GET', 'data');
      if (this.user !== user || this.saving || this.saves !== saves) return; // a save since then knows better
      if (data.revision === 0 && !data.updatedAt) {
        // A brand-new account: what this device has for it is all there is, its settings included.
        this.base = snapshot(NOTHING_SAVED);
      } else {
        this.applyRemote(data, this.base);
        this.emit('all');
      }
      if (this.dirty.size) this.scheduleSave();
      this.setSync('synced');
    } catch (err) {
      if (this.user !== user) return;
      if (err instanceof ApiError && err.status === 401) {
        this.forgetSession(); // signed out elsewhere, password changed, or account disabled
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
    this.saveTimer = setTimeout(() => this.flush(), delay);
  }

  /** Saves what changed here, one save at a time. */
  async flush() {
    while (this.saving) await this.saving;
    if (!this.dirty.size) return;
    this.saving = this.save();
    try {
      await this.saving;
    } finally {
      this.saving = null;
    }
  }

  async save() {
    const { user } = this;
    const sent = snapshot(this);
    const { progress, ...changes } = changesBetween(this.base, sent);
    this.setSync('saving');
    try {
      const data = await api('PUT', 'data', { ...(Object.keys(changes).length ? { changes } : {}), ...(progress ? { progress } : {}) });
      this.saves++;
      if (this.user !== user) return;
      this.applyRemote(data, sent);
      // Another device's changes came back with ours.
      const others = changesBetween(sent, this);
      if (others.learned || others.bookmarks || others.settings) this.emit('all');
      this.setSync(this.dirty.size ? 'saving' : 'synced');
    } catch (err) {
      if (this.user !== user) return;
      if (err instanceof ApiError && err.status === 401) {
        this.forgetSession(); // the session ended on the server; nothing to retry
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

  // -- bookmarks ---------------------------------------------------------------------------

  toggleBookmark(id) {
    if (this.bookmarks.has(id)) this.bookmarks.delete(id);
    else if (isValidGlobalId(id)) this.bookmarks.add(id);
    this.touch('bookmarks');
  }

  addBookmarks(ids) {
    for (const id of ids) if (isValidGlobalId(id)) this.bookmarks.add(id);
    this.touch('bookmarks');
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
    if (this.user) this.scheduleSave();
  }

  // -- accounts ----------------------------------------------------------------------------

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
    const wasGuest = !this.user;
    const guestLearned = new Set(this.learned);
    // Fetch the account before switching to it, so the app never shows a half-loaded profile.
    const data = await api('GET', 'data');
    const accountIsNew = data.revision === 0 && !data.updatedAt;
    this.user = user;
    this.loadMistakes();
    if (!emailAuth.active) this.rememberSession(user); // the tokens remember it
    if (accountIsNew) {
      // A new account starts from what this browser had as a guest: its ayahs, bookmarks and
      // settings (so, for one, the welcome is not shown again).
      if (!wasGuest) {
        this.learned = new Set();
        this.bookmarks = new Set();
      }
      this.base = snapshot(NOTHING_SAVED);
      this.persistLocal();
      await this.flush();
      this.emit('all');
    } else {
      this.applyRemote(data);
      this.emit('all');
    }
    this.setSync('synced');
    this.emit('session');
    return { guestLearned: wasGuest ? guestLearned : new Set(), accountIsNew };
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

  /** Leaves the account on this device: back to the guest profile, the account's copy removed. */
  forgetSession() {
    clearTimeout(this.saveTimer);
    removeLocal(this.profileKey);
    removeLocal(this.mistakesKey);
    removeLocal(this.checksKey);
    this.rememberSession(null);
    emailAuth.signOut();
    this.user = null;
    this.loadLocal();
    this.emit('session');
  }

  /** Merge a guest list into the signed-in account (union), used after sign-in. */
  mergeLearned(ids) {
    return this.addLearned(ids);
  }
}

export const store = new Store();
