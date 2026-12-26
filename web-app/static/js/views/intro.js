// First-run introduction (port of ui/home/IntroDialog.kt): the hadith on keeping the Qur'an,
// choosing how the app looks, what to read beside the Arabic (translation, word meanings, tafsir)
// and who recites, how to revise, what Recite & review does, and last of all marking (every way of
// "Mark many ayahs at once"), so that marking leads straight to the player. The sources and
// disclaimer are a tap away on the revising page, and always in Settings, where the whole guide can
// be opened again.

import { h, icon } from '../lib/dom.js';
import { PlayerBackgrounds } from '../video/plan.js';
import { isPhoto, loadPhoto, photoFor, photoSubjects, subjectFor, themeKey, thumbUrl } from '../video/data.js';
import { BackgroundScenes, photoSpec, variant } from '../video/scenes.js';
import { setScene } from './sceneColours.js';
import { showSources } from './terms.js';
import { contentChoices } from './contentChoices.js';
import { uiLanguagePicker } from './uiLanguage.js';

import { addByDescription } from './addByDescription.js';
import { importFlow } from './common.js';
import { waysToMark } from './markMany.js';
import { reciteDemo } from './reciteDemo.js';
import { guideEnd } from '../core/welcome.js';
import { tx } from '../core/i18n.js';
const THEMES = [['DARK', tx('Dark')], ['LIGHT', tx('Light')], ['SYSTEM', tx('Match system')]];
const BACKGROUNDS = [
  [PlayerBackgrounds.PLAIN, tx('Plain'), tx('The player as it is')],
  [PlayerBackgrounds.MATCHED, tx('Scenes'), tx('Drawn, matched to each ayah')],
  [PlayerBackgrounds.PHOTOS, tx('Nature photos'), tx('Matched to each ayah')],
];

/**
 * The chosen background, painted behind the welcome dialog the moment it is picked (the opening
 * ayah's scene or photo, as the player would show it), and the app recoloured to match. The
 * welcome opens over the surah list, where no player is on screen to show it.
 */
let backdropToken = 0;
async function paintBackdrop(canvas, value) {
  const token = ++backdropToken;
  if (value === PlayerBackgrounds.PLAIN) {
    canvas.hidden = true;
    setScene(null);
    return;
  }
  const drawnKey = await themeKey(1, 1).catch(() => null);
  let spec = variant(drawnKey, 1);
  try {
    const subjects = await photoSubjects();
    const key = PlayerBackgrounds.themeFor(value, drawnKey, (k) => subjectFor(subjects, k)?.themeKey ?? null);
    if (isPhoto(key)) {
      const photo = photoFor(subjects, key, 1);
      if (photo) spec = photoSpec(photo.id, await loadPhoto(photo));
    } else if (key) {
      spec = variant(key, 1);
    }
  } catch {
    // The photo could not be loaded: the drawn scene stands in, as it does in the player.
  }
  if (token !== backdropToken || !canvas.isConnected) return;
  const width = Math.max(2, Math.round(window.innerWidth / 2));
  const height = Math.max(2, Math.round(window.innerHeight / 2));
  const scenes = new BackgroundScenes(width, height);
  canvas.width = width;
  canvas.height = height;
  scenes.draw(canvas.getContext('2d'), spec, 2000);
  scenes.release();
  canvas.hidden = false;
  setScene(spec);
}

/** Theme and player background, applied as they are picked: the app changes behind the dialog. */
function lookPage(store, onBackground) {
  const body = h('div', { class: 'stack', 'data-testid': 'intro-look' });
  const thumbs = new BackgroundScenes(72, 96);
  const sceneThumb = h('canvas', { width: 72, height: 96 });
  thumbs.draw(sceneThumb.getContext('2d'), variant('mercy', 0), 2000);
  thumbs.release();
  const photoThumb = h('img', { alt: '', loading: 'lazy' });
  photoSubjects().then((subjects) => { if (subjects[0]) photoThumb.src = thumbUrl(subjects[0]); }).catch(() => {});
  const pictures = {
    [PlayerBackgrounds.PLAIN]: h('span', { class: 'plain-swatch' }),
    [PlayerBackgrounds.MATCHED]: sceneThumb,
    [PlayerBackgrounds.PHOTOS]: photoThumb,
  };
  const pick = (value) => {
    // As in the player's background button: a background brings the ayah's translation with it.
    if (store.settings.playerBackground === PlayerBackgrounds.PLAIN && value !== PlayerBackgrounds.PLAIN) store.setSetting('showAyahTranslation', true);
    store.setSetting('playerBackground', value);
    onBackground(value);
    draw();
  };
  function draw() {
    const s = store.settings;
    body.replaceChildren(
      h('p', { style: { margin: 0 } }, tx('Make it yours. You can change these any time: the language in Settings, the theme and background from the three dots in the player.')),
      h('div', { class: 'small muted' }, tx('App language')),
      uiLanguagePicker(),
      h('div', { class: 'small muted' }, tx('Theme')),
      h('div', { class: 'chips' }, THEMES.map(([value, label]) => h('button', {
        class: 'chip', type: 'button', 'aria-pressed': String(s.theme === value), 'data-testid': `intro-theme-${value}`,
        onClick: () => { store.setSetting('theme', value); draw(); },
      }, label))),
      h('div', { class: 'small muted' }, tx('Behind the ayah while it plays')),
      h('div', { class: 'theme-row' }, BACKGROUNDS.map(([value, title, sub]) => h('button', {
        class: `theme-tile${s.playerBackground === value ? ' selected' : ''}`, type: 'button', 'aria-pressed': String(s.playerBackground === value),
        'data-testid': `intro-background-${value}`, title: sub, onClick: () => pick(value),
      }, h('span', { class: 'theme-pic' }, pictures[value]), h('span', { class: 'theme-name' }, title)))),
    );
  }
  draw();
  return body;
}

const PAGES = [
  () => h('div', { class: 'stack' },
    h('p', { class: 'arabic', lang: 'ar', style: { fontSize: '1.5rem', textAlign: 'center', margin: 0 } },
      'تَعَاهَدُوا هَذَا الْقُرْآنَ، فَوَالَّذِي نَفْسُ مُحَمَّدٍ بِيَدِهِ لَهُوَ أَشَدُّ تَفَلُّتًا مِنَ الْإِبِلِ فِي عُقُلِهَا'),
    h('p', { style: { margin: 0 } }, tx('"Keep refreshing your knowledge of the Qur\'an, for by Him in Whose Hand my soul is, it is more liable to escape than camels which are tied."')),
    h('p', { class: 'small muted', style: { margin: 0 } }, tx('Sahih al-Bukhari 5033 · Sahih Muslim 791')),
    h('p', { class: 'small muted' }, tx('Mark the ayahs you have memorised, and this app will help you revise them.'))),
  (store, onBackground) => lookPage(store, onBackground),
  (store) => h('div', { class: 'stack', 'data-testid': 'intro-content' },
    h('p', { style: { margin: 0 } }, tx('What to read beside the Arabic, and who recites. All of it can be changed later in Settings.')),
    contentChoices(store, { reciter: true })),
  () => h('div', { class: 'stack' },
    tips([
      tx('Press play and your learned ayahs recite in order — turn on “Repeat: Ayah” to have each one repeat so it settles in.'),
      tx('The player reads along with you: each word lights up as it is recited. Swipe or tap to move between ayahs.'),
      tx('Try “Word by word”, in the player’s three-dot menu: one word at a time with its meaning. Next and Previous, even on headphones, step word by word.'),
    ]),
    h('p', { class: 'small muted', style: { margin: 0 } },
      tx('The Qur\'an text, meanings and recitations come from public sources. '),
      h('button', { class: 'link', type: 'button', 'data-testid': 'intro-sources', onClick: showSources }, tx('Sources and disclaimer')))),
  () => h('div', { class: 'stack', 'data-testid': 'intro-recite' },
    h('h3', { style: { margin: 0 } }, tx('Recite & review')),
    h('p', { style: { margin: 0 } }, tx('Recite from memory while the app listens. This is what you will see:')),
    reciteDemo(),
    tips([
      tx('To begin, press the microphone at the top of the player.'),
      tx('If you stop for a few seconds, the next word is played to help you. To see it sooner, tap the covered words.'),
      tx('The first time, it asks before downloading a listening model. Your voice stays on this device.'),
    ]),
    h('p', { class: 'small muted', style: { margin: 0 } }, tx('This is a practice aid. It misses some mistakes and does not judge tajweed. It does not replace reciting to a teacher.'))),
  (store, _, finish, typing) => markingPage(store, finish, typing),
];

/**
 * The last page: "Mark many ayahs at once" itself. Typing the ayahs is a step within it, so going
 * back is always to this page as it was, its Undo included. Adding from there or from a file is
 * marking, and leads to the player like the rest. `typing` is told when that step opens and closes:
 * the guide's own button is put away meanwhile, or it would drop what was typed but not added.
 */
function markingPage(store, finish, typing) {
  const el = h('div', { 'data-testid': 'intro-mark' });
  const ways = waysToMark(store, {
    onMyself: () => finish('surahs'),
    onType: showTyping,
    onImport: async () => { if (await importFlow(store)) finish('player'); },
  });
  const all = h('div', { class: 'stack' },
    h('h3', { style: { margin: 0 } }, tx('Mark what you know')),
    h('p', { style: { margin: 0 } }, tx('One surah or many, mark what you know. You can add more as you learn.')),
    ways.el);
  function showTyping() {
    const form = addByDescription(store, { level: 4, onAdded: () => { form.destroy(); finish('player'); } });
    const back = h('button', {
      class: 'btn ghost small back', type: 'button', 'data-testid': 'intro-type-back',
      onClick: () => {
        form.destroy();
        typing(false);
        el.replaceChildren(all);
        all.querySelector('[data-testid=add-by-description]').focus();
      },
    }, icon('chevronLeft'), tx('Back'));
    el.replaceChildren(h('div', { class: 'stack', 'data-testid': 'intro-type' }, h('div', {}, back), h('h3', { style: { margin: 0 } }, tx('Type the ayahs you know')), form.el));
    form.input.focus({ preventScroll: true });
    typing(true);
  }
  el.append(all);
  el.refresh = () => ways.draw();
  return el;
}

function tips(items) {
  return h('ul', { class: 'stack', style: { paddingInlineStart: '18px', margin: 0 } }, items.map((t) => h('li', {}, t)));
}

// Kept while the guide is open, with its page and what was marked before it: choosing a language
// reloads the page, and the guide opens again where it was.
const OPEN_KEY = 'la.introOpen';
const session = (fn) => { try { return fn(sessionStorage); } catch { return null; } };
/** On screen now. `la:intro` on window says that this has changed. */
export const introIsOpen = () => Boolean(document.querySelector('.dialog.intro'));
const changed = () => window.dispatchEvent(new Event('la:intro'));
export const introWasOpen = () => session((s) => s.getItem(OPEN_KEY)) != null;

/** `onDone` is told where to go: 'player', 'surahs', or null to stay (core/welcome.js). */
export function showIntro(store, onDone) {
  const previous = document.activeElement;
  const app = document.getElementById('app');
  const kept = session((s) => JSON.parse(s.getItem(OPEN_KEY)));
  const had = new Set(kept?.had ?? store.learned);
  const firstRun = !store.settings.seenIntro;
  const last = PAGES.length - 1;
  let page = Math.min(kept?.page ?? 0, last);
  const body = h('div', { class: 'intro-body' });
  const counter = h('span', { class: 'small muted' });
  const next = h('button', { class: 'btn primary', type: 'button', 'data-testid': 'intro-next' });
  const skip = h('button', { class: 'btn ghost', type: 'button', 'data-testid': 'intro-skip' }, tx('Skip'));
  const backdrop = h('canvas', { class: 'intro-backdrop', hidden: true, 'aria-hidden': 'true', 'data-testid': 'intro-backdrop' });
  const onBackground = (value) => paintBackdrop(backdrop, value);
  const wrap = h('div', { class: 'dialog-wrap' },
    backdrop,
    h('div', { class: 'dialog intro', role: 'dialog', 'aria-modal': 'true', 'aria-label': tx('Welcome'), 'data-testid': 'intro' },
      h('h2', {}, tx('Welcome to Learned Ayahs')),
      body,
      h('div', { class: 'actions', style: { alignItems: 'center' } }, counter, h('span', { class: 'spacer' }), skip, next)));
  const end = () => guideEnd({ firstRun, had, learned: store.learned });
  const finish = (to) => {
    if (!wrap.isConnected) return; // a file chosen in the guide can arrive after it was closed
    backdropToken++;
    off();
    wrap.remove();
    if (app) app.inert = false;
    changed();
    session((s) => s.removeItem(OPEN_KEY));
    if (!to && previous?.isConnected) previous.focus?.();
    onDone(to);
  };
  const label = () => {
    const to = page === last ? end() : null;
    next.textContent = page < last ? tx('Next') : to === 'player' ? tx('Start revising') : to ? tx('Begin') : tx('Close');
  };
  const off = store.on((what) => { if (what !== 'learned' && what !== 'all') return;
    label();
    body.firstElementChild?.refresh?.(); // marked on another device meanwhile
  });
  // On a short screen it is the whole dialog that scrolls.
  const toTop = () => { body.scrollTop = 0; body.parentElement.scrollTop = 0; };
  const draw = () => {
    session((s) => s.setItem(OPEN_KEY, JSON.stringify({ page, had: [...had] })));
    body.replaceChildren(PAGES[page](store, onBackground, finish, (on) => { next.hidden = on; toTop(); }));
    toTop();
    counter.textContent = `${page + 1} / ${PAGES.length}`;
    label();
    skip.hidden = page === last;
  };
  next.addEventListener('click', () => {
    if (page === last) finish(end());
    else {
      page++;
      draw();
    }
  });
  skip.addEventListener('click', () => finish(null));
  draw();
  document.body.append(wrap);
  if (app) app.inert = true; // Tab stays in the guide
  changed();
  if (store.settings.playerBackground !== PlayerBackgrounds.PLAIN) onBackground(store.settings.playerBackground);
  next.focus();
}
