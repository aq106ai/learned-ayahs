// Boots the app: finds out whether server.py is behind this page, loads the user's data and the
// Qur'an text, starts the player, then routes between views with the URL hash (#/surahs, …).

import { h, icon, toast } from './lib/dom.js';
import { probeServer } from './services/api.js';
import * as quran from './services/quranData.js';
import * as content from './services/content.js';
import { registerServiceWorker } from './services/offline.js';
import { store } from './state/store.js';
import { PlayerEngine } from './player/engine.js';
import { PlaybackMode, VERSE_COUNTS, surahName, trackTitle } from './core/quran.js';
import { parseAyahLink } from './core/ayahLink.js';
import { BRING, isOldAddress } from './core/move.js';
import { playerView } from './views/player.js';
import { surahsView } from './views/surahs.js';
import { surahView } from './views/surah.js';
import { addByDescriptionView } from './views/addByDescription.js';
import { markManyView } from './views/markMany.js';
import { settingsView } from './views/settings.js';
import { accountView } from './views/account.js';
import { adminView } from './views/admin.js';
import { videoView } from './views/video.js';
import { aboutView } from './views/about.js';
import { getAppOffer, getAppView } from './views/getApp.js';
import { bringList, moveOffer } from './views/move.js';
import { introIsOpen, introWasOpen, showIntro } from './views/intro.js';
import { applySceneColours } from './views/sceneColours.js';
import { applyMushafStyle } from './views/quranText.js';

import { applyDocumentLanguage, tx, uiLanguage } from './core/i18n.js';
import { contentIsBehind, followLanguage } from './core/contentLanguage.js';
const ROUTES = {
  player: playerView,
  surahs: surahsView,
  surah: surahView,
  many: markManyView,
  add: addByDescriptionView,
  settings: settingsView,
  account: accountView,
  admin: adminView,
  video: videoView,
  android: getAppView,
  about: aboutView,
};

// Views that live under a navigation item without having one of their own.
const NAV_PARENT = { surah: 'surahs', many: 'surahs', add: 'surahs', video: 'player' };

const THEME_COLORS = { dark: '#0a1710', light: '#f1f8f3' };

const viewHost = document.getElementById('view');
const nav = document.getElementById('nav');
const tabbar = document.getElementById('tabbar');
const sidebarFoot = document.getElementById('sidebar-foot');
const sidebarToggle = document.getElementById('sidebar-toggle');
const mini = document.getElementById('mini-player');

let server = { available: false };
let engine = null;
let current = null; // { name, params, view }
let offer = null; // the card above the page (views/topCard.js)
// This visit began with a link to an ayah: that is what it is for, and the welcome waits for another visit.
const LINK_KEY = 'la.byLink';
let byLink = false;
let arriving = null; // a list brought from the old address, while its question is open

// -- navigation ------------------------------------------------------------------------------

function navItems() {
  const items = [
    { route: 'player', label: tx('Revise'), icon: 'book' },
    { route: 'surahs', label: tx('Mark'), icon: 'edit' },
  ];
  items.push({ route: 'settings', label: tx('Settings'), icon: 'settings' });
  if (server.available) {
    items.push({ route: 'account', label: store.user ? tx('Account') : tx('Sign in'), icon: 'user' });
    if (store.user?.role === 'admin') items.push({ route: 'admin', label: tx('Users'), icon: 'users' });
  }
  items.push({ route: 'android', label: tx('Get the Android app'), icon: 'phone' });
  items.push({ route: 'about', label: tx('About'), icon: 'info' });
  return items;
}

function renderNav() {
  const active = current ? NAV_PARENT[current.name] ?? current.name : null;
  const link = (item, active) =>
    h('a', {
      href: `#/${item.route}`,
      'aria-current': item.route === active ? 'page' : undefined,
      'data-testid': `nav-${item.route}`,
      title: item.label,
    }, icon(item.icon), h('span', {}, item.label));
  const items = navItems();
  nav.replaceChildren(...items.map((item) => link(item, active)));
  // A phone's tab bar has no room for the Android app and About: there they are in Settings.
  const inSettings = ['android', 'about'];
  tabbar.replaceChildren(...items.filter((item) => !inSettings.includes(item.route)).map((item) => link(item, inSettings.includes(active) ? 'settings' : active)));

  const learned = store.learned.size === 1 ? tx('1 learned ayah') : tx('{n} learned ayahs', { n: store.learned.size });
  sidebarFoot.replaceChildren(
    store.user
      ? h('div', {}, h('strong', { style: { color: 'var(--text)' } }, store.user.displayName), h('div', {}, learned))
      : h('div', {}, h('div', {}, learned), h('div', { class: 'tiny' }, server.available ? tx('Not signed in — saved in this browser') : tx('Saved in this browser'))),
  );
}

function parseHash() {
  const parts = location.hash.replace(/^#\/?/, '').split('/').filter(Boolean).map(decodeURIComponent);
  return { name: parts[0] ?? '', params: parts.slice(1) };
}

function go(path) {
  const target = `#${path.startsWith('/') ? path : `/${path}`}`;
  if (location.hash === target) route();
  else location.hash = target;
}

function defaultRoute() {
  return store.learned.size ? 'player' : 'surahs';
}

function route({ focus = true } = {}) {
  let { name, params } = parseHash();
  const brought = name === BRING ? params : null;
  if (openLink(parseAyahLink([name, ...params]))) {
    name = 'player';
    params = [];
    history.replaceState(null, '', '#/player'); // so that Back and a reload do not begin it again
  }
  if (!ROUTES[name] || (name === 'admin' && !server.available)) {
    name = defaultRoute();
    params = [];
    history.replaceState(null, '', `#/${name}`);
  }
  mount(name, params, { focus });
  // The list has left the address bar by now, so that a reload does not ask again.
  if (brought) arriving = bringList(store, brought).then((here) => { if (here) go('/player'); });
}

/** A link to a surah or an ayah (#/12, #/67/12). False when it leads nowhere: then the page is the usual one. */
function openLink(link) {
  if (!link) return false;
  if (link.wrong === 'surah') {
    toast(tx("There is no surah {n}. The Qur'an has 114 surahs.", { n: link.surah }), { error: true });
    return false;
  }
  if (link.wrong === 'ayah') toast(tx('{surah} has {n} ayahs. This is the first.', { surah: surahName(link.surah), n: VERSE_COUNTS[link.surah - 1] }));
  byLink = true;
  try { sessionStorage.setItem(LINK_KEY, '1'); } catch { /* the welcome may come at a reload */ }
  engine.openLink(link.surah, link.ayah);
  return true;
}

function mount(name, params, { focus = true } = {}) {
  current?.view.destroy?.();
  const view = ROUTES[name]({ store, engine, server, go, guide: openGuide, byLink, params });
  current = { name, params, view };
  viewHost.replaceChildren(view.el);
  document.title = view.title && view.title !== 'Learned Ayahs' ? `${view.title} · ${tx('Learned Ayahs')}` : tx('Learned Ayahs');
  renderNav();
  renderMini();
  window.scrollTo(0, 0);
  if (focus) viewHost.focus({ preventScroll: true });
  if (focus) view.arrived?.();
  offer?.mounted(name, view.el);
}

function remount() {
  if (current) mount(current.name, current.params, { focus: false });
}

// -- the welcome -----------------------------------------------------------------------------

/** Opens the guide, at its first page or at `from`: "Choose what you know" is its second. */
function openGuide(from, { atStart = false } = {}) {
  if (introIsOpen()) return;
  if (engine.isActive) engine.pause();
  const opener = document.activeElement?.dataset?.testid;
  showIntro(store, (to) => afterGuide(to, opener), { from, atStart });
}

/** Where the guide leads (core/welcome.js says when). Within the tap: see showIntro. */
function afterGuide(to, opener) {
  store.setSetting('seenIntro', true);
  if (!to) {
    remount(); // what was marked in the guide shows on the page behind it too
    if (opener) viewHost.querySelector(`[data-testid="${opener}"]`)?.focus();
    return;
  }
  if (['listen', 'recite', 'player'].includes(to)) engine.setMode(PlaybackMode.REVISE); // whatever mode was on
  if (to === 'listen') engine.play();
  if (to === 'fatiha') engine.openAyah(1);
  // In place of the guide's last step in the history, so that Back does not lead through it again.
  history.replaceState(null, '', to === 'surahs' ? '#/surahs' : '#/player');
  route();
  if (to === 'recite') current.view.recite();
}

// -- mini player -----------------------------------------------------------------------------

function renderMini() {
  const t = engine?.track;
  const show = Boolean(t) && current?.name !== 'player' && (engine.isActive || engine.intro);
  mini.hidden = !show;
  if (!show) return;
  mini.replaceChildren(
    h('button', {
      class: 'btn icon-only primary',
      type: 'button',
      'aria-label': engine.playing ? tx('Pause') : tx('Play'),
      'data-testid': 'mini-toggle',
      onClick: () => engine.toggle(),
    }, icon(engine.playing ? 'pause' : 'play', { filled: true })),
    h('div', { class: 'title', role: 'link', tabindex: '0', onClick: () => go('/player'), onKeydown: (e) => e.key === 'Enter' && go('/player') },
      engine.introLabel ?? trackTitle(t.surah, t.ayah),
      h('span', {}, engine.modeLabel)),
    h('button', { class: 'btn icon-only ghost', type: 'button', 'aria-label': tx('Next'), onClick: () => engine.next() }, icon('next')),
  );
}

// -- sidebar ---------------------------------------------------------------------------------

// Folding the sidebar down to its icons is a choice about this screen, so it is kept in this
// browser rather than synced with the rest of the settings.
const SIDEBAR_KEY = 'la.sidebarCollapsed';

function readCollapsed() {
  try {
    return localStorage.getItem(SIDEBAR_KEY) === '1';
  } catch {
    return false;
  }
}

function applySidebar(collapsed) {
  document.getElementById('app').classList.toggle('collapsed', collapsed);
  sidebarToggle.replaceChildren(icon('sidebar'), h('span', {}, collapsed ? tx('Expand') : tx('Collapse')));
  sidebarToggle.setAttribute('aria-expanded', String(!collapsed));
  sidebarToggle.setAttribute('aria-label', collapsed ? tx('Expand the sidebar') : tx('Collapse the sidebar'));
  sidebarToggle.title = collapsed ? tx('Expand the sidebar') : tx('Collapse the sidebar');
}

sidebarToggle.addEventListener('click', () => {
  const collapsed = !document.getElementById('app').classList.contains('collapsed');
  try {
    localStorage.setItem(SIDEBAR_KEY, collapsed ? '1' : '0');
  } catch {
    // Private windows may refuse storage; the sidebar still folds for this visit.
  }
  applySidebar(collapsed);
});
applySidebar(readCollapsed());

// -- theme -----------------------------------------------------------------------------------

const systemDark = matchMedia('(prefers-color-scheme: dark)');

function applyTheme() {
  const pref = store.settings.theme;
  const theme = pref === 'DARK' ? 'dark' : pref === 'SYSTEM' ? (systemDark.matches ? 'dark' : 'light') : 'light';
  document.documentElement.dataset.theme = theme;
  // A player background colours every page, dark or light with the theme.
  applySceneColours({ plain: store.settings.playerBackground === 'plain' });
  // The mushaf style's face for every Arabic line (.arabic uses var(--quran-font)), and for the
  // words of the Qur'an when its font writes them its own way.
  document.documentElement.style.setProperty('--quran-font', content.mushafFamilySync());
  applyMushafStyle();
  document.querySelector('meta[name="theme-color"]')?.setAttribute('content', THEME_COLORS[theme]);
}

// -- boot ------------------------------------------------------------------------------------

function bootError(message) {
  viewHost.replaceChildren(h('div', { class: 'page page-narrow' }, h('section', { class: 'card empty' },
    h('h2', {}, tx('Could not start')),
    h('p', {}, message),
    h('button', { class: 'btn primary', type: 'button', onClick: () => location.reload() }, icon('refresh'), tx('Try again')))));
}

async function boot() {
  applyDocumentLanguage();
  // Asked for at once: nothing about it depends on the server, whose answer can take a while.
  const text = quran.loadText();
  text.catch(() => {}); // told below
  server = await probeServer();
  await store.init(server);
  applyTheme();
  try {
    await text;
  } catch {
    bootError(tx("The Qur'an text could not be loaded. Check your connection — once loaded it is kept for offline use."));
    return;
  }
  // Word meanings are not needed for the first paint; fetch them alongside.
  quran.loadTranslations().catch(() => {});

  // The chosen translation and word-meaning language (by catalog id) follow the settings.
  content.bindSettings(() => store.settings);
  const catalog = content.loadCatalog();
  catalog.then(applyTheme, () => {});
  // The app's language has changed: the translation and the word meanings with it, before anything shows them.
  if (contentIsBehind(uiLanguage(), store)) await catalog.then((c) => followLanguage(store, c, uiLanguage()), () => {});
  quran.setMeaningSource((surah, ayah) => content.meaningsSync(surah, ayah));

  engine = new PlayerEngine(store, { proxy: Boolean(server.available && server.audioProxy) });
  engine.restore();
  engine.on('state', renderMini);
  engine.on('track', renderMini);
  // Word meanings in another language load a surah at a time, as that surah comes up.
  const meaningsForTrack = () => { if (engine.track) content.ensureMeanings(engine.track.surah).catch(() => {}); };
  engine.on('track', meaningsForTrack);
  content.onContentLoaded(() => engine.refreshWords());
  meaningsForTrack();
  engine.on('error', () => engine.error && toast(engine.error, { error: true }));

  const signedOut = () => toast(tx('You have been signed out. Sign in again to see your account’s list.'));
  if (store.ended) signedOut(); // while it was starting
  store.on((what) => {
    if (what === 'settings' || what === 'all') {
      applyTheme();
      meaningsForTrack();
    }
    if (what === 'session') {
      // Signed in: to the account's place, unless the player is in use.
      if (store.user && engine.visiting === null && !engine.playingOrAboutTo) engine.restore();
      remount();
      return;
    }
    if (what === 'ended') signedOut();
    // The account's place came after the player was opened at this device's: go there, unless it is in use.
    if (what === 'late' && engine.visiting === null && store.progress.lastGlobalId !== engine.track?.globalId && !engine.playingOrAboutTo && !document.querySelector('.recite-panel')) engine.restore();
    if (['settings', 'all', 'learned', 'sync'].includes(what)) renderNav();
  });
  systemDark.addEventListener('change', applyTheme);

  // Another device may have changed the list; refresh when the tab comes back, save when it goes.
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'visible') { store.catchUp(); store.pull(); }
    else store.flush({ leaving: true });
  });
  // Another tab of this browser saved something.
  window.addEventListener('storage', (e) => { if (e.key) store.catchUp(e.key); });
  window.addEventListener('online', () => store.reconnect());

  // A reload in the middle of a visit that began with a link is still that visit; the bare address is not.
  try { byLink = location.hash.length > 1 && sessionStorage.getItem(LINK_KEY) === '1'; } catch { /* no storage */ }
  window.addEventListener('hashchange', () => route());
  route({ focus: false });

  // Automated tests (?test) inspect the app's state through this handle.
  if (new URLSearchParams(location.search).has('test')) window.__app = { store, engine, server, go };

  await arriving; // before the welcome, which is not for someone who brings a list
  const welcome = () => { if (!byLink && (!store.settings.seenIntro || introWasOpen())) openGuide(undefined, { atStart: true }); };
  if (store.starting) store.starting.then(welcome); // the account may have seen it
  else welcome();
  const above = { host: document.getElementById('get-app'), engine, leaveFocus: () => viewHost.focus({ preventScroll: true }) };
  offer = isOldAddress(location.hostname) ? moveOffer({ store, ...above }) : getAppOffer(above);
  offer.mounted(current.name, current.view.el);
  registerServiceWorker();
}

boot().catch((err) => {
  console.error(err);
  bootError(err?.message ?? tx('Something went wrong.'));
});
