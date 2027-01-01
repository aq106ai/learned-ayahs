// The player: an immersive ayah reader with playback controls, and the
// surah list as a side panel. Port of ui/PlayerScreen.kt and ui/AyahTextSection.kt.

import { append, dialog, formatTime, h, icon, toast } from '../lib/dom.js';
import { onHold } from '../lib/hold.js';
import {
  PlaybackMode,
  RepeatMode,
  TOTAL_AYAHS,
  VERSE_COUNTS,
  globalToSurahAyah,
  surahLabel,
  surahName,
  trackTitle,
} from '../core/quran.js';
import { sectionKey, sectionsBySurah } from '../core/ayahSections.js';
import { contentWords, words as ayahWords, wordsSync } from '../services/quranData.js';
import { RECITERS, reciterFromKey } from '../core/reciters.js';
import { REVISION_DELAY_CHOICES } from '../state/store.js';
import { learnedCountsBySurah } from './common.js';
import { onQuranRedrawn, quranText, setQuran } from './quranText.js';
import { wordReader } from './wordReader.js';
import { surahPanel } from './surahPanel.js';
import { editPin, pinCard } from './pins.js';
import { startTip } from './tip.js';
import { pointingTips, swipeTip } from './firstTips.js';
import { TapChoice, chooseTap, tapChoice, tapMenu } from './tapMenu.js';
import { playerBackground } from './playerBackground.js';
import { download } from './video.js';
import { showTafsir } from './tafsir.js';
import { SETTLE_MS, closeListener, explain, hearsMistake, recite, reviewLabel } from './recite.js';
import { wordClips } from './wordClip.js';
import { offersAyah } from '../services/recite.js';
import { WordResult } from '../core/reciteJudge.js';
import { photoSubjects, thumbUrl, translation } from '../video/data.js';
import { ASPECTS, VideoExporter, fileName } from '../video/exporter.js';
import { currentPalette, setScene } from './sceneColours.js';
import { PlayerBackgrounds } from '../video/plan.js';
import { BackgroundScenes, THEMES, variant } from '../video/scenes.js';
import { copyPlain, sharePlain, shareTextOf } from '../video/shareText.js';
import { onContentLoaded, translationLanguageSync } from '../services/content.js';

import { contentIsHidden } from '../core/contentLanguage.js';
import { tx } from '../core/i18n.js';
export function playerView({ store, engine, server, go, guide, byLink = false }) {
  // One word at a time on screen, or the whole ayah. What plays is separate (engine.wordPlayback).
  const wordView = () => Boolean(store.settings.wordView);
  let reader = null;
  let expanded = false;
  let wakeLock = null;
  // Recite & review: the panel while it is open, and its engine for the next time.
  let reciting = null;
  const reciteShared = { listener: null };
  // The student's own voice at each mistake: in memory, until the player is left.
  const ownVoice = new Map();
  const MAX_VOICES = 40;
  /** The oldest go when there are too many, those of words that were only not clear before any mistake's. */
  function keepVoice(key, wav) {
    ownVoice.delete(key);
    if (wav) ownVoice.set(key, wav);
    while (ownVoice.size > MAX_VOICES) {
      const mistakes = new Set(store.mistakes.map((m) => mistakeKey(m.id, m.word)));
      ownVoice.delete([...ownVoice.keys()].find((k) => k !== key && !mistakes.has(k)) ?? ownVoice.keys().next().value);
    }
  }
  const mistakeKey = (id, word) => `${id}:${word}`;

  // -- header ------------------------------------------------------------------------------

  const meta = h('div', { class: 'meta', 'data-testid': 'player-meta' });
  // Everything that is not transport lives behind the header's three dots. Mode and view are one
  // item each, named for what choosing it does, so the menu is rebuilt whenever either changes.
  const menuItems = h('div', { class: 'player-menu-items', role: 'menu' });
  const menuSummary = h('summary', { class: 'btn ghost icon-only', 'aria-label': tx('More options'), title: tx('More options'), 'data-testid': 'open-actions-menu' }, icon('more'));
  const menuEl = h('details', { class: 'player-menu' }, menuSummary, menuItems);
  const menuItem = (label, iconName, testid, action, disabled = false) => h('button', {
    class: 'btn ghost', type: 'button', role: 'menuitem', 'data-testid': testid, disabled,
    onClick: () => { menuEl.open = false; menuSummary.focus(); action(); },
  }, icon(iconName), h('span', {}, label));
  // The settings listener below redraws the reader, the menu and the footer.
  const showWords = () => store.setSetting('wordView', true);
  const showAyah = () => store.setSetting('wordView', false);
  /** With nothing marked there is nothing to revise: say so, and let the surah go on. */
  const chooseMode = (mode) => {
    if (mode === PlaybackMode.REVISE && !store.learned.size) tip.show('learned');
    else engine.setMode(mode);
  };
  const learnedInSurah = (surah) => learnedCountsBySurah(store.learned).get(surah) ?? 0;
  /** A tap on the ayah brings up what can be done with it (askTap). */
  const tapHasOptions = () => Boolean(engine.track) && tapChoice(store.settings) === TapChoice.OPTIONS;
  const tafsir = ({ surah, ayah }) => showTafsir(store, surah, ayah);
  /**
   * What is about the ayah is in the options of a tap on it, and here is what is about the player. Where a tap does
   * something else, all of it is here.
   */
  function renderMenu() {
    const options = tapHasOptions();
    const other = engine.mode === PlaybackMode.FULL_SURAH ? PlaybackMode.REVISE : PlaybackMode.FULL_SURAH;
    const translated = store.settings.showAyahTranslation;
    const meanings = store.settings.showWordTranslations;
    // Only with the whole Qur'an learned is it the same list either way. A surah learned in full is not
    // enough: Full Surah Mode is also the way to all the other surahs.
    const sameList = other === PlaybackMode.FULL_SURAH && store.learned.size >= TOTAL_AYAHS;
    menuItems.replaceChildren(...[
      // The way to them by keyboard, by a screen reader, and for whoever knew them here.
      options ? menuItem(tx('Ayah options'), 'tap', 'ayah-options', () => askTap()) : null,
      sameList ? null : menuItem(other === PlaybackMode.REVISE ? tx('Revise Learned Ayahs') : tx('Full Surah Mode'), 'repeat', `mode-${other}`, () => chooseMode(other)),
      options ? null : wordView()
        ? menuItem(tx('View Full Ayah'), 'type', 'view-ayah', showAyah)
        : menuItem(tx('Word by Word'), 'type', 'toggle-word-by-word', showWords),
      menuItem(translated ? tx('Hide Translation') : tx('Show Translation'), 'globe', 'toggle-translation', () => store.setSetting('showAyahTranslation', !translated)),
      menuItem(meanings ? tx('Hide Word Meanings') : tx('Show Word Meanings'), 'layers', 'toggle-word-meanings', () => store.setSetting('showWordTranslations', !meanings)),
      store.settings.recite && (store.mistakes.length || store.checks.length)
        ? menuItem(reviewLabel(store.mistakes.length, store.checks.length), 'mic', 'open-mistakes', () => openMistakesPanel()) : null,
      h('hr'),
      ...(options ? [] : [
        menuItem(pinnedAt() ? tx('Edit pin') : tx('Pin this ayah'), 'pin', 'pin-this-ayah', () => pinOrEdit(), !engine.track),
        menuItem(tx('Tafsir'), 'book', 'tafsir', () => { if (engine.track) tafsir(engine.track); }, !engine.track),
        menuItem(tx('Share'), 'share', 'share', () => openShareDialog(), !engine.track),
      ]),
      menuItem(tx('Theme'), 'image', 'open-background', () => openBackgroundDialog()),
      menuItem(tx('Settings'), 'settings', 'player-settings', () => go('settings')),
    ].filter(Boolean));
  }
  const closeMenus = (event) => {
    if (!menuEl.open) return;
    if (event.key === 'Escape') {
      menuEl.open = false;
      menuSummary.focus();
    } else if (event.type === 'click' && !menuEl.contains(event.target)) menuEl.open = false;
  };
  document.addEventListener('click', closeMenus);
  /** The three dots' menu from the ayah itself: beside the pointer, or in its own place for a finger. */
  function openMenu(at) {
    if (menuSummary.getAttribute('aria-disabled') === 'true') return;
    tips.stop();
    menuEl.open = true;
    menuSummary.focus({ preventScroll: true });
    menuItems.classList.toggle('at-pointer', Boolean(at));
    if (!at) return;
    const from = menuEl.getBoundingClientRect();
    const within = (value, size, room) => Math.max(8, Math.min(value, room - size - 8));
    menuItems.style.left = `${within(at.x, menuItems.offsetWidth, document.documentElement.clientWidth) - from.left}px`;
    menuItems.style.top = `${within(at.y, menuItems.offsetHeight, window.innerHeight) - from.top}px`;
  }
  menuEl.addEventListener('toggle', () => {
    if (menuEl.open) { tips.stop(); return; }
    menuItems.classList.remove('at-pointer');
    menuItems.style.left = '';
    menuItems.style.top = '';
  });
  menuSummary.addEventListener('click', (e) => { if (menuSummary.getAttribute('aria-disabled') === 'true') e.preventDefault(); });
  document.addEventListener('keydown', closeMenus);
  const reciteBtn = h('button', { class: 'btn ghost icon-only', type: 'button', hidden: true, 'aria-label': tx('Recite & review'), title: tx('Recite & review'), 'data-testid': 'recite', onClick: () => (reciting ? reciting.back() : startReciting()) }, icon('mic'));
  const head = h('div', { class: 'player-head' },
    reciteBtn,
    meta,
    h('button', { class: 'btn ghost icon-only', type: 'button', 'aria-label': tx('Surahs'), title: tx('Surahs'), 'data-testid': 'open-surah-panel', onClick: () => openSurahPanel() }, icon('list')),
    menuEl,
  );
  const background = playerBackground({ engine, store });

  // -- reader ------------------------------------------------------------------------------

  const readerHost = h('div', { class: 'reader-inner' });
  const readerEl = h('div', { class: 'reader', 'data-testid': 'reader' }, readerHost);
  let wordEls = [];

  function emptyState() {
    return h(
      'div',
      { class: 'empty', 'data-testid': 'player-empty' },
      h('h2', {}, tx('No ayahs marked yet.')),
      h('p', {}, tx('Mark the ayahs you have memorised. Your revision plays exactly these.')),
      h('div', { class: 'row wrap', style: { justifyContent: 'center' } },
        h('button', { class: 'btn primary', type: 'button', onClick: () => guide('know') }, tx('Choose what you know')),
        h('a', { class: 'btn', href: '#/surahs' }, tx('Browse surahs')),
      ),
    );
  }

  function wholeAyah() {
    const words = engine.words;
    const showTr = store.settings.showWordTranslations;
    let content = 0;
    wordEls = [];
    const flow = h(
      'div',
      { class: 'ayah-flow', lang: 'ar', 'data-testid': 'ayah-text' },
      words.map((w) => {
        const el = h(
          'span',
          { class: `word${w.isEnd ? ' end' : ''}` },
          quranText('span', { class: 'ar' }, w.text),
          showTr && !w.isEnd ? h('span', { class: 'tr' }, w.translation ?? '') : null,
        );
        if (!w.isEnd) {
          const index = content++;
          el.dataset.index = String(index);
          wordEls.push(el);
        }
        return el;
      }),
    );
    const t = engine.track;
    // The whole ayah's meaning (Saheeh International), when it's on.
    const meaning = t && store.settings.showAyahTranslation ? h('p', { class: 'ayah-translation', 'data-testid': 'ayah-translation' }) : null;
    if (meaning) translation(t.surah, t.ayah).then((text) => { meaning.textContent = text ?? ''; fitAyah(); }).catch(() => {});
    return h(
      'div',
      {},
      engine.introLabel ? h('div', { class: 'intro-label', 'data-testid': 'intro-label' }, engine.introLabel) : null,
      words.length ? flow : h('p', { class: 'muted', style: { textAlign: 'center' } }, tx('Loading ayah text…')),
      meaning,
      t ? h('div', { class: 'ayah-caption' }, `${surahName(t.surah)} · ${tx('Ayah {n}', { n: t.ayah })}`) : null,
    );
  }

  const readerKind = () => {
    if (!engine.track) return 'empty';
    return wordView() && !reciting ? 'word' : 'whole'; // reciting covers and marks a whole ayah
  };
  let renderedKind = null;
  let renderedIntro = null;

  function renderReader() {
    lastActive = -2;
    readerEl.scrollTop = 0;
    // A setting changed, and it is still the same ayah: at the same word.
    const start = reader && reader.globalId() === engine.track?.globalId ? reader.word : 0;
    reader?.destroy();
    reader = null;
    renderedKind = readerKind();
    renderedIntro = engine.introLabel;
    renderMenu();
    if (!engine.track) {
      readerEl.classList.remove('tap');
      readerHost.replaceChildren(emptyState());
      renderFit(false);
      return;
    }
    if (renderedKind === 'word') {
      reader = wordReader({
        engine, store, start, busy: () => menuEl.open,
        ask: (at) => {
          if (!tapHasOptions()) return false;
          tapped = at;
          return true;
        },
      });
      readerEl.classList.remove('tap');
      readerHost.replaceChildren(reader.el);
      renderFit(false);
    } else {
      readerEl.classList.toggle('tap', store.settings.tapToAdvance && !reciting);
      readerHost.replaceChildren(wholeAyah());
      reciting?.attach(wordEls);
      reciting?.keepInView();
      fitAyah();
      updateHighlight();
    }
  }

  let tapped = null; // where a tap was that asks what to do
  let lastActive = -2;
  function updateHighlight() {
    const active = reciting ? -1 : engine.activeWord;
    if (active === lastActive) return;
    lastActive = active;
    wordEls.forEach((el, i) => el.classList.toggle('active', i === active));
    if (engine.playing && active >= 0 && store.settings.ayahOverflowMode === 'AUTO_SCROLL' && readerEl.scrollHeight > readerEl.clientHeight) {
      const word = wordEls[active];
      if (word) {
        const viewport = readerEl.getBoundingClientRect();
        const bounds = word.getBoundingClientRect();
        const target = readerEl.scrollTop + bounds.top + bounds.height / 2 - viewport.top - readerEl.clientTop - readerEl.clientHeight / 2;
        readerEl.scrollTo({ top: Math.max(0, Math.min(target, readerEl.scrollHeight - readerEl.clientHeight)), behavior: 'smooth' });
      }
    }
  }

  /** FIT_TO_SCREEN: shrink the ayah's font just enough that it fits without scrolling. */
  let fitFrame = 0;
  let disposed = false;
  // Beside the pin, under the ayah: only for one that is too long for the screen, whichever way it is shown now.
  const fitBtn = h('button', {
    class: 'pin-btn', type: 'button', hidden: true, 'data-testid': 'fit-ayah',
    onClick: () => store.setSetting('ayahOverflowMode', fits() ? 'AUTO_SCROLL' : 'FIT_TO_SCREEN'),
  });
  const fits = () => store.settings.ayahOverflowMode === 'FIT_TO_SCREEN';
  function renderFit(long) {
    const label = fits() ? tx('Auto scroll') : tx('Fit to screen');
    if (fitBtn.title !== label) {
      fitBtn.title = label;
      fitBtn.setAttribute('aria-label', label);
      fitBtn.replaceChildren(icon(fits() ? 'scroll' : 'fit'));
    }
    if (!long && document.activeElement === fitBtn) moreBtn.focus({ preventScroll: true });
    fitBtn.hidden = !long;
  }
  const overflows = () => readerEl.scrollHeight > readerEl.clientHeight + 1 || readerEl.scrollWidth > readerEl.clientWidth + 1;
  function fitAyah() {
    cancelAnimationFrame(fitFrame);
    fitFrame = requestAnimationFrame(() => {
      if (disposed || !readerEl.isConnected) return;
      if (renderedKind !== 'whole') { renderFit(false); return; }
      readerHost.style.removeProperty('--ayah-size');
      readerHost.style.removeProperty('--ayah-fit');
      renderFit(engine.words.length > 0 && readerEl.clientHeight > 0 && overflows());
      if (!fits()) return;
      const first = readerHost.querySelector('.ar');
      if (!first || readerEl.clientHeight <= 0) return;
      const base = parseFloat(getComputedStyle(first).fontSize);
      const minimum = Math.min(base, parseFloat(getComputedStyle(document.documentElement).fontSize) * 1.1);
      for (let size = base; size > minimum && overflows();) {
        size = Math.max(minimum, size - 1);
        readerHost.style.setProperty('--ayah-size', `${size}px`);
        readerHost.style.setProperty('--ayah-fit', (size / base).toFixed(3));
      }
      // If translations still exceed the viewport, retain a top-accessible scroll fallback.
      if (reciting) reciting.keepInView();
      else readerEl.scrollTop = 0;
    });
    requestAnimationFrame(offerSwipeTip); // after that frame: the ayah has its size
  }
  const readerResize = new ResizeObserver(fitAyah);
  readerResize.observe(readerEl);
  document.fonts?.addEventListener('loadingdone', fitAyah);
  const offRedrawn = onQuranRedrawn(fitAyah);


  // Whole-ayah navigation uses a short swipe, as on Android. Only the paged word reader
  // uses a halfway threshold. Scrolling vertically or returning a drag is never a tap.
  let ayahDrag = null;
  readerEl.addEventListener('pointerdown', (e) => {
    tapped = null;
    // With the three dots open a tap only closes them.
    if (reader || reciting || menuEl.open || e.button !== 0 || ayahDrag || e.target.closest('a, button')) return;
    ayahDrag = { id: e.pointerId, x: e.clientX, y: e.clientY, moved: false };
  });
  readerEl.addEventListener('pointermove', (e) => {
    if (!ayahDrag || e.pointerId !== ayahDrag.id) return;
    ayahDrag.moved ||= Math.hypot(e.clientX - ayahDrag.x, e.clientY - ayahDrag.y) > 10;
  });
  readerEl.addEventListener('pointerup', (e) => {
    if (!ayahDrag || e.pointerId !== ayahDrag.id) return;
    const { x, y, moved } = ayahDrag;
    ayahDrag = null;
    if (reader || !engine.track || e.target.closest('a, button')) return;
    const dx = e.clientX - x;
    const dy = e.clientY - y;
    // A swipe or tap is Next or Previous: an ayah, or a word while the words play one at a time
    // (the footer's outer buttons then move by ayah).
    const step = (delta) => (delta > 0 ? engine.next() : engine.prev());
    if (Math.abs(dx) >= 56 && Math.abs(dx) > Math.abs(dy)) {
      if (store.settings.swipeToNavigate) { swipe.close(); step(dx > 0 ? 1 : -1); }
    } else if (!moved && Math.hypot(dx, dy) <= 10 && store.settings.tapToAdvance) {
      if (store.settings.tapAsks) tapped = { x: e.clientX, y: e.clientY };
      else step(1);
    }
  });
  // At the click, which comes last: a menu that is there before it could be what it lands on.
  readerEl.addEventListener('click', () => {
    if (tapped && engine.track && !reciting) askTap(tapped);
    tapped = null;
  });
  const cancelAyahDrag = () => { ayahDrag = null; };
  readerEl.addEventListener('pointercancel', cancelAyahDrag);
  readerEl.addEventListener('pointerleave', cancelAyahDrag);
  onHold(readerEl, {
    // Text that is selected is there to be copied, with the browser's own menu.
    allowed: (target) => Boolean(engine.track) && !reciting && !target.closest('a, button') && (getSelection()?.isCollapsed ?? true),
    held: (at) => {
      cancelAyahDrag();
      reader?.letGo();
      openMenu(at);
    },
  });

  /**
   * What can be done with the ayah: `at` the tap, or in the middle, from the three dots. The choices are about the ayah
   * that was tapped, and "Play & Repeat" one word at a time about its word, though the sound may have gone on; "Next" goes
   * on from where it is by then. Playing and reciting have their buttons on screen.
   */
  let asked = null;
  function askTap(at = null) {
    const t = engine.track;
    if (!t) return;
    const { globalId, surah, ayah } = t;
    const middle = () => {
      const { left, top, width, height } = readerEl.getBoundingClientRect();
      return { x: left + width / 2, y: top + height / 4 };
    };
    const still = () => engine.track?.globalId === globalId;
    const word = reader ? reader.word : null; // the one on screen, by itself
    const byWord = word !== null || engine.wordPlayback;
    const onward = () => {
      if (!still()) return;
      if (reader) reader.step(1);
      else engine.next();
    };
    const repeating = word !== null ? engine.repeatWord : engine.repeat === RepeatMode.AYAH && !engine.repeatWord;
    const place = [surahName(surah), tx('Ayah {n}', { n: ayah })];
    if (word !== null) place.push(tx('word {n}', { n: word + 1 }));
    asked?.close();
    asked = tapMenu({
      at: at ?? middle(),
      title: place.join(' · '),
      items: [
        { label: byWord ? tx('Next word') : tx('Next ayah'), icon: 'next', testid: 'tap-next', act: onward },
        repeating
          ? { label: tx('Stop repeating'), icon: 'repeat', testid: 'tap-repeat', act: () => (word !== null ? engine.setRepeatWord(false) : engine.setRepeat(RepeatMode.OFF)) }
          : {
            label: tx('Play & Repeat'), icon: 'repeat', testid: 'tap-repeat',
            act: () => {
              if (word !== null) { engine.playWordOnRepeat(globalId, word); return; }
              if (!still()) engine.playGlobal(globalId);
              engine.setRepeat(RepeatMode.AYAH);
              if (!engine.playingOrAboutTo) engine.play();
            },
          },
        { label: tx('Tafsir'), icon: 'book', testid: 'tap-tafsir', act: () => tafsir(t) },
        word !== null
          ? { label: tx('View Full Ayah'), icon: 'type', testid: 'tap-full-ayah', act: showAyah }
          : { label: tx('Word by Word'), icon: 'type', testid: 'tap-word-by-word', act: showWords },
        { label: tx('Share'), icon: 'share', testid: 'tap-share', act: () => openShareDialog(t) },
        { label: pinnedAt(globalId) ? tx('Edit pin') : tx('Pin this ayah'), icon: 'pin', testid: 'tap-pin', act: () => pinOrEdit(globalId) },
        null,
        {
          label: byWord ? tx('Next word on every tap') : tx('Next ayah on every tap'),
          icon: 'check', testid: 'tap-always', act: () => { chooseTap(store, TapChoice.NEXT); onward(); },
        },
      ],
    });
  }

  // -- controls ----------------------------------------------------------------------------

  const nowTitle = h('div', { class: 'title', 'data-testid': 'now-playing' });
  const nowMode = h('span', { class: 'badge', 'data-testid': 'mode-label' });
  // Pinned from the menu, at once, and the card says what else can be done with it. The pin beside the title is
  // there only on a pinned ayah: a button that is always there was one more thing for someone new to wonder about.
  const pins = pinCard({ store, edit: (id) => editPin(store, id, engine.track?.globalId) });
  function pinnedAt(globalId = engine.track?.globalId) {
    return Boolean(globalId && store.isPinned(globalId));
  }
  function pinOrEdit(globalId = engine.track.globalId) {
    swipe.close(); // the pin's card comes up there
    const here = store.listPins(globalId);
    pins.close();
    if (here.length > 1) openSurahPanel({ onPinned: true });
    else if (here.length) editPin(store, here[0].id, globalId);
    else pins.pinned(store.addPin(globalId));
  }
  const pinBtn = h('button', {
    class: 'pin-btn on', type: 'button', hidden: true, 'aria-label': tx('Edit pin'), title: tx('Edit pin'), 'data-testid': 'pin',
    onClick: () => pinOrEdit(),
  }, icon('pin'));
  function renderPin() {
    const focused = document.activeElement === pinBtn;
    pinBtn.hidden = !pinnedAt();
    if (focused && pinBtn.hidden) moreBtn.focus();
  }
  const playBtn = h('button', { class: 'round play', type: 'button', 'data-testid': 'play', onClick: () => engine.toggle() });
  const prevBtn = h('button', { class: 'round', type: 'button', 'data-testid': 'prev', onClick: () => engine.prev() });
  const nextBtn = h('button', { class: 'round', type: 'button', 'data-testid': 'next', onClick: () => engine.next() });
  // While the words play one at a time, Previous and Next step words and these move by ayah.
  const prevAyahBtn = h('button', { class: 'round small', type: 'button', hidden: true, 'aria-label': tx('Previous ayah'), title: tx('Previous ayah'), 'data-testid': 'prev-ayah', onClick: () => engine.stepAyah(-1) }, icon('prev'));
  const nextAyahBtn = h('button', { class: 'round small', type: 'button', hidden: true, 'aria-label': tx('Next ayah'), title: tx('Next ayah'), 'data-testid': 'next-ayah', onClick: () => engine.stepAyah(1) }, icon('next'));
  const moreBtn = h('button', {
    class: 'btn ghost icon-only',
    type: 'button',
    'aria-label': tx('More controls'),
    'data-testid': 'expand-controls',
    onClick: () => {
      expanded = !expanded;
      renderMore();
    },
  });
  const seekInput = h('input', { type: 'range', min: '0', max: '1000', value: '0', 'aria-label': tx('Seek'), 'data-testid': 'seek' });
  const posLabel = h('span', {}, '0:00');
  const durLabel = h('span', {}, '0:00');
  const seekRow = h('div', { class: 'seek' }, posLabel, seekInput, durLabel);
  let seeking = false;
  seekInput.addEventListener('input', () => {
    seeking = true;
    posLabel.textContent = formatTime((seekInput.value / 1000) * engine.durationMs);
  });
  seekInput.addEventListener('change', () => {
    seeking = false;
    engine.seek((seekInput.value / 1000) * engine.durationMs);
  });
  const errorText = h('span', { class: 'spacer' });
  const errorRow = h('div', { class: 'notice error row', hidden: true, role: 'alert', 'data-testid': 'player-error' },
    errorText,
    h('button', { class: 'btn small', type: 'button', 'data-testid': 'retry', onClick: () => engine.retry() }, icon('refresh'), tx('Retry')));
  const more = h('div', { class: 'more', 'data-testid': 'more-controls' });
  const reciteHost = h('div', { class: 'recite-host', hidden: true });
  const reviewHost = h('div', { class: 'review-host', role: 'status', hidden: true });
  // What someone who has marked nothing is told of Recite & review, once (seenReciteTip), and of revising.
  const tip = startTip({
    onChoose: () => { reciting?.close(); guide('know'); },
    onClosed: (focused) => { if (focused) (reciting ?? playBtn).focus(); },
  });
  function tipOnce(kind, setting) {
    if (store.learned.size || store.settings[setting]) return;
    store.setSetting(setting, true);
    tip.show(kind);
  }

  // The first tips: at the microphone, then at Mark, for someone new who skipped the welcome or came by a link;
  // and after those, or by itself for everybody else, the one about swiping.
  const tips = pointingTips();
  let swipeTurn = false;
  const swipe = swipeTip({ room: () => readerEl.getBoundingClientRect().bottom - readerHost.getBoundingClientRect().bottom });
  function offerSwipeTip() {
    swipe.check();
    if (!swipeTurn || disposed || store.settings.seenSwipeTip || !store.settings.swipeToNavigate) return;
    if (renderedKind !== 'whole' || reciting || engine.introLabel || engine.wordPlayback || !engine.words.length || !pins.el.hidden) return;
    if (swipe.show()) store.setSetting('seenSwipeTip', true);
  }
  const markLink = () => [...document.querySelectorAll('[data-testid=nav-surahs]')].find((link) => link.offsetParent);
  function firstTips() {
    const last = () => { swipeTurn = true; offerSwipeTip(); };
    if (store.learned.size || store.settings.seenStartTip) { last(); return; }
    store.setSetting('seenStartTip', true);
    tips.run([
      { testid: 'tip-recite-here', anchor: () => (reciteBtn.hidden || !reciteBtn.isConnected ? null : reciteBtn), side: () => 'below', text: tx('Recite aloud with this button, and the app helps you review your mistakes.') },
      { testid: 'tip-mark-here', anchor: markLink, side: () => (markLink()?.closest('.tabbar') ? 'above' : 'beside'), text: tx('Mark the ayahs you have learned here. Then you can revise and review only those.') },
    ], last);
  }
  // Not in a tab that nobody has looked at yet.
  const whenSeen = () => {
    if (document.visibilityState !== 'visible') return;
    document.removeEventListener('visibilitychange', whenSeen);
    firstTips();
  };

  const controls = h(
    'div',
    { class: 'controls' },
    reciteHost,
    errorRow,
    h('div', { class: 'now' }, h('div', { class: 'now-text' }, nowTitle, nowMode), fitBtn, pinBtn, moreBtn),
    h('div', { class: 'transport' }, prevAyahBtn, prevBtn, playBtn, nextBtn, nextAyahBtn),
    seekRow,
    more,
  );

  const chip = (label, pressed, onClick, testid) =>
    h('button', { class: 'chip', type: 'button', 'aria-pressed': String(pressed), onClick, 'data-testid': testid }, label);

  function renderMore() {
    moreBtn.replaceChildren(icon(expanded ? 'chevronDown' : 'chevronUp'));
    more.hidden = !expanded;
    if (!expanded) return;
    const mode = engine.mode;
    const repeat = engine.repeat;
    const repeatWord = engine.repeatWord;
    const clips = store.settings.useWordClips;
    const t = engine.track;
    // "Surah" repeats this surah's learned ayahs in the learned list; say so when there is more
    // than one of them to repeat.
    const surahChip = mode === PlaybackMode.REVISE && t && learnedInSurah(t.surah) > 1 ? tx('Surah learned ayahs') : tx('Surah');
    const pick = (r) => chip({ AYAH: tx('Ayah'), SURAH: surahChip, OFF: tx('Off') }[r], !repeatWord && r === repeat, () => engine.setRepeat(r), `repeat-${r}`);
    const groups = [
      // One choice of four. Word repeats the word being recited, in either view.
      h('div', {}, h('div', { class: 'label' }, tx('Repeat')), h('div', { class: 'chips' },
        pick(RepeatMode.AYAH),
        pick(RepeatMode.SURAH),
        chip(tx('Word'), repeatWord, () => engine.setRepeatWord(!repeatWord), 'repeat-word'),
        pick(RepeatMode.OFF),
      )),
    ];
    if (repeat === RepeatMode.AYAH || repeatWord) {
      groups.push(h('div', {},
        h('div', { class: 'label' }, tx('Pause before repeat — time to revise or press Next')),
        h('div', { class: 'chips' }, REVISION_DELAY_CHOICES.map((s) =>
          chip(s === 0 ? tx('Off') : `${s}s`, s === store.settings.revisionDelaySeconds, () => engine.setRevisionDelay(s), `delay-${s}`))),
      ));
    }
    // Word clips are a recording of their own (Quran.com's), so while they are on the reciter is not heard.
    groups.push(
      h('div', {}, h('div', { class: 'label' }, tx('Reciter')),
        h('select', { class: 'select', 'aria-label': tx('Reciter'), 'data-testid': 'player-reciter', disabled: clips, onChange: (e) => store.setSetting('reciter', e.target.value) },
          RECITERS.map((r) => h('option', { value: r.key, selected: r.key === store.settings.reciter }, r.displayName)))),
      h('label', { class: 'toggle-row' },
        h('span', { class: 'text' },
          h('strong', {}, tx('Recite individual words')),
          h('span', {}, tx('Turns off the reciter chosen above and plays only the words, one at a time.')),
        ),
        h('input', { class: 'switch', type: 'checkbox', 'data-testid': 'word-clips', checked: clips, onChange: (e) => store.setSetting('useWordClips', e.target.checked) }),
      ));
    more.replaceChildren(...groups);
  }

  function renderState() {
    renderMenu();
    renderPin();
    const t = engine.track;
    reciteBtn.hidden = !store.settings.recite || !t || !offersAyah(t.surah, t.ayah);
    const active = engine.isActive;
    playBtn.replaceChildren(icon(active ? 'pause' : 'play', { filled: true }));
    playBtn.setAttribute('aria-label', active ? tx('Pause') : tx('Play'));
    playBtn.disabled = !t;
    prevBtn.disabled = !t;
    nextBtn.disabled = !t;
    const words = engine.wordPlayback && Boolean(t);
    prevAyahBtn.hidden = !words;
    nextAyahBtn.hidden = !words;
    if (prevBtn.dataset.words !== String(words)) {
      prevBtn.dataset.words = String(words);
      prevBtn.replaceChildren(icon(words ? 'chevronLeft' : 'prev'));
      nextBtn.replaceChildren(icon(words ? 'chevronRight' : 'next'));
      prevBtn.setAttribute('aria-label', words ? tx('Previous word') : tx('Previous'));
      nextBtn.setAttribute('aria-label', words ? tx('Next word') : tx('Next'));
      prevBtn.title = prevBtn.getAttribute('aria-label');
      nextBtn.title = nextBtn.getAttribute('aria-label');
    }
    nowTitle.textContent = engine.introLabel ?? (t ? `${t.index}. ${trackTitle(t.surah, t.ayah)}` : tx('Nothing to play yet'));
    if (engine.gapPending) nowTitle.textContent += tx(' · pausing before repeat');
    nowMode.textContent = engine.modeLabel;
    errorRow.hidden = !engine.error;
    errorText.textContent = engine.error ? `${engine.error} ${tx('Check your connection, or save ayahs for offline in Settings.')}` : '';
    seekRow.hidden = engine.wordPlayback || !t;
    if (t) {
      const pos = engine.mode === PlaybackMode.FULL_SURAH ? tx('{n} of {total}', { n: t.ayah, total: VERSE_COUNTS[t.surah - 1] }) : tx('{n} of {total}', { n: engine.index + 1, total: engine.queue.length });
      meta.textContent = `${surahName(t.surah)} · ${tx('Ayah {n}', { n: t.ayah })} · ${pos}`;
    } else {
      meta.textContent = tx('Revise');
    }
    if (expanded) renderMore();
  }

  // -- recite & review ---------------------------------------------------------------------

  /** `start`: the word to begin from. */
  function startReciting(start = 0, onward = false) {
    const t = engine.track;
    if (!t || reciting || !store.settings.recite || !offersAyah(t.surah, t.ayah)) return;
    closePanel();
    pins.close();
    tips.stop();
    swipe.close();
    asked?.close();
    engine.pause();
    reciting = recite({
      engine,
      shared: reciteShared,
      start,
      onward,
      mistakes: () => store.mistakes.length,
      checks: () => store.checks.length,
      isLearned: (id) => store.learned.has(id),
      options: () => store.settings,
      setOption: (key, value) => store.setSetting(key, value),
      onMistake: ({ id, word, kind, wav, again }) => {
        const key = mistakeKey(id, word);
        const listed = store.mistakes.find((m) => m.id === id && m.word === word);
        // Until it is Done, the list keeps the recording in which something wrong was heard, and what it
        // says of it. A later one may be a right recitation, misheard.
        const keeps = listed && ownVoice.has(key) && hearsMistake({ reason: listed.kind });
        if (keeps) { store.noteMistake({ id, word, kind: listed.kind, again }); return; }
        store.noteMistake({ id, word, kind, again });
        keepVoice(key, wav);
      },
      onCheck: ({ id, word, kind, wav }) => {
        if (store.mistakes.some((m) => m.id === id && m.word === word)) return;
        store.noteCheck({ id, word, kind });
        keepVoice(mistakeKey(id, word), wav);
      },
      onReview: () => openMistakesPanel(),
      onSession: (on) => {
        // Its items show or play the ayah, or leave it, which would give it away or lose its marks.
        menuSummary.setAttribute('aria-disabled', String(on));
        offerReview(!on);
      },
      onClose: () => {
        reciting = null;
        if (disposed) return;
        showReciting();
        if (document.activeElement === document.body) reciteBtn.focus({ preventScroll: true });
      },
      onNext: () => {
        startReciting(0, true);
        if (!reciting) toast(tx('Recite & review is not available for this ayah.'));
      },
    });
    showReciting();
    tipOnce('recite', 'seenReciteTip');
    reciting?.focus();
  }

  /**
   * A session is over and there are mistakes to review: a small card says so for ten seconds, or for as
   * long as it has the keyboard's focus. It comes up under the finger that ended the session, so a press
   * just after that is not an answer to it.
   */
  let reviewTimer = 0;
  function offerReview(on) {
    clearTimeout(reviewTimer);
    if (disposed) return;
    reviewHost.hidden = !on || !store.mistakes.length;
    if (reviewHost.hidden) { reviewHost.replaceChildren(); return; }
    const leave = () => {
      if (reviewHost.contains(document.activeElement)) reviewTimer = setTimeout(leave, 1000);
      else offerReview(false);
    };
    reviewTimer = setTimeout(leave, 10000);
    const from = performance.now() + SETTLE_MS;
    const once = (act) => () => { if (performance.now() >= from) act(); };
    reviewHost.replaceChildren(h('div', { class: 'review-popup', 'data-testid': 'review-popup' },
      h('div', {},
        h('strong', {}, tx('Mistakes to review ({n})', { n: store.mistakes.length })),
        h('p', { class: 'small muted' }, tx('Hear each word again, and your own voice where it went wrong.'))),
      h('button', { class: 'btn small primary', type: 'button', 'data-testid': 'review-now', onClick: once(() => { offerReview(false); openMistakesPanel(); }) }, tx('Review')),
      h('button', { class: 'btn ghost icon-only', type: 'button', 'aria-label': tx('Close'), title: tx('Close'), 'data-testid': 'review-later', onClick: once(() => offerReview(false)) }, icon('x'))));
  }

  /** The recite panel takes the controls' place, so nothing below invites a tap that plays. */
  function showReciting() {
    el.classList.toggle('reciting', Boolean(reciting));
    reciteBtn.setAttribute('aria-pressed', String(Boolean(reciting)));
    reciteHost.hidden = !reciting;
    reciteHost.replaceChildren(...(reciting ? [reciting.el] : []));
    renderReader();
    renderState();
  }

  function renderTick() {
    updateHighlight();
    if (!seeking) {
      const d = engine.durationMs;
      const p = Math.min(engine.positionMs, d || Infinity);
      posLabel.textContent = formatTime(p);
      durLabel.textContent = formatTime(d);
      seekInput.value = d ? String(Math.round((p / d) * 1000)) : '0';
    }
  }

  // -- side panels -------------------------------------------------------------------------

  let panel = null;
  // The surah list keeps itself in step with the engine while it is open; dropped with the panel.
  let panelOff = null;
  function closePanel() {
    panelOff?.();
    panelOff = null;
    panel?.remove();
    panel = null;
  }
  /** `tabs` take the title's place; the title is then only for screen readers. */
  function openPanel(side, title, body, { tabs = null, under = null, foot = null } = {}) {
    closePanel();
    tips.stop();
    panel = h('div', {},
      h('div', { class: 'scrim', onClick: closePanel }),
      h('aside', { class: `panel ${side}`, role: 'dialog', 'aria-label': title },
        h('div', { class: `panel-head${tabs ? ' with-tabs' : ''}` }, tabs ?? h('h2', {}, title),
          h('button', { class: 'btn ghost icon-only', type: 'button', 'aria-label': tx('Close'), onClick: closePanel }, icon('x'))),
        under,
        h('div', { class: 'panel-body' }, body),
        foot,
      ),
    );
    document.body.append(panel);
    (tabs?.querySelector('[aria-selected=true]') ?? panel.querySelector('input, button'))?.focus();
  }

  /** The ayahs a section covers: "Ayahs 255–257", or just the ayah when it is one on its own. */
  const sectionRange = (section) => (section.from === section.to
    ? tx('Ayah {n}', { n: section.from })
    : tx('Ayahs {from}–{to}', { from: section.from, to: section.to }));
  const sectionsLabel = (n) => (n === 1 ? tx('1 section') : tx('{n} sections', { n }));

  /**
   * Revise by section: a full screen of every unbroken run of ayahs you have marked, surah by
   * surah and numbered 1, 2, 3… within each, named by its ayah numbers alone so it can be
   * recited from memory. A row peeks at its first word when the numbers are not prompt enough,
   * and Go to sends the player to the section's first ayah.
   *
   * It is a screen, not a reading mode: the reader behind it is untouched. The surah list offers it
   * in its Learned tab, and Go to revises: the learned ayahs are the queue these sections describe.
   */
  function openSectionsScreen() {
    const bySurah = sectionsBySurah(store.learned);
    const total = [...bySurah.values()].reduce((n, sections) => n + sections.length, 0);
    const body = h('div', { class: 'stack', 'data-testid': 'sections-screen' });
    if (!total) {
      body.append(h('p', { class: 'muted' }, tx('No ayahs marked yet.')));
      openPanel('full', tx('Sections'), body);
      return;
    }
    body.append(h('div', { class: 'muted small' }, tx('{surahs} surahs · {n} sections', { surahs: bySurah.size, n: total })));

    // The word is read when first asked for: the text is already loaded in the player, and the
    // async path is only the cold case (a screen opened before quran_text.json has landed).
    const setFirstWord = (section, el) => {
      const pick = (words) => { setQuran(el, contentWords(words ?? [])[0]?.text); };
      const loaded = wordsSync(section.surah, section.from);
      if (loaded?.length) pick(loaded);
      else ayahWords(section.surah, section.from).then(pick).catch(() => {});
    };

    const sectionRow = (section) => {
      const key = sectionKey(section);
      const word = h('span', { class: 'section-word', lang: 'ar', 'data-testid': `word-${key}`, hidden: true });
      const peek = h('button', {
        class: 'btn ghost icon-only', type: 'button', 'aria-pressed': 'false',
        'aria-label': tx('Show the first word'), title: tx('Show the first word'),
        'data-testid': `peek-${key}`,
        onClick: () => {
          const show = word.hidden;
          if (show && !word.textContent) setFirstWord(section, word);
          word.hidden = !show;
          peek.setAttribute('aria-pressed', String(show));
          const label = show ? tx('Hide the first word') : tx('Show the first word');
          peek.setAttribute('aria-label', label);
          peek.title = label;
        },
      }, icon('type'));
      const playing = engine.track
        && engine.track.globalId >= section.firstGlobalId
        && engine.track.globalId <= section.lastGlobalId;
      return h('div', { class: `section-row${playing ? ' current' : ''}`, 'data-section': key },
        // Its number within the surah, which is how a section is referred to out loud.
        h('span', { class: 'section-num' }, String(section.index)),
        h('div', { class: 'section-row-main' },
          h('span', { class: 'section-range' }, sectionRange(section)),
          section.count > 1 ? h('span', { class: 'sub muted small' }, tx('{n} ayahs', { n: section.count })) : null,
          word,
        ),
        peek,
        h('button', {
          class: 'btn small', type: 'button', 'data-testid': `goto-${key}`,
          onClick: () => { closePanel(); engine.goTo(section.firstGlobalId, PlaybackMode.REVISE); },
        }, tx('Go to')),
      );
    };

    const list = h('div', { 'data-testid': 'sections-surahs' });
    for (const [surah, sections] of bySurah) {
      const block = h('details', { class: 'group', 'data-surah': String(surah) },
        h('summary', {},
          h('span', {}, surahLabel(surah)),
          h('span', { class: 'sub muted small', style: { marginInlineStart: 'auto' } }, sectionsLabel(sections.length))),
        ...sections.map(sectionRow));
      // Open on the surah being revised, so the screen lands where the user is.
      block.open = surah === engine.track?.surah;
      list.append(block);
    }
    body.append(list);
    openPanel('full', tx('Sections'), body);
    body.querySelector('details[open]')?.scrollIntoView({ block: 'start' });
  }

  /**
   * Words that went wrong in Recite & review, to hear and recite again, and below them those that were not
   * clear, which are never called mistakes. The student clears both.
   */
  function openMistakesPanel() {
    // It shows and plays words, which would give away an ayah being recited.
    if (reciting?.listening) reciting.close();
    offerReview(false);
    const clips = wordClips(engine);
    const list = h('div', { class: 'stack' });
    /** `mistake`, or a word to `check`: the same row, but for what is said and how to recite it again. */
    const row = (type) => ({ id, word, kind, times }) => {
      const check = type === 'check';
      const [surah, ayah] = globalToSurahAyah(id);
      const text = h('span', { class: 'arabic', lang: 'ar' });
      const pick = (words) => { setQuran(text, contentWords(words ?? [])[word]?.text); };
      const loaded = wordsSync(surah, ayah);
      if (loaded?.length && word >= contentWords(loaded).length) return null; // no such word
      if (loaded?.length) pick(loaded);
      else ayahWords(surah, ayah).then(pick).catch(() => {});
      const own = ownVoice.get(mistakeKey(id, word));
      return h('div', { class: 'recite-word mistake-row', [`data-${type}`]: `${surah}:${ayah}:${word + 1}` },
        h('div', { class: 'recite-word-head' }, text, h('span', { class: 'small muted' }, trackTitle(surah, ayah))),
        h('p', { class: 'small' }, explain({ result: check ? WordResult.NOT_SURE : WordResult.MISTAKE, reason: kind, own })),
        times > 1 ? h('p', { class: 'small muted' }, tx('Noted {n} times', { n: times })) : null,
        h('div', { class: 'row wrap recite-actions' },
          h('button', { class: 'btn small', type: 'button', 'data-testid': `${type}-hear`, onClick: () => clips.word(surah, ayah, word) }, icon('volume'), tx('Hear this word')),
          own ? h('button', { class: 'btn small', type: 'button', 'data-testid': `${type}-own`, onClick: () => clips.own(own) }, icon('headphones'), tx('Hear yourself')) : null,
          h('button', {
            class: 'btn small', type: 'button', 'data-testid': `${type}-recite`,
            onClick: () => {
              closePanel();
              reciting?.close();
              engine.playGlobal(id, { autoplay: false });
              startReciting(check ? word : 0);
            },
          }, icon('mic'), check && word ? tx('Recite from this word') : tx('Recite this ayah')),
          h('button', {
            class: 'btn small ghost', type: 'button', 'data-testid': `${type}-remove`,
            onClick: () => { clips.stop(); ownVoice.delete(mistakeKey(id, word)); if (check) store.removeCheck(id, word); else store.removeMistake(id, word); draw(); },
          }, icon('check'), tx('Done'))));
    };
    function draw() {
      const rows = store.mistakes.map(row('mistake')).filter(Boolean);
      const doubtful = store.checks.map(row('check')).filter(Boolean);
      list.replaceChildren(...rows);
      if (!rows.length && !(onlyChecks && doubtful.length)) list.append(h('p', { class: 'muted' }, tx('Nothing to review.')));
      clear.hidden = !store.mistakes.length;
      checks.hidden = !store.checks.length;
      checks.replaceChildren(
        ...(onlyChecks ? [] : [h('h3', {}, tx('Words to check'))]),
        h('p', { class: 'small muted' }, tx('The app was not sure it heard these. They may be fine.')),
        ...doubtful, clearChecks);
    }
    const clearing = (testid, all, forget) => h('button', {
      class: 'btn ghost', type: 'button', 'data-testid': testid,
      onClick: () => { clips.stop(); for (const m of all()) ownVoice.delete(mistakeKey(m.id, m.word)); forget(); draw(); },
    }, icon('trash'), tx('Clear the list'));
    const clear = clearing('mistakes-clear', () => store.mistakes, () => store.clearMistakes());
    const clearChecks = clearing('checks-clear', () => store.checks, () => store.clearChecks());
    const checks = h('section', { class: 'stack', 'aria-label': tx('Words to check'), 'data-testid': 'checks' });
    const onlyChecks = !store.mistakes.length && store.checks.length > 0; // as it opens: its title stays
    draw();
    openPanel('end', onlyChecks ? tx('Words to check') : tx('Mistakes to review'), h('div', { class: 'stack', 'data-testid': 'mistakes' },
      h('p', { class: 'small muted' }, tx('Words from Recite & review. The app can mishear, so listen before you trust it. The list stays on this device, and your own voice only until you leave the player.')),
      list, clear, checks));
    panelOff = () => { clips.stop(); reciting?.refresh(); };
  }

  function openSurahPanel({ onPinned = false } = {}) {
    pins.close();
    const list = surahPanel({ onPinned, engine, store, close: closePanel, openSections: openSectionsScreen, chooseKnown: () => guide('know') });
    openPanel('end', tx('Surahs'), list.body, { tabs: list.tabs, under: list.find, foot: list.foot });
    list.opened();
    const offTrack = engine.on('track', list.follow);
    const offPins = store.on((what) => { if (what === 'pins' || what === 'all') list.pinsChanged(); });
    panelOff = () => { offTrack(); offPins(); };
  }

  // -- background and share -----------------------------------------------------------------

  async function openBackgroundDialog() {
    const subjects = await photoSubjects();
    const current = () => store.settings.playerBackground;
    const pick = (value) => {
      // A background is the look of a shared video, translation included; turning one on brings
      // the translation with it. It can be switched off again from the three-dot menu.
      if (current() === PlayerBackgrounds.PLAIN && value !== PlayerBackgrounds.PLAIN && !contentIsHidden()) store.setSetting('showAyahTranslation', true);
      store.setSetting('playerBackground', value);
      draw();
    };
    const thumbs = new BackgroundScenes(72, 128);
    // Drawn once each: every pick redraws the dialog, and repainting dozens of scenes each time
    // stalled it on a slow phone. The same canvas is simply moved into the new row.
    const drawnThumbs = new Map();
    const drawnThumb = (key) => {
      if (!drawnThumbs.has(key)) {
        const c = h('canvas', { width: 72, height: 128 });
        thumbs.draw(c.getContext('2d'), variant(key, 0), 2000);
        drawnThumbs.set(key, c);
      }
      return drawnThumbs.get(key);
    };
    const body = h('div', { class: 'stack', 'data-testid': 'background-dialog' });
    function draw() {
      const tile = (title, value, image) => h('button', {
        class: `theme-tile small${current() === value ? ' selected' : ''}`, type: 'button', 'aria-pressed': String(current() === value),
        'data-testid': `background-${value}`, onClick: () => pick(value),
      }, h('span', { class: 'theme-pic' }, image), h('span', { class: 'theme-name' }, title));
      const theme = store.settings.theme;
      // append() skips a null child; the native replaceChildren would print it as "null".
      body.replaceChildren();
      append(body, [
        h('div', { class: 'chips' }, [['DARK', tx('Dark')], ['LIGHT', tx('Light')], ['SYSTEM', tx('Match system')]].map(([value, label]) =>
          chip(label, theme === value, () => { store.setSetting('theme', value); draw(); }, `theme-${value}`))),
        h('div', { class: 'small muted' }, tx('Background')),
        h('div', { class: 'chips' },
          chip(tx('Plain'), current() === PlayerBackgrounds.PLAIN, () => pick(PlayerBackgrounds.PLAIN), 'background-plain'),
          chip(tx('Matched scenes'), current() === PlayerBackgrounds.MATCHED, () => pick(PlayerBackgrounds.MATCHED), 'background-matched'),
          subjects.length ? chip(tx('Matched photos'), current() === PlayerBackgrounds.PHOTOS, () => pick(PlayerBackgrounds.PHOTOS), 'background-photos') : null),
        h('p', { class: 'small muted' }, tx('Matched follows what each ayah is about, as in a shared video. Or choose one for every ayah:')),
        h('div', { class: 'theme-row' }, THEMES.map((t) => tile(t.title, t.key, drawnThumb(t.key)))),
        subjects.length ? h('div', { class: 'theme-row' }, subjects.map((s) => tile(s.title, s.themeKey, h('img', { src: thumbUrl(s), alt: '', loading: 'lazy' })))) : null,
        h('p', { class: 'small muted' }, tx('Dark or Light also colours a scene or photo.')),
        h('p', { class: 'small muted' }, tx('Scenes of sky, land, water, light and pattern, and CC0 nature photos from Wikimedia Commons, never people or animals. A moving background uses a little more battery.')),
      ]);
    }
    draw();
    await dialog({ title: tx('Theme'), content: body, actions: [{ label: tx('Done'), value: true, primary: true }] });
    thumbs.release();
  }

  async function openShareDialog(t = engine.track) {
    if (!t) return;
    let aspect = 'PORTRAIT';
    const shapes = h('div', { class: 'chips' });
    const drawShapes = () => shapes.replaceChildren(...ASPECTS.map((a) => chip(a.ratio, a.key === aspect, () => { aspect = a.key; drawShapes(); }, `share-aspect-${a.key}`)));
    drawShapes();
    let arabic = true;
    let english = !contentIsHidden() || store.settings.showAyahTranslation || store.settings.showWordTranslations;
    const languages = h('div', { class: 'chips' });
    const drawLanguages = () => languages.replaceChildren(
      chip(tx('Arabic'), arabic, () => { if (arabic && !english) return; arabic = !arabic; drawLanguages(); }, 'share-text-arabic'),
      chip(translationLanguageSync(), english, () => { if (english && !arabic) return; english = !english; drawLanguages(); }, 'share-text-english'),
    );
    drawLanguages();
    const status = h('p', { class: 'small muted', 'data-testid': 'share-status' });
    const content = h('div', { class: 'stack', 'data-testid': 'share-dialog' },
      h('p', { class: 'small muted' }, tx('A video of it recited, a picture of it as it looks now, or the words themselves.')),
      h('div', { class: 'small muted' }, tx('Image shape')), shapes,
      h('div', { class: 'small muted' }, tx('Text')), languages,
      h('button', {
        class: 'btn', type: 'button', 'data-testid': 'share-text',
        onClick: async () => {
          status.textContent = '';
          try {
            await sharePlain(await shareTextOf(t.surah, t.ayah, t.ayah, arabic, english));
          } catch (e) {
            status.textContent = e.message || "The text couldn't be shared.";
          }
        },
      }, tx('Share text')),
      h('button', {
        class: 'btn', type: 'button', 'data-testid': 'copy-text',
        onClick: async () => {
          try { await copyPlain(shareTextOf(t.surah, t.ayah, t.ayah, arabic, english)); }
          catch (e) { status.textContent = e.message || "The text couldn't be copied."; }
        },
      }, tx('Copy text')),
      status);
    // The word being recited, unless an intro is playing or the ayah hasn't started. With word
    // clips the position is into the word's own file, not the ayah: use where the word starts.
    let atMs = null;
    if (!engine.introLabel && engine.track?.globalId === t.globalId) {
      if (engine.wordPlayback && engine.wordFileMode) {
        const start = engine.segments?.[engine.wordIndex]?.[0];
        if (start != null) atMs = start + 1;
      } else if (engine.positionMs > 0) {
        atMs = engine.positionMs;
      }
    }
    let drawing = false;
    const choice = await dialog({
      title: tx('Share this ayah'),
      content,
      actions: [
        { label: tx('Share video'), value: 'video' },
        {
          label: tx('Share image'), value: 'image', primary: true,
          onClick: async () => {
            if (drawing) return false; // a second tap while the first is still drawing
            drawing = true;
            status.textContent = tx('Drawing the image…');
            try {
              await shareImage(t, aspect, atMs);
              return true;
            } catch (e) {
              status.textContent = e.message || "The image couldn't be made.";
              return false;
            } finally {
              drawing = false;
            }
          },
        },
      ],
    });
    if (choice === 'video') go(`/video/${t.surah}/${t.ayah}/player`);
  }

  async function shareImage(t, aspect, atMs) {
    const s = store.settings;
    const bg = s.playerBackground;
    const request = {
      surah: t.surah, fromAyah: t.ayah, toAyah: t.ayah, reciter: reciterFromKey(s.reciter), aspect,
      wordByWord: s.showWordTranslations, wordFocus: Boolean(s.wordView), fullTranslation: s.showAyahTranslation, opening: false, credits: false,
      themeKey: bg === PlayerBackgrounds.PLAIN || bg === PlayerBackgrounds.MATCHED || bg === PlayerBackgrounds.PHOTOS ? null : bg,
      photos: bg === PlayerBackgrounds.PHOTOS || bg.startsWith('photo:'),
    };
    const exporter = new VideoExporter({ proxy: Boolean(server?.available && server.audioProxy) && !s.streamDirect });
    const shape = ASPECTS.find((a) => a.key === aspect);
    const canvas = await exporter.still(request, shape.width, atMs);
    const blob = await (canvas.convertToBlob ? canvas.convertToBlob({ type: 'image/jpeg', quality: 0.92 }) : new Promise((r) => canvas.toBlob(r, 'image/jpeg', 0.92)));
    const name = fileName(request, 'jpg');
    const file = new File([blob], name, { type: 'image/jpeg' });
    if (navigator.canShare?.({ files: [file] })) {
      try {
        await navigator.share({ files: [file] });
        return;
      } catch (e) {
        if (e?.name === 'AbortError') return; // closed the share sheet
        // NotAllowedError: drawing took long enough that the browser no longer counts the share
        // as following the tap. Save it instead of doing nothing.
      }
    }
    download(blob, name);
    toast(tx('Image saved to your downloads.'));
  }

  // -- wake lock & keys --------------------------------------------------------------------

  async function keepAwake() {
    if (!('wakeLock' in navigator) || !engine.track || document.visibilityState !== 'visible') return;
    try {
      wakeLock = await navigator.wakeLock.request('screen');
    } catch {
      wakeLock = null;
    }
  }
  const onVisible = () => {
    if (document.visibilityState === 'visible') keepAwake();
  };
  const onKey = (e) => {
    if (e.target.closest('.player-menu[open]')) return;
    if (e.key === 'Escape' && e.target.closest('.dialog-wrap')) return; // it closes that, and not the panel below
    if (e.key === 'Escape' && panel) {
      closePanel();
      return;
    }
    if (reciting) {
      // Only Escape: a stray Space or arrow must not play the ayah or leave it.
      if (e.key === 'Escape' && !e.repeat && !e.target.closest('.dialog-wrap')) reciting.back();
      return;
    }
    if (panel || e.target.closest('input, textarea, select, .dialog-wrap') || e.metaKey || e.ctrlKey || e.altKey) return;
    if (e.key === ' ') {
      if (e.target.closest('button, a')) return; // the focused control handles its own Space
      e.preventDefault();
      engine.toggle();
    } else if (e.key === 'k') {
      e.preventDefault();
      engine.toggle();
    } else if (e.key === 'ArrowLeft') {
      engine.next(); // right-to-left: the next ayah is to the left
    } else if (e.key === 'ArrowRight') {
      engine.prev();
    }
  };
  document.addEventListener('visibilitychange', onVisible);
  document.addEventListener('keydown', onKey);

  // -- wiring ------------------------------------------------------------------------------

  const el = h('div', { class: 'player' }, background.el, head, tip.el, reviewHost, readerEl, swipe.el, pins.el, controls);
  // The scene on screen colours the whole app, dark or light as the theme says (sceneColours.js).
  // Here it only decides how see-through the bars and the card are.
  function markLightScene() {
    const light = Boolean(currentPalette()?.isLight);
    el.classList.toggle('light-scene', light);
    document.getElementById('app')?.classList.toggle('light-scene', light);
  }
  background.hooks.onScene = (spec) => {
    // No scene yet is not "no background": keep the last colours until the first one is drawn.
    if (!spec && store.settings.playerBackground !== PlayerBackgrounds.PLAIN) return;
    setScene(spec);
    markLightScene();
  };
  function applyBackground() {
    const on = store.settings.playerBackground !== PlayerBackgrounds.PLAIN;
    el.classList.toggle('with-bg', on);
    // The scene fills the window, and the sidebar and tab bar go translucent over it.
    document.getElementById('app')?.classList.toggle('scene', on);
    background.refresh();
  }
  const offs = [
    engine.on('track', () => {
      lastActive = -2;
      // Another ayah: let go of the microphone. (New word meanings also say 'track'.)
      if (reciting && engine.track?.globalId !== reciting.globalId) reciting.close();
      // The word reader follows the engine itself; the whole-ayah view shows the new words.
      if (renderedKind !== 'word' || readerKind() !== 'word') renderReader();
      renderState();
    }),
    engine.on('state', () => {
      // Something was chosen to play, say on a surah's page: that is not reciting any more.
      if (reciting && engine.playing && !engine.audio.paused) reciting.close();
      if (readerKind() !== renderedKind || (renderedKind === 'whole' && engine.introLabel !== renderedIntro)) renderReader();
      renderState();
    }),
    engine.on('tick', renderTick),
    store.on((what) => { if (what === 'mistakes') renderMenu(); }),
    store.on((what) => { if (what === 'pins' || what === 'all') { renderMenu(); renderPin(); } }),
    store.on(() => { if (store.learned.size) { tip.close(); tips.stop(); } }),
    store.on((what) => { if (what === 'settings' || what === 'all') {
      applyBackground();
      markLightScene(); // main.js has already re-applied the colours for a theme change
      renderReader();
      renderState();
    } }),
    // A translation or word meanings that finished downloading: show them. The word reader picks
    // new meanings up as it moves, so only the whole-ayah view is redrawn.
    onContentLoaded(() => { if (renderedKind === 'whole') renderReader(); }),
  ];
  applyBackground();
  markLightScene();
  renderReader();
  renderState();
  renderMore();
  renderTick();
  keepAwake();
  void go;
  // Not behind the welcome, which is on its way for someone new who did not come by a link.
  if (engine.track && (store.settings.seenIntro || byLink)) {
    document.addEventListener('visibilitychange', whenSeen);
    requestAnimationFrame(() => { if (!disposed) whenSeen(); }); // once it is on the page, beside its buttons
  }
  const onGuide = () => { tips.stop(); asked?.close(); };
  window.addEventListener('la:intro', onGuide);

  return {
    el,
    title: tx('Revise'),
    /** The welcome's Recite: as the microphone button, from the first ayah here that can be recited. */
    recite() {
      const at = engine.queue.findIndex((t, i) => i >= engine.index && offersAyah(t.surah, t.ayah));
      if (at > engine.index) engine.loadIndex(at);
      if (!store.settings.recite) store.setSetting('recite', true); // switched off in Settings, and asked for now
      startReciting();
    },
    destroy() {
      document.removeEventListener('click', closeMenus);
      document.removeEventListener('keydown', closeMenus);
      document.removeEventListener('visibilitychange', whenSeen);
      window.removeEventListener('la:intro', onGuide);
      disposed = true;
      tips.destroy();
      swipe.close();
      asked?.close();
      pins.close();
      reciting?.close();
      closeListener(reciteShared);
      cancelAnimationFrame(fitFrame);
      readerResize.disconnect();
      document.fonts?.removeEventListener('loadingdone', fitAyah);
      offRedrawn();
      offs.forEach((off) => off());
      reader?.destroy();
      background.destroy();
      document.getElementById('app')?.classList.remove('scene', 'light-scene');
      closePanel();
      document.removeEventListener('visibilitychange', onVisible);
      document.removeEventListener('keydown', onKey);
      wakeLock?.release?.().catch(() => {});
    },
  };
}

