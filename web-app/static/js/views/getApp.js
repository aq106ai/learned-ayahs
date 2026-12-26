// Getting the Android app: the page with the steps (#/android), and the card that offers it at the top
// of the page to someone reading on an Android device. core/androidApp.js has the links and the rules.

import { h, icon } from '../lib/dom.js';
import { PLAY_URL, TAKEN, TESTERS_GROUP_URL, mayOffer } from '../core/androidApp.js';
import { introIsOpen } from './intro.js';

import { tx } from '../core/i18n.js';

export function getAppView() {
  const outside = (url, label, testid) =>
    h('a', { class: 'btn primary', href: url, target: '_blank', rel: 'noopener', 'data-testid': testid }, label);
  const step = (n, title, text, link) =>
    h('li', { class: 'card step' },
      h('span', { class: 'step-number', 'aria-hidden': 'true' }, String(n)),
      h('div', { class: 'stack' }, h('h2', {}, title), h('p', {}, text), link ? h('div', {}, link) : null));
  const el = h('div', { class: 'page page-narrow get-app', 'data-testid': 'get-app-page' },
    h('header', { class: 'page-head' }, h('div', {},
      h('h1', {}, tx('Get the Android app')),
      h('p', { class: 'muted' }, tx('This is an early test: some things may still change, and for now Google Play offers the app only to people who join as testers. It takes three steps.')))),
    h('ol', { class: 'steps', role: 'list' },
      step(1, tx('Join the Google group'),
        tx('Open the group signed in to the Google account you use on your phone, then tap "Join group". The group has another name because it also serves the tests of our other apps.'),
        outside(TESTERS_GROUP_URL, tx('Open the Google group'), 'android-group')),
      step(2, tx('Become a tester and install the app'),
        tx('On Google Play, with the same account, tap "Become a tester", then install the app. If it says the app is not available yet, wait a few minutes after joining and try again.'),
        outside(PLAY_URL, tx('Open Google Play'), 'android-play')),
      step(3, tx('Keep it installed and use it'),
        tx('Please keep the app installed and revise with it: that helps it open to everyone.'))),
    h('section', { class: 'card stack' },
      h('p', {}, tx("The app is free. To bring over the list you have marked here, use Export here, then Import in the app's Settings.")),
      h('div', {}, h('a', { class: 'btn', href: '#/settings/export', 'data-testid': 'android-export' }, icon('download'), tx('Go to Export')))));
  return { el, title: tx('Get the Android app') };
}

const KEY = 'la.getApp';

/**
 * The card, in `host`: a live region above the page, which it pushes down, so it never lies over a
 * header's buttons. `mounted(route, el)` tells it which page is up.
 */
export function getAppOffer({ host, engine, leaveFocus }) {
  let saved = null;
  try { saved = localStorage.getItem(KEY); } catch { /* remembered for this visit only */ }
  const answer = (value) => {
    saved = value;
    try { localStorage.setItem(KEY, value); } catch { /* as above */ }
    update();
  };
  const installed = ['standalone', 'fullscreen', 'minimal-ui'].some((mode) => matchMedia(`(display-mode: ${mode})`).matches);
  let route = null;
  let page = null;
  let withdrawn = false; // it gave way to a recitation: not again in this visit, at every pause

  const card = () => h('div', { class: 'get-app-card', 'data-testid': 'get-app-card' },
    h('div', { class: 'text' },
      h('strong', {}, tx('Learned Ayahs for Android')),
      h('p', { class: 'small muted' }, tx('Free, and an early test for now.'))),
    h('a', { class: 'btn small primary', href: '#/android', 'data-testid': 'get-app-open', onClick: () => answer(TAKEN) }, tx('Get the app')),
    h('button', { class: 'btn ghost icon-only', type: 'button', 'aria-label': tx('Close'), title: tx('Close'), 'data-testid': 'get-app-close', onClick: () => answer(String(Date.now())) }, icon('x')));

  function update() {
    const reciting = Boolean(page?.classList.contains('reciting'));
    const playing = engine.isActive;
    const showing = host.childElementCount > 0;
    const show = !withdrawn && mayOffer({ userAgent: navigator.userAgent, installed, saved, now: Date.now(), route, welcome: introIsOpen(), reciting, playing });
    if (show === showing) return;
    if (showing && (reciting || playing)) withdrawn = true;
    const focused = host.contains(document.activeElement);
    host.replaceChildren(...(show ? [card()] : []));
    if (focused) leaveFocus();
  }

  // The player keeps to the height that is left (app.css, --offer-height).
  new ResizeObserver(() => document.documentElement.style.setProperty('--offer-height', `${host.offsetHeight}px`)).observe(host);
  // Recite & review marks the player's element while it is open; it has no event of its own.
  const recite = new MutationObserver(update);
  engine.on('state', update);
  window.addEventListener('la:intro', update);
  return {
    mounted(name, el) {
      route = name;
      page = el;
      recite.disconnect();
      if (name === 'player') recite.observe(el, { attributes: true, attributeFilter: ['class'] });
      update();
    },
  };
}
