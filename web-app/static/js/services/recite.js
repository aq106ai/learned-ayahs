// Recite & review, the page's side: can this browser do it, is the model here, the worker
// that runs it, and the microphone. views/recite.js is the only user. Nothing in this file runs,
// and nothing is fetched, until the student presses the microphone and presses the microphone.

import { ENGINE_BYTES, MODELS, MODEL_CACHE, UNAVAILABLE } from '../core/reciteEngine.js';

/** Where the model comes from: index.html's <meta name="recite-models">, set by server.py. */
export function modelBase() {
  const base = document.querySelector('meta[name="recite-models"]')?.content || 'https://tilawa.dev/v3/';
  return new URL(base, document.baseURI).href;
}

/** Recitation is not offered where the engine's reference divides the ayah differently. */
export const offersAyah = (surah, ayah) => !UNAVAILABLE.includes(`${surah}:${ayah}`);

/**
 * The larger model on computers, the smaller on phones, tablets and low-memory devices (the
 * engine's own rule, made here because the download's size is shown before the engine loads).
 */
export function modelTier(nav = navigator) {
  if (typeof nav.deviceMemory === 'number' && nav.deviceMemory < 4) return 'lite';
  const ua = nav.userAgent ?? '';
  const apple = /iPhone|iPad|iPod/.test(ua) || (/Macintosh/.test(ua) && (nav.maxTouchPoints ?? 0) > 1);
  return apple || (nav.userAgentData?.mobile ?? /Android|Mobile/i.test(ua)) ? 'lite' : 'full';
}

/** Everything the first use downloads: the model, and the engine files from this site. */
export const downloadMegabytes = (tier) => Math.round((MODELS[tier].bytes + ENGINE_BYTES) / 1e6);

/** 'insecure' | 'unsupported' | 'missing' | 'denied', or null when it is worth asking. */
export async function microphoneProblem() {
  if (globalThis.isSecureContext === false) return 'insecure';
  if (!('Worker' in globalThis) || !('WebAssembly' in globalThis) || !('AudioWorkletNode' in globalThis) || !('caches' in globalThis)) return 'unsupported';
  if (!navigator.mediaDevices?.getUserMedia) return 'unsupported';
  try {
    if ((await navigator.permissions.query({ name: 'microphone' })).state === 'denied') return 'denied';
  } catch {
    // Not every browser answers for the microphone; asking for it will tell.
  }
  try {
    const devices = await navigator.mediaDevices.enumerateDevices();
    if (devices.length && !devices.some((d) => d.kind === 'audioinput')) return 'missing';
  } catch {
    // Likewise.
  }
  return null;
}

/** The engine keeps a model under this address in its cache (cacheStorage in lib/recite). */
const cacheUrl = (tier) => `https://tilawa.models/${MODELS[tier].cacheKey}`;

export async function modelIsCached(tier) {
  try {
    if (!(await caches.has(MODEL_CACHE))) return false;
    return Boolean(await (await caches.open(MODEL_CACHE)).match(cacheUrl(tier)));
  } catch {
    return false;
  }
}

export async function removeModel() {
  return 'caches' in globalThis ? caches.delete(MODEL_CACHE) : false;
}

const MIC_WORKLET = new URL('./reciteMic.js', import.meta.url);

// -- engine -----------------------------------------------------------------------------------

/**
 * The worker with the engine in it. `ready` resolves once it can listen and rejects with an Error
 * whose `code` is 'network', 'integrity', 'unsupported' or 'engine'; close() also cancels the download.
 */
export function openEngine({ tier, onProgress = () => {} }) {
  let worker;
  let turnId = 0;
  let handlers = null;
  let settle;
  const ready = new Promise((resolve, reject) => { settle = { resolve, reject }; });
  ready.catch(() => {});
  const failure = (code, message) => Object.assign(new Error(message ?? code), { code });
  try {
    worker = new Worker(new URL('./reciteWorker.js', import.meta.url), { type: 'module' });
  } catch (err) {
    settle.reject(failure('unsupported', err.message));
    return { ready, close() {}, begin() {} };
  }
  worker.addEventListener('message', ({ data }) => {
    if (data.type === 'progress') onProgress(data.loaded, data.total);
    else if (data.type === 'ready') settle.resolve();
    else if (data.type === 'failed') settle.reject(failure(data.code, data.message));
    else if (data.id === turnId) handlers?.[data.type]?.(data);
  });
  // The worker's own script, or the engine it imports, could not be loaded or crashed.
  worker.addEventListener('error', (e) => {
    e.preventDefault();
    settle.reject(failure(navigator.onLine === false ? 'network' : 'engine', e.message));
    handlers?.error?.({ message: e.message });
  });
  // With the engine rather than at the first recitation, so that the service worker has it by the
  // time the student is offline.
  fetch(MIC_WORKLET).catch(() => {});
  worker.postMessage({ type: 'load', tier, base: modelBase() });
  return {
    ready,
    /**
     * One recitation of one ayah. on: {update, done, error}. `after` (a frame, from the turn
     * before) carries on listening from there instead of starting afresh.
     */
    begin({ surah, ayah, from = 0, after = null }, on) {
      const id = ++turnId;
      handlers = on;
      worker.postMessage({ type: 'start', id, surah, ayah, from, after });
      return {
        push: (samples, rate) => worker.postMessage({ type: 'audio', id, samples, rate }, [samples.buffer]),
        stop: () => worker.postMessage({ type: 'stop', id }),
        drop: () => { if (id === turnId) handlers = null; worker.postMessage({ type: 'drop', id }); },
      };
    },
    close() {
      handlers = null;
      worker.terminate();
      settle.reject(failure('closed'));
    },
  };
}

// -- microphone -------------------------------------------------------------------------------

/** No samples for two of these: the system has taken the sound away (a call, another app). */
const WATCH_MS = 2500;

/** Call inside the tap: iOS only starts an audio context created during one. */
export function prepareAudio() {
  const context = new AudioContext();
  context.resume().catch(() => {});
  return context;
}

const MIC_ERRORS = { NotAllowedError: 'denied', SecurityError: 'denied', NotFoundError: 'missing', OverconstrainedError: 'missing' };

/**
 * Opens the microphone into `onSamples(samples, rate)`. While `muted()` is true (the app itself is
 * playing something) nothing is passed on. Rejects with an Error whose `code` is 'denied',
 * 'missing' or 'busy'. release() is safe to call more than once.
 */
export async function openMicrophone(context, { onSamples, onLevel = () => {}, onLost = () => {}, muted = () => false }) {
  let stream;
  try {
    // The browser's clean-up filters are for calls; they distort recitation.
    stream = await navigator.mediaDevices.getUserMedia({
      audio: { channelCount: 1, echoCancellation: false, noiseSuppression: false, autoGainControl: false },
    });
  } catch (err) {
    context.close().catch(() => {});
    throw Object.assign(new Error(err.message), { code: MIC_ERRORS[err.name] ?? 'busy' });
  }
  let released = false;
  let watch = 0;
  const release = () => {
    if (released) return;
    released = true;
    clearInterval(watch);
    stream.getTracks().forEach((t) => t.stop());
    context.close().catch(() => {});
  };
  try {
    await context.audioWorklet.addModule(MIC_WORKLET);
    // It may never answer; the watch below then finds that nothing arrives.
    if (context.state === 'suspended') await Promise.race([context.resume(), new Promise((r) => { setTimeout(r, WATCH_MS); })]);
    const source = context.createMediaStreamSource(stream);
    const tap = new AudioWorkletNode(context, 'recite-mic');
    let quietUntil = 0;
    let missed = 0;
    // The silence limits run on the audio's own clock, which stops with the audio.
    watch = setInterval(() => { if (++missed > 2) onLost(); }, WATCH_MS);
    tap.port.onmessage = ({ data }) => {
      if (released) return;
      missed = 0;
      if (muted()) quietUntil = context.currentTime + 0.3; // and the room's echo of it
      if (context.currentTime < quietUntil) { onLevel(0, true); return; }
      let sum = 0;
      for (const x of data) sum += x * x;
      onLevel(Math.sqrt(sum / data.length), false);
      onSamples(data, context.sampleRate);
    };
    // Some browsers only run a worklet that leads to the output; a silent gain leads there.
    const silent = context.createGain();
    silent.gain.value = 0;
    source.connect(tap).connect(silent).connect(context.destination);
    stream.getTracks().forEach((t) => t.addEventListener('ended', () => { if (!released) onLost(); }));
  } catch (err) {
    release();
    throw Object.assign(new Error(err.message), { code: 'busy' });
  }
  return { release };
}
