// The Android app, offered from the web app: where to get it, and when the card that offers it may
// show. Pure, so the rules are unit-tested; views/getApp.js draws the page and the card.

/** While the app is an early test, its testers join this group first. */
export const TESTERS_GROUP_URL = 'https://groups.google.com/g/linkedinhelpers';
/** Where it is installed. Open to everyone, this becomes its ordinary store page. */
export const PLAY_URL = 'https://play.google.com/apps/testing/com.quran.learnedayahs';

/** Closed with its X, the card stays away for this long. */
export const CLOSED_FOR_MS = 30 * 24 * 60 * 60 * 1000;
/** What is remembered once "Get the app" was pressed: the card never returns. */
export const TAKEN = 'taken';

/** An Android phone's or tablet's browser. An app's WebView ("; wv)"), which may be ours, is not one. */
export function isAndroidBrowser(userAgent) {
  const ua = String(userAgent ?? '');
  return /\bAndroid\b/.test(ua) && !/;\s*wv\)|Windows Phone/.test(ua);
}

/** `saved` is TAKEN, the time it was closed (as text), or null. */
export function wasAnswered(saved, now) {
  if (saved === TAKEN) return true;
  const closed = Number(saved);
  return closed > 0 && now - closed < CLOSED_FOR_MS;
}

/** The page that the card leads to, and making a video (it plays the ayah), are left alone. */
const NOT_OVER = ['android', 'video'];

export function mayOffer({ userAgent, installed, saved, now, route, welcome, reciting, playing }) {
  return isAndroidBrowser(userAgent) && !installed && !wasAnswered(saved, now)
    && !NOT_OVER.includes(route) && !welcome && !reciting && !playing;
}
