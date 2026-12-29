// About (#/about): what the app is for, why to revise, the sources and the privacy policy. In the side panel,
// and on a phone in Settings. Android has the same at the end of its Settings (ui/settings/SettingsScreen.kt).

import { h, icon } from '../lib/dom.js';
import { sourcesAndDisclaimer } from './terms.js';
import { tx } from '../core/i18n.js';

const VERSION = '1.6.1';
const REPOSITORY = 'https://github.com/aq106ai/learned-ayahs';

export function aboutView({ guide }) {
  const card = (title, ...children) => h('section', { class: 'card stack' }, h('h2', {}, title), ...children);
  const does = (iconName, name, text) => h('div', { class: 'guide-does' },
    h('span', { class: 'mark-icon' }, icon(iconName)),
    h('div', {}, h('strong', {}, name), h('p', { class: 'small muted' }, text)));
  const outside = (url, label, testid) => h('a', { class: 'btn small', href: url, target: '_blank', rel: 'noopener', 'data-testid': testid }, label);

  const el = h('div', { class: 'page page-narrow about', 'data-testid': 'about-page' },
    h('header', { class: 'page-head' }, h('div', {}, h('h1', {}, tx('About')))),
    // The welcome's own words.
    card(tx("Mark what you've memorised, and this app will help you revise it."),
      does('headphones', tx('Listen'), tx('Repeat an ayah, go word by word, or follow along.')),
      does('mic', tx('Recite'), tx('Say it from memory while the app listens. It helps when you forget.')),
      h('div', {}, h('button', { class: 'btn small', type: 'button', 'data-testid': 'show-intro', onClick: () => guide() }, tx('See the welcome guide again')))),
    card(tx('Why revise'),
      h('div', { class: 'stack', 'data-testid': 'hadith' },
        h('p', { class: 'arabic', lang: 'ar', style: { fontSize: '1.5rem', textAlign: 'center', margin: 0 } },
          'تَعَاهَدُوا هَذَا الْقُرْآنَ، فَوَالَّذِي نَفْسُ مُحَمَّدٍ بِيَدِهِ لَهُوَ أَشَدُّ تَفَلُّتًا مِنَ الْإِبِلِ فِي عُقُلِهَا'),
        h('p', { style: { margin: 0 } }, tx('"Keep refreshing your knowledge of the Qur\'an, for by Him in Whose Hand my soul is, it is more liable to escape than camels which are tied."')),
        h('p', { class: 'small muted', style: { margin: 0 } }, tx('Sahih al-Bukhari 5033 · Sahih Muslim 791')))),
    card(tx('Sources and disclaimer'), h('div', { class: 'small' }, sourcesAndDisclaimer())),
    card(tx('Privacy and source code'),
      h('p', { class: 'small', style: { margin: 0 } }, tx('Learned Ayahs web v{version} · open source (MIT).', { version: VERSION })),
      h('div', { class: 'row wrap' },
        outside(`${REPOSITORY}/blob/main/PRIVACY.md`, tx('Privacy policy'), 'about-privacy'),
        outside(REPOSITORY, tx('Source code and Android app'), 'about-source'))),
  );
  return { el, title: tx('About') };
}
