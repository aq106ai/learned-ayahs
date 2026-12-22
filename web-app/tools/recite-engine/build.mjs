#!/usr/bin/env node
// Regenerates the committed engine files for Recite & review (beta):
//
//   cd web-app/tools/recite-engine
//   npm ci --ignore-scripts      # exactly the versions and hashes in package-lock.json
//   node build.mjs               # writes ../../static/js/lib/recite/ and static/js/core/reciteEngine.js
//   node build.mjs --check       # fails if the committed files differ (CI runs this)
//
// The app has no build step, so the browser gets prebuilt files from our own origin:
//   tilawa.js                    @tilawa/core/web and onnxruntime-web's WASM-only JavaScript
//   ort-wasm-simd-threaded.wasm  ONNX Runtime, copied unchanged
//   ref-v3.json                  Tilawa's reference (expected sounds per word), copied unchanged
//   LICENSES.txt, versions.json  what these are, their licences and SHA-256
// The model itself (25 or 68 MB) is never committed: reciteEngine.js records its path, size and
// checksum, and the browser fetches it from the model host after the student agrees.

import { createHash } from 'node:crypto';
import { existsSync, mkdirSync, readFileSync, readdirSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { build } from 'esbuild';

const HERE = dirname(fileURLToPath(import.meta.url));
const OUT = join(HERE, '..', '..', 'static', 'js', 'lib', 'recite');
const CORE = join(HERE, '..', '..', 'static', 'js', 'core', 'reciteEngine.js');
const APP_TEXT = join(HERE, '..', '..', '..', 'android-app-quran-player', 'app', 'src', 'main', 'assets', 'quran_text.json');
const pkg = (name) => join(HERE, 'node_modules', name);
const read = (...p) => readFileSync(join(...p));
const json = (...p) => JSON.parse(read(...p).toString('utf8'));
const sha256 = (b) => createHash('sha256').update(b).digest('hex');

const tilawa = json(pkg('@tilawa/core'), 'package.json').version;
const ort = json(pkg('onnxruntime-web'), 'package.json').version;

const bundled = await build({
  entryPoints: [join(HERE, 'entry.mjs')],
  bundle: true,
  write: false,
  format: 'esm',
  platform: 'browser',
  target: 'es2022',
  minify: true,
  charset: 'utf8',
  legalComments: 'inline',
  alias: { 'onnxruntime-web/all': 'onnxruntime-web/wasm' },
  banner: { js: `/* @tilawa/core ${tilawa} (MIT) and onnxruntime-web ${ort} (MIT), built by web-app/tools/recite-engine/build.mjs. Do not edit. See LICENSES.txt. */` },
});

const files = new Map();
files.set('tilawa.js', Buffer.from(bundled.outputFiles[0].contents));
files.set('ort-wasm-simd-threaded.wasm', read(pkg('onnxruntime-web'), 'dist', 'ort-wasm-simd-threaded.wasm'));
files.set('ref-v3.json', read(pkg('@tilawa/core'), 'assets', 'ref-v3.json'));
// ONNX Runtime's npm package carries no licence file; this is the MIT text of its repository.
const ORT_LICENSE = `MIT License

Copyright (c) Microsoft Corporation

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
`;
files.set('LICENSES.txt', Buffer.from([
  `tilawa.js contains @tilawa/core ${tilawa} (https://github.com/yazinsai/tilawa) and onnxruntime-web ${ort}`,
  `(https://github.com/microsoft/onnxruntime). ort-wasm-simd-threaded.wasm is from onnxruntime-web ${ort}.`,
  `ref-v3.json is from @tilawa/core ${tilawa}; it is derived from the Tanzil Uthmani text (https://tanzil.net).`,
  '', '==== @tilawa/core: LICENSE ====', '', read(pkg('@tilawa/core'), 'LICENSE').toString('utf8').trim(),
  '', '==== @tilawa/core: NOTICE.md ====', '', read(pkg('@tilawa/core'), 'NOTICE.md').toString('utf8').trim(),
  '', '==== onnxruntime-web: LICENSE ====', '', ORT_LICENSE.trim(), '',
].join('\n')));

// Ayahs whose words the reference divides differently from this app's text. Recitation is not
// offered there: matching them up would be a guess about which word was wrong.
const text = JSON.parse(readFileSync(APP_TEXT, 'utf8'));
const unavailable = JSON.parse(files.get('ref-v3.json').toString('utf8')).ayahs
  .filter((a) => {
    const words = text[`${a.s}:${a.a}`].words.filter((w) => w.char_type !== 'end').length;
    return words !== a.w.length || words !== a.p.split('|').length;
  })
  .map((a) => `${a.s}:${a.a}`);

const registry = json(pkg('@tilawa/core'), 'dist', 'models-v3.json');
const models = Object.fromEntries(registry.tiers.map((t) => [t.tier, {
  id: t.id,
  version: t.version,
  path: `${t.base}${t.manifest.file}`,
  cacheKey: `${t.id}@${t.version}/${t.manifest.file}`,
  bytes: t.bytes,
  sha256: t.sha256,
}]));
const engineBytes = ['tilawa.js', 'ort-wasm-simd-threaded.wasm', 'ref-v3.json'].reduce((n, f) => n + files.get(f).length, 0);
files.set('versions.json', Buffer.from(`${JSON.stringify({
  '@tilawa/core': tilawa,
  'onnxruntime-web': ort,
  files: Object.fromEntries([...files].map(([name, b]) => [name, { bytes: b.length, sha256: sha256(b) }])),
}, null, 2)}\n`));

const core = Buffer.from(`// Generated by web-app/tools/recite-engine/build.mjs. Do not edit.
// The versions Recite & review (beta) is pinned to, and what it downloads.

export const ENGINE_VERSION = '${tilawa}+ort${ort}';

/** Cache Storage name for the downloaded model. sw.js keeps it across updates. */
export const MODEL_CACHE = 'la-recite-v1';

/** Bytes of the engine files served from this app's own origin. */
export const ENGINE_BYTES = ${engineBytes};

/** The listening models, by tier; \`path\` is relative to the model host (index.html's recite-models). */
export const MODELS = Object.freeze(${JSON.stringify(models, null, 2)});

/** Ayahs the reference splits into words differently from this app: recitation is not offered. */
export const UNAVAILABLE = Object.freeze(${JSON.stringify(unavailable)});
`);

const check = process.argv.includes('--check');
const targets = [...[...files].map(([name, b]) => [join(OUT, name), b]), [CORE, core]];
const stale = targets.filter(([path, b]) => !existsSync(path) || !readFileSync(path).equals(b)).map(([p]) => p);
if (existsSync(OUT)) stale.push(...readdirSync(OUT).filter((f) => !files.has(f)).map((f) => join(OUT, f)));
if (check) {
  for (const p of stale) console.error(`differs from the pinned packages: ${p}`);
  process.exit(stale.length ? 1 : 0);
}
mkdirSync(OUT, { recursive: true });
for (const [path, b] of targets) writeFileSync(path, b);
for (const [path, b] of targets) console.log(`${String(b.length).padStart(9)}  ${path}`);
