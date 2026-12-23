// Plays one word from the reciter's clips, or a stretch of the student's own voice, for Recite &
// review and its list of mistakes. One thing at a time.

import { audioUrls } from '../core/reciters.js';
import { toast } from '../lib/dom.js';
import { tx } from '../core/i18n.js';

/** A word's clip that has not ended by now is not going to. */
const CLIP_MS = 6000;

export function wordClips(engine) {
  let audio = null;
  let timer = 0;
  let url = null;

  function stop() {
    clearTimeout(timer);
    audio?.pause();
    audio = null;
    if (url) URL.revokeObjectURL(url);
    url = null;
  }

  /** `then()` runs once it has been played, or could not be; not if it was stopped. */
  function start(src, then, { limit = 0, fallback = null, failure }) {
    engine.pause();
    const mine = new Audio(src);
    audio = mine;
    const over = () => {
      if (audio !== mine) return;
      stop();
      then();
    };
    mine.addEventListener('ended', over);
    if (limit) timer = setTimeout(over, limit);
    // A browser may refuse sound it was not asked for by a tap. The word is on screen all the same.
    const play = () => mine.play().catch((err) => { if (err.name === 'NotAllowedError') over(); });
    let next = fallback;
    mine.addEventListener('error', () => {
      if (audio !== mine) return;
      if (next && next !== mine.src) {
        mine.src = next;
        next = null;
        play();
        return;
      }
      toast(failure, { error: true });
      over();
    });
    play();
  }

  return {
    get playing() { return Boolean(audio && !audio.paused && !audio.ended); },
    stop,
    word(surah, ayah, i, then = () => {}) {
      stop();
      // As the player does: the server's cache first, then the source itself.
      start(engine.urls.word(surah, ayah, i), then, {
        limit: CLIP_MS,
        fallback: audioUrls({ proxy: false }).word(surah, ayah, i),
        failure: tx("That word's audio could not be loaded."),
      });
    },
    /** @param {Uint8Array} wav */
    own(wav) {
      stop();
      url = URL.createObjectURL(new Blob([wav], { type: 'audio/wav' }));
      start(url, () => {}, { failure: tx('That recording could not be played.') });
    },
  };
}
