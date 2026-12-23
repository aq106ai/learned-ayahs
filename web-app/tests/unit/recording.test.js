// core/recording.js: the student's own voice, by the engine's clock.

import { test } from 'node:test';
import assert from 'node:assert/strict';
import { Recording } from '../../static/js/core/recording.js';

const RATE = 44100;
const BLOCK = 4096;
/** Silence, with a tone during [from, to) seconds. */
function record(recording, seconds, from, to) {
  const samples = Float32Array.from({ length: seconds * RATE }, (_, i) => (i >= from * RATE && i < to * RATE ? 0.05 * Math.sin(i / 10) : 0));
  for (let i = 0; i + BLOCK <= samples.length; i += BLOCK) recording.push(samples.slice(i, i + BLOCK), RATE);
}
const pcm = (wav) => new Int16Array(wav.buffer, 44);
const loud = (wav) => pcm(wav).filter((x) => Math.abs(x) > 500).length / pcm(wav).length;

test('gives back the stretch asked for, however long it has run, and loud enough', () => {
  const recording = new Recording();
  record(recording, 60, 50, 51);
  const wav = recording.wav(50000, 51000);
  assert.equal(String.fromCharCode(...wav.slice(0, 4)), 'RIFF');
  assert.ok(Math.abs(pcm(wav).length - 16000) < 20);
  assert.ok(loud(wav) > 0.9);
  assert.ok(Math.max(...pcm(wav)) > 10000, 'a quiet voice is made louder');
  assert.equal(loud(recording.wav(48900, 49900)), 0);
});

test('keeps only the latest, and says when a stretch is gone', () => {
  const recording = new Recording(10);
  record(recording, 30, 0, 1);
  assert.equal(recording.wav(0, 1000), null);
  assert.ok(recording.wav(25000, 26000));
  assert.ok(recording.chunks.length <= 110);
  assert.equal(new Recording().wav(0, 1000), null);
});
