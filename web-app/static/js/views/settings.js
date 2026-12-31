// Settings: reading, gestures, playback, Recite & review, offline, your data. What the app is, and its
// sources, are on a page of their own (views/about.js).
// Port of ui/settings/SettingsScreen.kt, plus web-only options.

import { confirmDialog, h, icon, toast } from '../lib/dom.js';
import { reciterFromKey } from '../core/reciters.js';
import { buildMaster } from '../core/quran.js';
import * as quran from '../services/quranData.js';
import { clearOfflineAudio, countCached, saveForOffline } from '../services/offline.js';
import { exportFlow, importFlow } from './common.js';
import { contentChoices } from './contentChoices.js';
import { TapChoice, chooseTap, tapChoice } from './tapMenu.js';
import { uiLanguagePicker } from './uiLanguage.js';
import { clearDownloaded, downloadedCount } from '../services/content.js';
import { removeModel } from '../services/recite.js';

import { unmarkEverything } from './markMany.js';
import { tx } from '../core/i18n.js';

/** `#/settings/export` opens at Export, for the page that offers the Android app. */
export function settingsView({ store, engine, server, params = [] }) {
  const s = () => store.settings;

  function toggle(key, title, description, { onTurnOn } = {}) {
    const input = h('input', {
      class: 'switch',
      type: 'checkbox',
      checked: s()[key],
      'data-testid': `setting-${key}`,
      onChange: async (e) => {
        if (e.target.checked && onTurnOn) {
          const ok = await onTurnOn();
          if (!ok) {
            e.target.checked = false;
            return;
          }
        }
        store.setSetting(key, e.target.checked);
      },
    });
    return h('label', { class: 'toggle-row' }, h('span', { class: 'text' }, h('strong', {}, title), h('span', {}, description)), input);
  }

  /** All three are always here: the way back to the options, and to a tap that does nothing. */
  function tapRow() {
    const choices = [[TapChoice.OPTIONS, tx('Show options')], [TapChoice.NEXT, tx('Next ayah')], [TapChoice.NOTHING, tx('Do nothing')]];
    const chips = choices.map(([choice, label]) => h('button', {
      class: 'chip', type: 'button', role: 'radio', 'data-testid': `tap-choice-${choice}`,
      onClick: () => { chooseTap(store, choice); draw(); },
    }, label));
    const words = h('span', {}, tx('In word by word, a tap goes to the next word.'));
    function draw() {
      const chosen = tapChoice(s());
      choices.forEach(([choice], i) => {
        chips[i].setAttribute('aria-checked', String(choice === chosen));
        chips[i].setAttribute('aria-pressed', String(choice === chosen));
      });
      words.hidden = chosen === TapChoice.NOTHING;
    }
    draw();
    return h('div', { class: 'toggle-row' }, h('div', { class: 'text' },
      h('strong', {}, tx('When you tap the ayah')),
      h('div', { class: 'chips', role: 'radiogroup', 'aria-label': tx('When you tap the ayah'), style: { margin: '8px 0' } }, chips),
      words));
  }

  const card = (title, sub, ...children) =>
    h('section', { class: 'card' }, h('h2', {}, title), sub ? h('p', { class: 'card-sub' }, sub) : null, ...children);

  // -- offline -----------------------------------------------------------------------------

  const offlineStatus = h('p', { class: 'small muted', 'data-testid': 'offline-status' }, tx('Checking…'));
  const offlineBar = h('div', { class: 'progress', hidden: true }, h('span'));
  const learnedUrls = () => {
    const reciter = reciterFromKey(s().reciter);
    const urls = engine.urls;
    const tracks = buildMaster(store.learned);
    return [urls.audhu(), urls.bismillah(), ...tracks.map((t) => urls.ayah(reciter, t.surah, t.ayah))];
  };
  async function wordClipUrls() {
    await quran.loadText();
    const urls = engine.urls;
    const out = [];
    for (const t of buildMaster(store.learned)) {
      const n = quran.contentWords(quran.wordsSync(t.surah, t.ayah)).length;
      for (let i = 0; i < n; i++) out.push(urls.word(t.surah, t.ayah, i));
    }
    return out;
  }
  async function refreshOffline() {
    if (!('caches' in globalThis)) {
      offlineStatus.textContent = tx('This browser cannot store audio for offline use.');
      return;
    }
    const urls = learnedUrls();
    const cached = await countCached(urls);
    offlineStatus.textContent = tx("Saved offline: {n} of {total} learned ayahs ({reciter}). The Qur'an text, meanings and timings are kept automatically once loaded.", { n: Math.max(cached - 2, 0), total: urls.length - 2, reciter: reciterFromKey(s().reciter).displayName });
  }
  async function runSave(getUrls, label) {
    const urls = await getUrls();
    if (!urls.length) {
      toast(tx('Mark some ayahs first.'));
      return;
    }
    offlineBar.hidden = false;
    const bar = offlineBar.firstChild;
    const result = await saveForOffline(urls, {
      onProgress: (done, total) => {
        bar.style.width = `${Math.round((done / total) * 100)}%`;
        offlineStatus.textContent = `${label}: ${done} / ${total}…`;
      },
    }).catch((err) => ({ error: err.message }));
    offlineBar.hidden = true;
    if (result.error) toast(result.error, { error: true });
    else if (result.failed) toast(tx('Saved, but {n} files could not be downloaded. Try again when online.', { n: result.failed }), { error: true });
    else toast(tx('Saved for offline use.'));
    refreshOffline();
  }

  const el = h(
    'div',
    { class: 'page page-narrow' },
    h('header', { class: 'page-head' }, h('div', {}, h('h1', {}, tx('Settings')))),
    card(tx('App language'), tx('The translation and word meanings follow it (Arabic shows none). You can choose others below.'), uiLanguagePicker()),
    card(
      tx('Translation and tafsir'),
      tx('Shown beside the Arabic in the player, the surah pages, shared text and videos. Saheeh International and the English word meanings come with the app; other editions download from Quran.com when chosen and are kept for offline use.'),
      contentChoices(store),
      h('div', { class: 'row', style: { marginTop: '10px' } },
        h('button', {
          class: 'btn small ghost', type: 'button', 'data-testid': 'content-clear',
          onClick: async () => {
            const n = await downloadedCount().catch(() => 0);
            if (!n) {
              toast(tx('Nothing is downloaded. The bundled translation and meanings always stay.'));
              return;
            }
            if (await confirmDialog(tx('Remove downloaded translations?'), tx('They will download again the next time they are shown.'), { confirm: tx('Remove'), danger: true })) {
              await clearDownloaded();
              toast(tx('Downloaded translations removed.'));
            }
          },
        }, icon('trash'), tx('Remove downloaded translations'))),
    ),
    card(
      tx('Gestures'),
      tx('Swipe or tap on the player to move between ayahs.'),
      toggle('swipeToNavigate', tx('Swipe to navigate'), tx('Swipe left/right on the player to move between ayahs (or words).')),
      tapRow(),
    ),
    card(
      tx('Playback'),
      null,
      toggle('seekInsideAyahAudio', tx('Seek to the word in the reader'), tx('When you move through words in the word-by-word reader, jump the ayah audio to that word.')),
      server.available && server.audioProxy
        ? toggle('streamDirect', tx('Stream directly from everyayah.com'), tx("Bypass this server's audio cache. Turn on if the server has no internet access."))
        : null,
    ),
    card(
      tx('Recite & review'),
      tx('Recite from memory, ayah after ayah. It goes on to the next ayah by itself, and plays a word back when it hears a mistake.'),
      toggle('recite', tx('Show the microphone button'), tx('In the player. The first time, it asks before downloading a listening model. Your voice stays on this device.')),
      h('p', { class: 'small muted' }, tx('This is a practice aid. It misses some mistakes and does not judge tajweed. It does not replace reciting to a teacher.')),
      h('div', { class: 'row' },
        h('button', {
          class: 'btn small ghost', type: 'button', 'data-testid': 'recite-remove',
          onClick: async () => toast(await removeModel().catch(() => false) ? tx('The listening model was removed.') : tx('The listening model is not on this device.')),
        }, icon('trash'), tx('Remove the listening model'))),
    ),
    card(
      tx('Word audio'),
      tx('Word-by-word playback uses one clip per word. Saving them lets it run without a connection.'),
      h('div', { class: 'row' },
        h('button', { class: 'btn small', type: 'button', onClick: () => runSave(wordClipUrls, 'Word clips') }, icon('download'), tx('Save word clips'))),
    ),
    card(
      tx('Offline'),
      tx('Keep your learned ayahs playable without a connection.'),
      offlineStatus,
      offlineBar,
      h('div', { class: 'row wrap' },
        h('button', { class: 'btn primary', type: 'button', 'data-testid': 'save-offline', onClick: () => runSave(learnedUrls, 'Saving') }, icon('download'), tx('Save learned ayahs for offline')),
        h('button', {
          class: 'btn ghost',
          type: 'button',
          onClick: async () => {
            if (await confirmDialog(tx('Remove offline audio?'), tx('Saved recitations will stream again next time.'), { confirm: tx('Remove'), danger: true })) {
              await clearOfflineAudio();
              refreshOffline();
            }
          },
        }, icon('trash'), tx('Remove offline audio')),
      ),
    ),
    card(
      tx('Your learned ayahs'),
      tx('Back up your list, move it between devices, or bring it in from the Android app. Files are interchangeable with the Android app.'),
      h('div', { class: 'row wrap' },
        h('button', { class: 'btn', type: 'button', 'data-testid': 'export', onClick: () => exportFlow(store) }, icon('download'), tx('Export')),
        h('button', { class: 'btn', type: 'button', onClick: () => importFlow(store) }, icon('upload'), tx('Import')),
        h('button', {
          class: 'btn danger',
          type: 'button',
          onClick: () => unmarkEverything(store),
        }, tx('Unmark all')),
      ),
    ),
    card(
      tx('About'),
      tx('What the app is for, why to revise, its sources and its privacy policy.'),
      h('div', { class: 'row wrap' },
        h('a', { class: 'btn small', href: '#/about', 'data-testid': 'settings-about' }, icon('info'), tx('About this app')),
        h('a', { class: 'btn small', href: '#/android', 'data-testid': 'settings-android' }, icon('phone'), tx('Get the Android app'))),
    ),
  );

  refreshOffline();
  const arrived = () => {
    if (params[0] !== 'export') return;
    const button = el.querySelector('[data-testid=export]');
    button.focus({ preventScroll: true });
    button.closest('.card').scrollIntoView({ block: 'center' });
  };
  return { el, title: tx('Settings'), arrived };
}
