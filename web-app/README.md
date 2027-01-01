# Learned Ayahs: web app

The web version of Learned Ayahs: mark the ayahs you have memorised, then revise them by
listening, repeating, following word by word and reciting back. It has the Android app's
features, adds accounts so a family, class or masjid can share one server, and reads and writes
the Android app's backup files.

- **No build step and no dependencies.** The server is one Python file (standard library only).
  The app is plain HTML, CSS and JavaScript modules.
- **Two ways to run it.** Use `server.py` for accounts, sync between devices, user management
  and an audio cache. Or export a static copy for any web host, where each browser keeps its own
  list.
- **Shared data.** It uses the same Uthmani text, word-by-word translation and per-reciter word
  timings as the Android app, read straight from `android-app-quran-player/app/src/main/assets/`.

---

## Quick start

Requirements: **Python 3.9+** and a modern browser (Chrome, Edge, Firefox or Safari).

```bash
cd learned-ayahs/web-app
python3 server.py
```

Open <http://localhost:8080> and **create the first account. It becomes the administrator.**
You can also use the app without signing in. Your list is then kept in that browser.

To use it from your phone or other computers on the same network:

```bash
python3 server.py --host 0.0.0.0        # then open http://<this computer's IP>:8080
```

> Microphone access (Recite & review) and offline mode need a **secure context**: either
> `http://localhost` or HTTPS. For other devices, put the server behind HTTPS (see
> [Deploying](#deploying)).

---

## Features

The table compares the web app with the Android app.

| | Android | Web |
|---|---|---|
| Mark ayahs per surah, whole surahs | ✓ | ✓ |
| Pin an ayah from the player, name the pin, move it to another ayah | ✓ | ✓ |
| Type the ayahs you know (`2:255, 36:1-83, Al-Mulk, 78-114`) + AI prompt | ✓ | ✓ |
| Export / import the learned list | ✓ | ✓ (**same file format, both ways**) |
| Import a Qur'an-app library export (`quran_library*.json`) | | ✓ |
| Revise learned ayahs · Full surah · Word by word | ✓ | ✓ |
| Repeat off / surah / ayah (word), pause before repeat (0/3/5/10 s) | ✓ | ✓ |
| A'udhu + Bismillah once as listening opens, then Bismillah before each surah (not 1 or 9, never word by word) | ✓ | ✓ |
| Fourteen reciters, validated per-word highlighting (never estimated) | ✓ | ✓ |
| Translations (124), word meanings in 5 languages, tafsir, mushaf style | ✓ | ✓ |
| App in English, Urdu, Arabic (both right to left) or Indonesian | ✓ | ✓ |
| Word-by-word reader and overlay, word clips or cut from the ayah | ✓ | ✓ |
| Surah list with Learned, All surahs and Pinned tabs | ✓ | ✓ |
| Swipe / tap to navigate, auto-scroll or fit long ayahs | ✓ | ✓ |
| Lock screen, headset and car controls | ✓ (MediaSession) | ✓ (Media Session API) |
| Keep the screen on while revising | ✓ | ✓ (Wake Lock) |
| Offline: save learned ayahs and word clips | ✓ | ✓ (service worker) |
| [Recite & review](#recite--review): recite from memory, ayah after ayah, and see each word marked | ✓ | ✓ |
| Dark / light / system theme, first-run introduction | ✓ | ✓ |
| Mark the whole Qur'an, or juz by juz, in one tap | ✓ | ✓ |
| **Make a video** of an ayah, a passage or a surah (Shorts, post, square, YouTube shapes) | ✓ (MP4) | ✓ (MP4 in Chrome, Edge, Safari; WebM elsewhere) |
| Backgrounds behind the player, matched to each ayah: drawn scenes or nature photos | ✓ | ✓ |
| The whole ayah's translation (Saheeh International) under the Arabic | ✓ | ✓ |
| Share an ayah as a video or an image | ✓ | ✓ (Web Share, or download) |
| **Accounts, sync across devices, user management** | | ✓ (with `server.py`) |

### Recite & review

Press the microphone button in the player's header and recite the ayah on screen from memory. It is
covered, and each word is uncovered as it is heard.

- **It goes on with you.** After an ayah with no mistake it moves to the next by itself, still
  listening, whether or not you pause between them. If some words were not clear, it says so.
- **A wrong word is played to you**, once you have gone past it or paused, and it listens again from
  that word. If you correct yourself first, it says nothing. After playing the same word twice it
  stops and shows the marks, because it may be mishearing you.
- **If you are stuck for seven seconds**, the next word is played, and it listens on from there. After
  the second time for the same word it stops. To see it sooner, tap the covered
  words. It is kept under Mistakes to review.
- **Options**, beside Finish. **Words** are hidden, or dimmed: in sight until you recite them, with the
  translation you have chosen. **Repeat** keeps you on the ayah, or goes round its surah, until you stop or
  until there are no mistakes (a word you looked at or were given counts as one, a word that was not clear does
  not). After three tries there is a button to go on. It does not listen while they are open.
- **When you press Finish**, each word is marked **correct**, **mistake**, **not reached** or **not sure**.
  It also stops at the end of your list, or when nothing is heard for a while.
- **Mistakes to review**, in the results and the player's menu, lists the words that were wrong or
  forgotten. You can hear each one, hear yourself (until you leave the player), recite the ayah again,
  and take it off the list. The list stays in this browser.

Settings can hide the button. About the listening itself:

- **It runs on the device.** Audio is processed in the browser by
  [Tilawa](https://github.com/yazinsai/tilawa), a small model trained on Qur'an recitation. Nothing is
  uploaded or saved: the last two minutes stay in memory until you leave the player.
- **It is a practice aid and it misses mistakes.** Sometimes the model reports the expected word
  although another was said, and nothing can recover that. It does not mark words you add, and it does
  not judge tajweed. It does not replace reciting to a teacher.
- **The first use downloads the model**, after asking: 25 MB on phones and tablets, 68 MB on computers,
  plus the engine from this site. The browser keeps it; Settings can remove it.
- **It is not offered for four ayahs** (2:181, 8:6, 13:37 and 37:130), where the engine's reference and
  this app divide the ayah into words differently.
- **It needs a secure context** for the microphone; see
  [Trying the microphone from a phone](#trying-the-microphone-from-a-phone).

**The models come from your own site.** The first time one is asked for, `server.py` fetches it from this
repository's `recite-models-v3` release (or Tilawa's), checks it and keeps it in `data/recite-models/`; `--export-static` puts both (93 MB) in the
export. Tilawa's own site drops a model when it has a newer one, so do not point the app there.

To serve them from a storage bucket or CDN instead, such as Amazon S3, copy the two files listed in
`static/js/core/reciteEngine.js` to it, keeping their paths, and start the server or the export with
`--recite-models https://your.host/path/`. It must send `Access-Control-Allow-Origin` for the app's origin.
Browsers check the files against the pinned SHA-256 wherever they come from.

### Accounts and user management

- **The first account is the administrator.** Administrators open **Users** to:
  - create accounts;
  - promote or demote administrators;
  - disable or re-enable accounts (a disabled account is signed out everywhere);
  - reset passwords (which also signs that user out everywhere);
  - delete accounts;
  - open or close self-registration.
- **Every user's learned ayahs, pins, settings and last position** are saved to their
  account and follow them between devices. A local copy keeps the app working offline. Changes
  made offline are saved when the server is reachable again.
- **Signing in on a browser you used as a guest** offers to add that browser's ayahs to your
  account. A brand-new account simply starts from them.
- **Users manage their own account:** display name, password (changing it signs out their other
  devices), sign out and account deletion.

### Moving your list between the Android app and the web

Both apps read and write the same small JSON file:

```json
{ "format": "learned-ayahs", "version": 1, "exportedAt": "2026-07-17T06:00:00Z",
  "count": 1842, "ayahs": ["1", "2:255", "36:1-83"] }
```

- **Android to web:** in the Android app open **Settings → Export**. Then in the web app open
  **Settings → Import** (or **Mark → Mark many ayahs at once → Import**) and choose the file.
- **Web to Android:** in the web app open **Settings → Export**. In the Android app open **Settings → Import**.

Importing only **adds** ayahs and never removes any. The file has your
pins too, and importing it again adds none twice.

---

## Running options

| Flag | Environment | Default | |
|---|---|---|---|
| `--host` | `LA_HOST` | `127.0.0.1` | interface to bind; `0.0.0.0` for your network |
| `--port` | `LA_PORT` | `8080` | |
| `--db` | `LA_DB` | `data/learned_ayahs.db` | SQLite database (accounts and their data) |
| `--audio-cache` | `LA_AUDIO_CACHE` | `data/audio-cache` | downloaded recitations |
| `--assets` | `LA_ASSETS` | the Android app's `assets/` | Qur'an text, translations, timings |
| `--registration open\|closed` | `LA_REGISTRATION` | `open` | initial sign-up policy; changeable in the app |
| `--no-fetch-audio` | | | serve only audio already in the cache |
| `--secure-cookies` | | | mark the session cookie `Secure` (behind HTTPS) |
| `--recite-models URL` | `LA_RECITE_MODELS` | this server | where browsers fetch Recite & review's models; also applies to `--export-static` |
| `--recite-model-files DIR` | `LA_RECITE_MODEL_FILES` | `data/recite-models` | where the server keeps its copy of them |
| `--quiet` | | | don't log requests |
| `--export-static DIR` | | | write a static copy of the app to `DIR` and exit |

**Audio.** With `server.py`, audio is fetched once from everyayah.com and Quran.com and then
served from the server's cache to every user, with range requests so seeking works. If the server
has no internet access, each browser falls back to the original source. You can also turn on
**Settings → Stream directly**.

### Static hosting (no accounts)

```bash
python3 server.py --export-static ../site    # app + Qur'an data + font, ready to upload
```

Upload the folder to GitHub Pages, Netlify or any web server. This repo publishes it to
<https://aq106ai.github.io/learned-ayahs/> with the **Web app on GitHub Pages** workflow
(`.github/workflows/pages.yml`) on every push to `main` that touches the app; it needs
**Settings → Pages → Source: GitHub Actions** once. The app detects that there is no
server behind it. It then hides accounts, keeps each browser's list locally, and streams audio
straight from its sources. **Export** and **Import** still move lists between devices.

The app itself now lives at <https://learnedayahs.com/>. The GitHub Pages copy stays up, because shared
videos and images carry its address, and offers to take the visitor's list to the new one (`views/move.js`).

Everything else works there too, video making included: the backgrounds' photos are part of the
export (`backgrounds/nature/`), and everyayah.com and Quran.com's word clips let any site fetch
their audio (they send `Access-Control-Allow-Origin: *`), which the video's soundtrack needs.

### Links to a surah or an ayah

`/12` opens Surah Yusuf and `/67/12` opens ayah 12 of Al-Mulk. `server.py` answers such an address with a
redirect to `/#/67/12`. A static host has to do the same, as a redirect (302) and not by serving
`index.html` there: the app finds its files next to the page. In a CloudFront function, on viewer request:

```js
function handler(event) {
  var link = /^\/([0-9]+(\/[0-9]+)?)\/?$/.exec(event.request.uri);
  if (!link) return event.request;
  return { statusCode: 302, statusDescription: 'Found', headers: { location: { value: '/#/' + link[1] } } };
}
```

Without it the links work only in a browser that has opened the app before, whose service worker does it.

### Deploying

`server.py` uses Python's threaded HTTP server, which suits a family, a class or a masjid.

- **Put it behind a reverse proxy that terminates HTTPS**, such as Caddy or nginx, and run it
  with `--secure-cookies`. For example, with Caddy:

  ```
  quran.example.org {
      reverse_proxy 127.0.0.1:8080
  }
  ```

- **Back up `data/learned_ayahs.db`**: it holds every account. `data/audio-cache/` can be
  re-downloaded at any time.
- **Close registration** once everyone has an account: **Users → Open registration**, or start
  with `--registration closed`.

### Trying the microphone from a phone

Browsers give a page the microphone only over HTTPS or on `localhost`, so opening
`http://<this computer's IP>:8080` on a phone cannot work. Either:

- **Use a tunnel** to a server on your computer. With
  [cloudflared](https://developers.cloudflare.com/cloudflare-one/connections/connect-networks/do-more-with-tunnels/trycloudflare/)
  installed, run `python3 server.py` and, in another terminal:

  ```bash
  cloudflared tunnel --url http://localhost:8080
  ```

  Open the `https://….trycloudflare.com` address it prints. **Anyone with that address can reach your
  server until you stop the tunnel**, so close registration first or use a throwaway database
  (`--db /tmp/try.db`).
- **On Android, use a USB cable** and nothing is exposed: turn on USB debugging, open
  `chrome://inspect/#devices` in Chrome on the computer, add the port forward `8080` →
  `localhost:8080`, and open `http://localhost:8080` on the phone.
- **Put it behind HTTPS** as above, or publish the static export to any HTTPS host.

### Security notes

- **Passwords:** PBKDF2-SHA256, 200,000 iterations, random salt.
- **Sessions:** random tokens, stored only as SHA-256 hashes, in an `HttpOnly`, `SameSite=Lax`
  cookie. Sessions expire after 30 days.
- **Requests that change data** must carry a custom header, which blocks cross-site form posts.
- **Sign-in throttling:** sign-ins are throttled per user and per IP address.
- **Response headers:** a strict Content-Security-Policy, `X-Content-Type-Options`,
  `Referrer-Policy` and frame denial. Scripts come from this origin only. `'wasm-unsafe-eval'` lets
  Recite & review compile its WebAssembly; `'unsafe-eval'` is not allowed. `connect-src` names the
  one model host.
- **Audio proxy:** it fetches only known reciter folders and file names. Responses are checked
  to be audio, then written atomically.

---

## API

All endpoints are JSON under `/api/`. Requests that change data need the header
`X-Requested-With: learned-ayahs`.

| Method & path | |
|---|---|
| `GET /api/health` | server version, whether registration is open |
| `GET /api/auth/me` | the signed-in user, or `null` |
| `POST /api/auth/register` · `POST /api/auth/login` · `POST /api/auth/logout` | `{username, password[, displayName]}` |
| `PATCH /api/account` | `{displayName}` |
| `POST /api/account/password` | `{currentPassword, newPassword}` |
| `DELETE /api/account` | `{password}` |
| `GET /api/data` · `PUT /api/data` | `{learned, bookmarks, pins, settings, progress}`; `PUT` takes any subset but `pins`, or `changes`: `{learned: {add, remove}, pins: {set: {id: {ayah, name, made}}, remove: [id]}, settings: {…}}`, applied to what is there now, and answers with the result. `bookmarks` are the ayahs of the pins, for pages from before them |
| `GET /api/admin/users` · `POST /api/admin/users` | list / create `{username, password, role}` |
| `PATCH /api/admin/users/{id}` · `DELETE /api/admin/users/{id}` | `{role, disabled, displayName, password}` |
| `GET /api/admin/settings` · `PATCH /api/admin/settings` | `{registrationOpen}` |

Ayahs are global ids, 1 to 6236 across the whole Qur'an.

---

## Development

```
web-app/
├── server.py                 HTTP server, accounts API, audio cache (stdlib only)
├── tools/
│   ├── sync_video_themes.py  writes static/js/video/themes.js from VideoThemes.kt
│   └── recite-engine/        builds static/js/lib/recite/, and measures it on real recitation
├── static/
│   ├── index.html            app shell
│   ├── sw.js                 service worker (offline shell, data and saved audio)
│   ├── css/app.css           design system: dark/light tokens, layout, components
│   └── js/
│       ├── main.js           boot, router, navigation, mini player, theme
│       ├── core/             pure logic ported from the Android app (unit tested)
│       │   ├── quran.js          surahs, ids, queue building, playback/repeat modes
│       │   ├── reciters.js       reciters and audio URLs
│       │   ├── ayahRef.js        "2:255, 36:1-83, Al-Mulk" ⇄ ids
│       │   ├── learnedExport.js  export/import formats (Android-compatible)
│       │   ├── wordSync.js       word highlighting from validated timings
│       │   ├── reciteJudge.js    Recite & review: compares what was heard with the ayah
│       │   ├── androidApp.js     links to the Android app, and when to offer it
│       │   ├── move.js           the new address, and the link that carries a list there
│       │   └── reciteEngine.js   its pinned engine and models (generated)
│       ├── player/           playback engine (PlaybackService port), word clips
│       ├── services/         API client, Qur'an data loader, offline; recite* (microphone,
│       │                     and the worker that runs the engine)
│       ├── state/store.js    the user's data: local-first, synced to the account
│       ├── video/            "Make a video" and player backgrounds, ported from the Android
│       │   │                 app's video/ package
│       │   ├── themes.js         the drawn themes (generated: tools/sync_video_themes.py)
│       │   ├── scenes.js         paints the backgrounds on a canvas
│       │   ├── plan.js           timeline, background plan, live background (unit tested)
│       │   ├── layout.js         right-to-left text layout and paging (unit tested)
│       │   ├── renderer.js       draws one frame: background, card, text, highlight
│       │   ├── exporter.js       decode, mix, encode with WebCodecs, mux (MP4 or WebM)
│       │   └── data.js           translation, ayah→theme map, nature photos
│       ├── lib/              dom helpers; mp4-muxer and webm-muxer (MIT, vendored);
│       │                     recite/ (Tilawa and ONNX Runtime, prebuilt, loaded on use)
│       └── views/            player (+ playerBackground), surahs, surah, add, settings,
│                             recite, video, account, admin, about, getApp, move,
│                             topCard
└── tests/
    ├── unit/                 node:test, for core/ (no browser)
    ├── test_server.py        unittest, for server.py (real server, temp database)
    └── e2e/                  Playwright, the whole app in Chromium against server.py
```

```bash
npm test                 # core logic (node 18+)
npm run test:server      # server
npm install && npx playwright install chromium
npm run test:e2e         # browser tests: guest, player, accounts/admin, recite, static build, video
python3 tools/sync_video_themes.py --check   # themes.js matches the Android app's themes
```

The browser tests need no network. They start `server.py` with a temporary database and an
audio cache of short generated clips, and Recite & review is driven through a stub in its engine's
place (`tests/e2e/stubs/tilawa.js`). Set `PW_CHROMIUM=/path/to/chrome` to use an already-installed Chromium.

The playback rules and timings policy are ports of the Android app's. Their
reasoning is in [`android-app-quran-player/CLAUDE.md`](../android-app-quran-player/CLAUDE.md).
When you change one, keep the two apps in step.
