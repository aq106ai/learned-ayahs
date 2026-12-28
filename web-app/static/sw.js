// Service worker: keeps Learned Ayahs usable offline.
//   app shell    network first, cached copy when offline (so updates arrive promptly)
//   /data/       cache first, refreshed in the background (the Qur'an data rarely changes)
//   /audio/      only what "Save for offline" stored; Range requests answered from the cache. The same
//                for the sites the audio comes from (AUDIO_SITES), which the static site plays directly
//   /api/        always the network
// Translations and word meanings downloaded from Quran.com live in la-content-v1, written by
// services/content.js itself (they are cross-origin, which this worker leaves alone but for audio). So does the
// listening model of Recite & review, in la-recite-v1, written by the engine.
//   /js/lib/recite/  that feature's engine files: cached when first used, then served from the
//                    cache until the service worker's ENGINE changes with a new version

const SHELL_CACHE = 'la-shell-v1';
const DATA_CACHE = 'la-data-v1';
const AUDIO_CACHE = 'la-audio-v1';
const CONTENT_CACHE = 'la-content-v1';
// Where the recitations and word clips are when no server of ours passes them on: the hosts of
// core/reciters.js REMOTE, which tests/unit/sw.test.js holds this to.
const AUDIO_SITES = ['https://everyayah.com', 'https://audio.qurancdn.com'];
// The student agreed to download this (25 to 68 MB): it must outlive every update of this worker.
const RECITE_CACHE = 'la-recite-v1';
// Named for its contents, so a new engine is a new cache and activate drops the old one.
// tests/unit/sw.test.js holds it to core/reciteEngine.js.
const ENGINE = '2.5.1+ort1.30.0';
const ENGINE_CACHE = `la-recite-engine-${ENGINE}`;

const SHELL = [
  './',
  'index.html',
  'css/app.css',
  'js/themeFirst.js',
  'manifest.webmanifest',
  'icons/icon.svg',
  'icons/logo.svg',
  'fonts/scheherazade_new.ttf',
  'fonts/amiri_quran.ttf',
  'fonts/kfgqpc_hafs.ttf',
];

self.addEventListener('install', (event) => {
  event.waitUntil(
    caches
      .open(SHELL_CACHE)
      .then((cache) => cache.addAll(SHELL).catch(() => {}))
      .then(() => self.skipWaiting()),
  );
});

self.addEventListener('activate', (event) => {
  const keep = new Set([SHELL_CACHE, DATA_CACHE, AUDIO_CACHE, CONTENT_CACHE, RECITE_CACHE, ENGINE_CACHE]);
  event.waitUntil(
    caches
      .keys()
      .then((keys) => Promise.all(keys.filter((k) => !keep.has(k)).map((k) => caches.delete(k))))
      .then(() => self.clients.claim()),
  );
});

async function rangeResponse(request, cached) {
  const range = request.headers.get('Range');
  if (!range) return cached;
  const blob = await cached.blob();
  const m = /bytes=(\d*)-(\d*)/.exec(range);
  const size = blob.size;
  let start = m && m[1] ? Number(m[1]) : 0;
  let end = m && m[2] ? Number(m[2]) : size - 1;
  if (m && !m[1] && m[2]) {
    start = Math.max(size - Number(m[2]), 0);
    end = size - 1;
  }
  end = Math.min(end, size - 1);
  if (start > end) return new Response(null, { status: 416, headers: { 'Content-Range': `bytes */${size}` } });
  return new Response(blob.slice(start, end + 1), {
    status: 206,
    headers: {
      'Content-Type': cached.headers.get('Content-Type') || 'audio/mpeg',
      'Content-Range': `bytes ${start}-${end}/${size}`,
      'Content-Length': String(end - start + 1),
      'Accept-Ranges': 'bytes',
    },
  });
}

/** What was saved for offline, else the network. */
async function savedAudio(request) {
  const cache = await caches.open(AUDIO_CACHE);
  const cached = await cache.match(request.url);
  return cached ? rangeResponse(request, cached) : fetch(request);
}

self.addEventListener('fetch', (event) => {
  const request = event.request;
  if (request.method !== 'GET') return;
  const url = new URL(request.url);
  if (AUDIO_SITES.includes(url.origin)) {
    event.respondWith(savedAudio(request));
    return;
  }
  if (url.origin !== self.location.origin) return;
  const path = url.pathname;

  if (path.includes('/api/')) return;
  // A link to a surah or an ayah, /67/12: the page finds its files next to it, so it opens as /#/67/12
  // (core/ayahLink.js). The server does the same; here it also works offline.
  if (request.mode === 'navigate') {
    const base = new URL('./', self.location.href).href;
    const link = /^(\d+(?:\/\d+)?)\/?$/.exec(`${url.origin}${path}`.slice(base.length));
    if (link) {
      event.respondWith(Response.redirect(`${base}#/${link[1]}`, 302));
      return;
    }
  }
  // The listening model is kept by the engine itself (la-recite-v1), after checking it. Not twice.
  if (path.includes('/recite-models/')) return;

  if (path.includes('/audio/')) {
    event.respondWith(savedAudio(request));
    return;
  }

  if (path.includes('/data/')) {
    event.respondWith(
      caches.open(DATA_CACHE).then(async (cache) => {
        const cached = await cache.match(request);
        const network = fetch(request)
          .then((res) => {
            if (res.ok) cache.put(request, res.clone());
            return res;
          })
          .catch(() => cached);
        return cached || network;
      }),
    );
    return;
  }

  if (path.includes('/js/lib/recite/')) {
    event.respondWith(
      caches.open(ENGINE_CACHE).then(async (cache) => {
        const cached = await cache.match(request.url);
        if (cached) return cached;
        const res = await fetch(request);
        if (res.ok) await cache.put(request.url, res.clone()).catch(() => {});
        return res;
      }),
    );
    return;
  }

  event.respondWith(
    fetch(request)
      .then((res) => {
        if (res.ok) {
          const copy = res.clone();
          caches.open(SHELL_CACHE).then((cache) => cache.put(request, copy));
        }
        return res;
      })
      .catch(async () => {
        const cached = await caches.match(request);
        if (cached) return cached;
        if (request.mode === 'navigate') return caches.match('index.html');
        return Response.error();
      }),
  );
});
