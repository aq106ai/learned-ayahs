// The Android app's way in to Recite & review's engine (recite/ReciteEngineHost.kt). It passes
// messages between one port, handed over by the app, and the web app's own worker, and adds what
// the web app's judge says to do next, so that both apps decide alike.
//
// In:  JSON as reciteWorker.js takes it, except audio: an ArrayBuffer of 16-bit samples at 16 kHz,
//      for the turn last started. `start` may carry `underWay` (see whatNow).
// Out: JSON as reciteWorker.js sends it. `update` has `now` and `look` (the word to show next) added, and it and `done` have `around`:
//      for each wrong or doubtful word, the frames of what was said there ([first, last], or null).

import { WordResult, nextToShow, saidAround, whatNow } from './core/reciteJudge.js';

const RATE = 16000;

let port = null;
let turn = { id: 0, underWay: false };
const worker = new Worker('./services/reciteWorker.js', { type: 'module' });
const send = (data) => port?.postMessage(JSON.stringify(data));

/** Where to find the student's own voice at the words that went wrong. */
const around = (judged) => judged.words.map((w, i) => (w?.result === WordResult.MISTAKE || w?.result === WordResult.NOT_SURE ? saidAround(judged, i) : null));

worker.addEventListener('message', ({ data }) => {
  if (data.judged) data.around = around(data.judged);
  if (data.type === 'update' && data.id === turn.id) {
    data.now = whatNow(data.judged, { ...data, underWay: turn.underWay });
    data.look = nextToShow(data.judged);
  }
  send(data);
});
worker.addEventListener('error', (e) => {
  e.preventDefault();
  send({ type: 'failed', code: 'engine', message: e.message ?? 'worker' });
});

function receive({ data }) {
  if (data instanceof ArrayBuffer) {
    const pcm = new Int16Array(data);
    const samples = new Float32Array(pcm.length);
    for (let i = 0; i < pcm.length; i++) samples[i] = pcm[i] / 32768;
    worker.postMessage({ type: 'audio', id: turn.id, samples, rate: RATE }, [samples.buffer]);
    return;
  }
  const message = JSON.parse(data);
  if (message.type === 'start') turn = { id: message.id, underWay: Boolean(message.underWay) };
  worker.postMessage(message);
}

// Only the first port counts, and only the app can post one: nothing else is ever loaded here.
addEventListener('message', (e) => {
  if (port || !e.ports[0]) return;
  [port] = e.ports;
  port.onmessage = receive;
  send({ type: 'open' });
});
