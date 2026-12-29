// Where choosing an ayah in the surah list leaves the player (player/engine.js). Playing itself is in tests/e2e.
import assert from 'node:assert/strict';
import test from 'node:test';
import { PlaybackMode } from '../../static/js/core/quran.js';

globalThis.Audio = class extends EventTarget { dataset = {}; paused = true; ended = false; };
globalThis.requestAnimationFrame ??= () => 0;
const { PlayerEngine } = await import('../../static/js/player/engine.js');

function choose({ playing = false, wantPlay = false, paused = true, ended = false }) {
  const asked = [];
  const player = Object.create(PlayerEngine.prototype, {
    playing: { value: playing }, wantPlay: { value: wantPlay }, audio: { value: { paused, ended } },
    mode: { value: PlaybackMode.REVISE, writable: true }, queue: { value: [], writable: true },
    setModeInternal: { value() {} }, playGlobal: { value: (id, { autoplay }) => asked.push(autoplay) },
  });
  player.goTo(10, PlaybackMode.REVISE);
  return asked[0];
}

test('an ayah chosen while the first sound is still loading is played, as when it had begun', () => {
  assert.equal(choose({ wantPlay: true, paused: false }), true);
  assert.equal(choose({ playing: true, wantPlay: true, paused: false }), true);
});

test('with nothing playing it stays quiet', () => {
  assert.equal(new PlayerEngine({ on() {} }, { proxy: false }).playingOrAboutTo, false, 'as it is made');
  assert.equal(choose({}), false);
  assert.equal(choose({ wantPlay: true, paused: false, ended: true }), false);
});
