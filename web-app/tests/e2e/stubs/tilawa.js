// Stands in for static/js/lib/recite/tilawa.js in tests/e2e/recite.test.js: the same two exports,
// no model and no inference. What it "hears" is whatever the test page posts to the channel:
//   {say: ['b','i',…], pause: ms}   everything heard so far, then this much silence
//   {at: {surah, ayah, word}}       a position event
//   {crash: true}                   the next audio fails
// It posts back {samples} for the audio it was given, {session: 'start' | 'end' | 'dispose'} and
// {options} it was created with.

const channel = new BroadcastChannel('recite-stub');
const script = { heard: [], pause: 0, crash: false };
let session = null;

channel.onmessage = ({ data }) => {
  if (data.say) Object.assign(script, { heard: data.say, pause: data.pause ?? 0 });
  if (data.crash) script.crash = true;
  if (data.at) session?.listeners.forEach((fn) => fn({ type: 'position', state: 'locked', observed: [{ word: data.at }] }));
};

const url = (key) => `https://tilawa.models/${key}`;
export const cacheStorage = (name) => ({
  async get(key) { return (await (await caches.open(name)).match(url(key)))?.arrayBuffer(); },
  async put(key, bytes) { await (await caches.open(name)).put(url(key), new Response(bytes)); },
});

export async function createTilawa(options) {
  const id = `tilawa-v3-${options.tier}-c16-l256-int8`;
  const key = `${id}@1/model.onnx`;
  if (!(await options.storage.get(key))) {
    const res = await fetch(`${options.assetBase}models/${id}/1/model.onnx`);
    if (!res.ok) throw new Error(`${res.status} fetching the model`);
    const total = Number(res.headers.get('content-length')) || 100;
    let loaded = 0;
    const chunks = [];
    for await (const chunk of res.body) {
      chunks.push(chunk);
      loaded += chunk.length;
      options.onProgress({ stage: 'model', loaded, total });
    }
    await options.storage.put(key, await new Blob(chunks).arrayBuffer());
  }
  channel.postMessage({ options: { tier: options.tier, telemetry: options.telemetry, wordVerifier: options.wordVerifier, recordEvidence: options.recordEvidence } });
  return {
    startMemorization(range) {
      Object.assign(script, { heard: [], pause: 0, crash: false });
      const mine = { listeners: new Set() };
      session = mine;
      channel.postMessage({ session: 'start', range });
      const sounds = () => {
        let frame = 0;
        return script.heard.map((p) => {
          if (p === '|') return { p, start: frame, end: frame, conf: 0.99 };
          const start = frame;
          frame += 4;
          return { p, start, end: frame - 1, conf: 0.95 };
        });
      };
      return {
        subscribe(fn) { mine.listeners.add(fn); return () => mine.listeners.delete(fn); },
        async pushAudio(samples, rate) {
          if (script.crash) throw new Error('stub crash');
          channel.postMessage({ samples: samples.length, rate });
        },
        // As the engine does: a record that only grows, in pieces that do not change.
        evidence: () => sounds().map((x) => ({ phonemes: [x] })),
        now: () => script.heard.filter((p) => p !== '|').length * 160 + script.pause,
        async end() { channel.postMessage({ session: 'end' }); },
        dispose() { channel.postMessage({ session: 'dispose' }); },
      };
    },
  };
}
