// The player, against the same rules as the Android PlaybackService: intros, Next/Previous,
// repeat modes, Full surah crossing, word by word, and the mini player.

import { after, before, test } from 'node:test';
import assert from 'node:assert/strict';
import { ids, launchBrowser, openApp, startServer } from './harness.js';

let server;
let browser;

before(async () => {
  server = await startServer();
  browser = await launchBrowser();
});

after(async () => {
  await browser?.close();
  await server?.stop();
});

const state = (page) =>
  page.evaluate(() => {
    const e = window.__app.engine;
    return {
      ref: e.track ? `${e.track.surah}:${e.track.ayah}` : null,
      intro: e.intro,
      playing: e.playing,
      gap: e.gapPending,
      word: e.wordIndex,
      mode: e.mode,
      queue: e.queue.length,
      error: e.error,
    };
  });

/** Records every intro / ayah the engine starts, in order. */
const record = (page) =>
  page.evaluate(() => {
    const e = window.__app.engine;
    window.__heard = [];
    const note = () => {
      const label = e.intro ?? (e.track ? `${e.track.surah}:${e.track.ayah}` : null);
      if (e.playing && label && window.__heard.at(-1) !== label) window.__heard.push(label);
    };
    e.on('state', note);
    e.on('track', note);
  });

const heard = (page) => page.evaluate(() => window.__heard);

async function playerWith(refs, settings = {}) {
  const { page, context, errors } = await openApp(browser, server, { path: 'player', query: '?test', settings });
  await page.evaluate((l) => window.__app.store.setLearnedIds(l), await ids(page, refs));
  await page.evaluate(() => window.__app.engine.restore());
  return { page, context, errors };
}

test("revision opens with A'udhu and Bismillah, then says only Bismillah before the next surah, and stops at the end", async () => {
  const { page, context, errors } = await playerWith([[112, 1], [112, 2], [112, 3], [113, 1]]);
  await record(page);
  await page.click('[data-testid=play]');
  await page.waitForFunction(() => window.__heard.length >= 7 || (!window.__app.engine.playing && window.__heard.length > 2), null, { timeout: 20000 });
  await page.waitForFunction(() => !window.__app.engine.playing, null, { timeout: 10000 });
  assert.deepEqual(await heard(page), ['AUDHU', 'BISMILLAH', '112:1', '112:2', '112:3', 'BISMILLAH', '113:1']);
  assert.equal((await state(page)).ref, '113:1');
  assert.deepEqual(errors, []);
  await context.close();
});

test('Al-Fatihah gets no separate Bismillah; Next during an intro starts the ayah', async () => {
  const { page, context, errors } = await playerWith([[1, 1], [1, 2]]);
  await record(page);
  await page.click('[data-testid=play]');
  await page.waitForFunction(() => window.__app.engine.intro === 'AUDHU' && window.__app.engine.playing);
  await page.click('[data-testid=next]');
  await page.waitForFunction(() => !window.__app.engine.intro && window.__app.engine.playing);
  assert.equal((await state(page)).ref, '1:1');
  await page.waitForFunction(() => window.__heard.includes('1:2'), null, { timeout: 10000 });
  assert.deepEqual((await heard(page)).slice(0, 3), ['AUDHU', '1:1', '1:2']);
  assert.deepEqual(errors, []);
  await context.close();
});

test('a session opens once, on any ayah; Next into another surah then says Bismillah', async () => {
  const { page, context, errors } = await playerWith([[113, 5]]);
  await page.evaluate(() => window.__app.engine.setMode('FULL_SURAH'));
  await record(page);
  await page.click('[data-testid=play]');
  await page.waitForFunction(() => window.__heard.at(-1) === '113:5', null, { timeout: 10000 });
  await page.click('[data-testid=next]');
  await page.waitForFunction(() => window.__heard.at(-1) === '114:1', null, { timeout: 10000 });
  await page.click('[data-testid=play]');
  await page.evaluate(() => { window.__app.engine.audio.currentTime = 0; window.__app.engine.play(); });
  assert.deepEqual((await heard(page)).slice(0, 5), ['AUDHU', 'BISMILLAH', '113:5', 'BISMILLAH', '114:1']);
  assert.equal((await heard(page)).filter((x) => x === 'AUDHU').length, 1);
  // Never before 1:1, which is the Bismillah, nor At-Tawbah, which has none.
  assert.deepEqual(await page.evaluate(() => {
    const e = window.__app.engine;
    const before = (surah, ayah) => e.introFor({ surah, ayah }, true);
    return [before(1, 1), before(9, 1), before(2, 1), before(2, 5)];
  }), [null, null, 'BISMILLAH', null]);
  assert.deepEqual(errors, []);
  await context.close();
});

test("changing the list during A'udhu starts the opening again, and it is not said later", async () => {
  const { page, context, errors } = await playerWith([[113, 4], [113, 5]]);
  await page.evaluate(() => {
    const e = window.__app.engine;
    e.on('state', () => {
      if (e.intro !== 'AUDHU' || !e.playing || window.__changed) return;
      window.__changed = true;
      setTimeout(() => e.setMode('FULL_SURAH'));
    });
  });
  await record(page);
  await page.click('[data-testid=play]');
  await page.waitForFunction(() => window.__heard.at(-1) === '113:5', null, { timeout: 10000 });
  assert.deepEqual((await heard(page)).slice(-4), ['AUDHU', 'BISMILLAH', '113:4', '113:5']);
  assert.equal((await state(page)).mode, 'FULL_SURAH');
  assert.deepEqual(errors, []);
  await context.close();
});

test('first marks made while a surah plays count once it is paused, unless something else was chosen since', async () => {
  const { page, context, errors } = await openApp(browser, server, { path: 'player', query: '?test' });
  const [known] = await ids(page, [[113, 4]]);
  const playing = (ref) => page.waitForFunction((r) => {
    const e = window.__app.engine;
    return e.playing && !e.intro && `${e.track.surah}:${e.track.ayah}` === r;
  }, ref, { timeout: 10000 });
  const first = (surah, id) => page.evaluate(([s, i]) => {
    const { engine, store } = window.__app;
    engine.stop();
    store.setLearnedIds([]);
    engine.setRepeat('AYAH');
    engine.playSurahFrom(s, 1);
    store.addLearned([i]);
  }, [surah, id]);

  await first(112, known);
  await playing('112:1');
  assert.equal((await state(page)).mode, 'FULL_SURAH', 'the surah goes on');
  await page.evaluate(() => { window.__app.engine.pause(); window.__app.engine.play(); });
  await playing('113:4');
  assert.deepEqual([(await state(page)).mode, (await state(page)).queue], ['REVISE', 1]);

  // Paused in the opening.
  await page.evaluate(() => { window.__app.engine.sessionOpened = false; });
  await first(112, known);
  await page.waitForFunction(() => window.__app.engine.intro && window.__app.engine.playing);
  await page.evaluate(() => { window.__app.engine.pause(); window.__app.engine.play(); });
  await playing('113:4');

  // A surah, or the mode, chosen after the marks: that is what Play plays.
  for (const choose of ['playSurahFrom(114, 1)', "setMode('FULL_SURAH')"]) {
    await first(112, known);
    await page.evaluate(`window.__app.engine.${choose}`);
    await page.waitForFunction(() => window.__app.engine.playing && !window.__app.engine.intro);
    await page.evaluate(() => { window.__app.engine.pause(); window.__app.engine.play(); });
    assert.equal((await state(page)).mode, 'FULL_SURAH', choose);
    assert.equal(await page.evaluate(() => window.__app.store.settings.playbackMode), 'FULL_SURAH', choose);
  }
  assert.deepEqual(errors, []);
  await context.close();
});

test('with every ayah unmarked the player goes back to the full surah, on the same ayah', async () => {
  const { page, context, errors } = await playerWith([[113, 4], [113, 5]], { repeatMode: 'AYAH' });
  await page.evaluate(() => window.__app.store.setLearnedIds([]));
  assert.deepEqual([(await state(page)).ref, (await state(page)).mode, (await state(page)).queue], ['113:4', 'FULL_SURAH', 5]);
  // Also while playing, which goes on.
  await page.evaluate(async (l) => { window.__app.store.setLearnedIds(l); window.__app.engine.play(); }, await ids(page, [[113, 4]]));
  await page.waitForFunction(() => window.__app.engine.playing && !window.__app.engine.intro, null, { timeout: 10000 });
  await page.evaluate(() => window.__app.store.setLearnedIds([]));
  const s = await state(page);
  assert.deepEqual([s.ref, s.mode, s.queue, s.playing], ['113:4', 'FULL_SURAH', 5, true]);
  assert.deepEqual(errors, []);
  await context.close();
});

test('an opening that cannot load is skipped, but does not undo a pause', async () => {
  const { page, context, errors } = await playerWith([[113, 4]]);
  await page.evaluate(() => {
    const e = window.__app.engine;
    e.play();
    e.pause();
    e.onError();
  });
  await page.waitForTimeout(300);
  const s = await state(page);
  assert.deepEqual([s.intro, s.playing, s.ref], [null, false, '113:4']);
  assert.deepEqual(errors, []);
  await context.close();
});

test('Next and Previous step ayahs; the queue wraps only under Repeat: Surah', async () => {
  const { page, context, errors } = await playerWith([[112, 2], [112, 3], [112, 4]]);
  assert.equal((await state(page)).ref, '112:2');
  await page.click('[data-testid=prev]');
  assert.equal((await state(page)).ref, '112:2', 'no wrap with repeat off');
  await page.click('[data-testid=next]');
  await page.click('[data-testid=next]');
  assert.equal((await state(page)).ref, '112:4');
  await page.click('[data-testid=next]');
  assert.equal((await state(page)).ref, '112:4');
  await page.evaluate(() => window.__app.engine.setRepeat('SURAH'));
  await page.click('[data-testid=next]');
  assert.equal((await state(page)).ref, '112:2', 'wraps with repeat surah');
  await page.click('[data-testid=prev]');
  assert.equal((await state(page)).ref, '112:4');
  assert.deepEqual(errors, []);
  await context.close();
});

test('Full surah plays every ayah and Next/Previous cross into the neighbouring surah', async () => {
  const { page, context, errors } = await playerWith([[113, 2]]);
  await page.click('[data-testid=expand-controls]');
  await page.click('[data-testid=open-actions-menu]');
  await page.click('[data-testid=mode-FULL_SURAH]');
  let s = await state(page);
  assert.equal(s.mode, 'FULL_SURAH');
  assert.equal(s.queue, 5);
  assert.equal(s.ref, '113:2');
  await page.evaluate(() => window.__app.engine.loadIndex(4));
  await page.click('[data-testid=next]');
  s = await state(page);
  assert.equal(s.ref, '114:1');
  assert.equal(s.queue, 6);
  await page.click('[data-testid=prev]');
  assert.equal((await state(page)).ref, '113:5');
  assert.match(await page.textContent('[data-testid=player-meta]'), /Al-Falaq · Ayah 5 · 5 of 5/);
  assert.deepEqual(errors, []);
  await context.close();
});

test('Repeat: Ayah replays the ayah after the chosen pause, without the opening again', async () => {
  const { page, context, errors } = await playerWith([[112, 2]], { repeatMode: 'AYAH', revisionDelaySeconds: 3 });
  await record(page);
  await page.click('[data-testid=play]');
  await page.waitForFunction(() => window.__app.engine.gapPending, null, { timeout: 10000 });
  assert.match(await page.textContent('[data-testid=now-playing]'), /pausing before repeat/);
  // After the pause the same ayah plays again — and no intro (it is a repeat).
  await page.waitForFunction(() => !window.__app.engine.gapPending && window.__app.engine.playing, null, { timeout: 6000 });
  assert.deepEqual(await heard(page), ['AUDHU', 'BISMILLAH', '112:2']);
  await page.click('[data-testid=play]'); // pause
  assert.equal((await state(page)).playing, false);
  assert.deepEqual(errors, []);
  await context.close();
});

test('word by word steps one word at a time, rolls into the next ayah, and never plays an intro', async () => {
  const { page, context, errors } = await playerWith([[112, 1], [112, 2]], { useWordClips: true });
  await page.click('[data-testid=expand-controls]');
  await page.click('[data-testid=open-actions-menu]');
  await page.click('[data-testid=toggle-word-by-word]');
  await page.waitForSelector('[data-testid=word-reader]');
  assert.match(await page.textContent('[data-testid=word-counter]'), /^1 \/ 4/);
  assert.equal(await page.textContent('[data-testid=word-meaning]'), 'Say');
  const word = await page.textContent('[data-testid=word-current]');
  const box = await page.locator('[data-testid=word-reader]').boundingBox();
  const y = box.y + box.height / 2;
  await page.mouse.move(box.x + box.width * 0.25, y);
  await page.mouse.down();
  await page.mouse.move(box.x + box.width * 0.45, y, { steps: 6 });
  await page.mouse.up();
  assert.equal(await page.textContent('[data-testid=word-current]'), word, 'a short swipe snaps back');
  await page.mouse.move(box.x + box.width * 0.1, y);
  await page.mouse.down();
  await page.mouse.move(box.x + box.width * 0.85, y, { steps: 8 });
  await page.mouse.up();
  assert.match(await page.textContent('[data-testid=word-counter]'), /^2 \/ 4/, 'past halfway the next word settles on screen');
  await page.click('[data-testid=prev]');
  await page.click('[data-testid=next]');
  assert.match(await page.textContent('[data-testid=word-counter]'), /^2 \/ 4/);
  await page.click('[data-testid=prev]');
  await record(page);
  await page.click('[data-testid=play]');
  await page.waitForFunction(() => window.__app.engine.track?.ayah === 2, null, { timeout: 10000 });
  const s = await state(page);
  assert.equal(s.ref, '112:2');
  assert.ok(!(await heard(page)).includes('AUDHU'));
  await page.click('[data-testid=play]');
  assert.deepEqual(errors, []);
  await context.close();
});

test('the mini player keeps playback in reach on other pages', async () => {
  const { page, context, errors } = await playerWith([[112, 1], [112, 2], [112, 3], [112, 4]], { repeatMode: 'SURAH' });
  await page.click('[data-testid=play]');
  await page.click('[data-testid=nav-surahs]');
  await page.waitForSelector('#mini-player:not([hidden])');
  await page.click('[data-testid=mini-toggle]');
  assert.equal((await state(page)).playing, false);
  await page.click('#mini-player .title');
  await page.waitForSelector('[data-testid=reader]');
  assert.equal(new URL(page.url()).hash, '#/player');
  assert.deepEqual(errors, []);
  await context.close();
});

test('the last ayah played is remembered across reloads', async () => {
  const { page, context } = await playerWith([[112, 1], [112, 2], [112, 3]]);
  await page.click('[data-testid=next]');
  await page.click('[data-testid=next]');
  await page.reload();
  await page.waitForSelector('[data-testid=reader]');
  assert.equal((await state(page)).ref, '112:3');
  await context.close();
});

test('audio that cannot load says so, with a Retry, instead of stalling', async () => {
  const { page, context, errors } = await playerWith([[2, 1]]); // not in the test audio cache
  // The server cannot fetch it (--no-fetch-audio) and the direct fallback is blocked too.
  await context.route(/everyayah\.com|quranicaudio\.com/, (route) => route.abort());
  await page.click('[data-testid=play]');
  await page.click('[data-testid=next]'); // past the intro, to the ayah itself
  await page.waitForSelector('[data-testid=player-error]:not([hidden])', { timeout: 15000 });
  assert.match(await page.textContent('[data-testid=player-error]'), /Couldn't load audio for 2:1/);
  assert.equal((await state(page)).playing, false);
  await page.click('[data-testid=retry]');
  await page.waitForSelector('[data-testid=player-error]:not([hidden])', { timeout: 15000 });
  // The page itself reported nothing unexpected (failed media loads are expected here).
  assert.deepEqual(errors.filter((e) => !/audio|media|NotSupportedError/i.test(e)), []);
  await context.close();
});


test('word drags hold playback focus and cancel cleanly without turning into taps', async () => {
  const { page, context, errors } = await playerWith([[112, 1]]);
  const result = await page.evaluate(async () => {
    const { wordReader } = await import('./js/views/wordReader.js');
    const handlers = new Map();
    let seeks = 0;
    const engine = {
      mode: 'REVISE', playing: true, activeWord: 0, track: { surah: 112, ayah: 1 },
      contentWords: [{ text: 'first' }, { text: 'second' }],
      on: (event, fn) => { handlers.set(event, fn); return () => handlers.delete(event); },
      seekToWord: () => seeks++, stepAyah: () => {},
    };
    const settings = { swipeToNavigate: true, tapToAdvance: true };
    const reader = wordReader({ engine, store: { settings } });
    document.body.append(reader.el);
    reader.el.style.width = '400px';
    const stage = reader.el.querySelector('.word-stage');
    const fire = (type, x, y = 20) => reader.el.dispatchEvent(new PointerEvent(type, { pointerId: 99, button: 0, clientX: x, clientY: y }));
    // Synthetic pointers cannot take browser capture; lost capture is tested explicitly below.
    reader.el.setPointerCapture = () => {};
    // The snap-back ends on transitionend or a 280 ms fallback; a slow CI runner can take longer
    // than a fixed sleep, so wait for the stage to come home (or give up after 3 s).
    const settled = async () => {
      const until = performance.now() + 3000;
      while (stage.style.transform && performance.now() < until) await new Promise((r) => setTimeout(r, 25));
    };
    fire('pointerdown', 10);
    fire('pointermove', 150);
    engine.activeWord = 1;
    handlers.get('tick')();
    const held = reader.el.querySelector('.big').textContent;
    fire('pointermove', 10); // returning to the start is still a drag, not a tap
    fire('pointerup', 10);
    await settled();
    const afterReturn = [seeks, stage.style.transform];
    fire('pointerdown', 10);
    fire('pointermove', 190);
    fire('lostpointercapture', 190);
    await settled();
    const afterCancel = [seeks, stage.style.transform];
    settings.swipeToNavigate = false;
    fire('pointerdown', 10);
    fire('pointermove', 40);
    fire('pointerup', 40);
    const afterDisabled = seeks;
    fire('pointerdown', 10);
    fire('pointermove', 10, 100);
    fire('pointerup', 10, 100);
    const afterVertical = seeks;
    reader.destroy();
    reader.el.remove();
    return { held, afterReturn, afterCancel, afterDisabled, afterVertical };
  });
  assert.deepEqual(result, { held: 'first', afterReturn: [0, ''], afterCancel: [0, ''], afterDisabled: 0, afterVertical: 0 });
  assert.deepEqual(errors, []);
  await context.close();
});

test("a player background's colours stay on every page, and Plain clears them", async () => {
  const { page, context, errors } = await playerWith([[112, 1]], { playerBackground: 'matched' });
  const panel = () => page.evaluate(() => document.documentElement.style.getPropertyValue('--panel'));
  await page.waitForFunction(() => document.documentElement.style.getPropertyValue('--panel'));
  const inPlayer = await panel();
  await page.click('[data-testid=nav-surahs]');
  // A hash link only queues `hashchange`; reading straight after the click raced the router on
  // slow CI runners. Wait until the Mark page has replaced the player.
  await page.waitForFunction(() => document.title.startsWith('Mark'));
  assert.equal(await panel(), inPlayer, 'the Mark page keeps the scene colours');
  assert.equal(await page.locator('#app').evaluate((el) => el.classList.contains('scene')), false, 'the picture itself is only in the player');
  await page.evaluate(() => window.__app.store.setSetting('theme', 'DARK'));
  assert.notEqual(await panel(), inPlayer, 'Dark recolours the scene palette on other pages too');
  await page.evaluate(() => window.__app.store.setSetting('playerBackground', 'plain'));
  assert.equal(await panel(), '', 'Plain goes back to the plain theme');
  assert.deepEqual(errors, []);
  await context.close();
});

test('Repeat: Word repeats the word being recited with the whole ayah on screen, in either mode', async () => {
  const { page, context, errors } = await playerWith([[112, 1], [112, 2]]);
  await page.click('[data-testid=expand-controls]');
  await page.click('[data-testid=repeat-word]');
  assert.equal(await page.getAttribute('[data-testid=repeat-word]', 'aria-pressed'), 'true');
  assert.equal(await page.getAttribute('[data-testid=repeat-OFF]', 'aria-pressed'), 'false', 'one repeat choice at a time');
  assert.equal(await page.evaluate(() => window.__app.engine.wordPlayback), true);
  assert.equal(await page.locator('[data-testid=ayah-text]').count(), 1, 'the whole ayah stays on screen');
  await page.click('[data-testid=play]');
  await page.waitForFunction(() => window.__app.engine.playing);
  // Left alone, it stays on the first word of the first ayah.
  await page.waitForTimeout(2500);
  let s = await state(page);
  assert.deepEqual([s.ref, s.word], ['112:1', 0]);
  assert.equal(await page.isVisible('[data-testid=next-ayah]'), true);
  assert.equal(await page.locator('.word.active').count(), 1, 'the repeating word is lit');
  await page.click('[data-testid=next]');
  assert.equal((await state(page)).word, 1, 'Next steps to the next word');
  // A tap on the whole ayah steps a word too; the outer buttons move by ayah.
  const reader = await page.locator('[data-testid=reader]').boundingBox();
  await page.mouse.click(reader.x + reader.width / 2, reader.y + 20);
  assert.equal((await state(page)).word, 2, 'a tap steps a word');
  assert.equal(await page.getAttribute('[data-testid=next]', 'aria-label'), 'Next word');
  await page.click('[data-testid=next-ayah]');
  s = await state(page);
  assert.deepEqual([s.ref, s.word], ['112:2', 0], 'the outer button moves by ayah');
  await page.click('[data-testid=prev-ayah]');
  assert.equal((await state(page)).ref, '112:1');
  // Full surah repeats words too.
  await page.click('[data-testid=open-actions-menu]');
  await page.click('[data-testid=mode-FULL_SURAH]');
  s = await state(page);
  assert.equal(s.mode, 'FULL_SURAH');
  assert.equal(await page.evaluate(() => window.__app.engine.wordPlayback), true);
  // Choosing another repeat leaves Repeat: Word.
  await page.click('[data-testid=repeat-AYAH]');
  assert.equal(await page.isVisible('[data-testid=next-ayah]'), false);
  assert.equal(await page.evaluate(() => window.__app.store.settings.repeatWord), false);
  assert.equal(await page.evaluate(() => window.__app.engine.wordPlayback), false);
  assert.equal(await page.getAttribute('[data-testid=repeat-AYAH]', 'aria-pressed'), 'true');
  await page.evaluate(() => window.__app.engine.pause());
  assert.deepEqual(errors, []);
  await context.close();
});

test('Recite individual words is below the reciter and turns it off; the repeat chips name what Surah repeats', async () => {
  const { page, context, errors } = await playerWith([[112, 1], [112, 2], [113, 1]]);
  await page.click('[data-testid=expand-controls]');
  assert.deepEqual(await page.locator('[data-testid=more-controls] .chips').first().locator('.chip').allTextContents(),
    ['Ayah', 'Surah learned ayahs', 'Word', 'Off']);
  const row = page.locator('.toggle-row', { hasText: 'Recite individual words' });
  assert.doesNotMatch(await page.textContent('[data-testid=more-controls]'), /Quran\.com/);
  assert.ok((await page.locator('[data-testid=player-reciter]').boundingBox()).y < (await row.boundingBox()).y);
  assert.equal(await page.isEnabled('[data-testid=player-reciter]'), true);
  await page.check('[data-testid=word-clips]');
  assert.equal(await page.isEnabled('[data-testid=player-reciter]'), false, 'the words have their own recording');
  assert.equal(await page.evaluate(() => window.__app.engine.wordPlayback), true);
  await page.uncheck('[data-testid=word-clips]');
  assert.equal(await page.isEnabled('[data-testid=player-reciter]'), true);
  // One learned ayah in the surah, or the full surah: plain "Surah".
  await page.evaluate(() => window.__app.engine.playGlobal(window.__app.engine.queue[2].globalId, { autoplay: false }));
  assert.equal(await page.textContent('[data-testid=repeat-SURAH]'), 'Surah');
  assert.deepEqual(errors, []);
  await context.close();
});

test('the menu hides and shows word meanings, and leaves out Full Surah only with the whole Quran learned', async () => {
  const { page, context, errors } = await playerWith([[112, 1], [112, 2], [112, 3], [112, 4], [113, 1]]);
  await page.waitForSelector('.word .tr');
  await page.click('[data-testid=open-actions-menu]');
  assert.equal(await page.locator('[data-testid=mode-FULL_SURAH]').count(), 1, 'the way to the other surahs, though all of Al-Ikhlas is learned');
  await page.click('[data-testid=toggle-word-meanings]');
  assert.equal(await page.locator('.word .tr').count(), 0);
  assert.equal(await page.evaluate(() => window.__app.store.settings.showWordTranslations), false);
  await page.click('[data-testid=open-actions-menu]');
  await page.click('[data-testid=toggle-word-meanings]');
  await page.waitForSelector('.word .tr');
  await page.evaluate(() => window.__app.store.addLearned(Array.from({ length: 6236 }, (_, i) => i + 1)));
  await page.click('[data-testid=open-actions-menu]');
  assert.equal(await page.locator('[data-testid=mode-FULL_SURAH]').count(), 0, 'every ayah is learned');
  assert.deepEqual(errors, []);
  await context.close();
});

test('Revise on a surah plays its learned ayahs, or all of it when none is learned', async () => {
  const { page, context, errors } = await playerWith([[112, 1], [113, 2], [113, 4]]);
  const now = () => page.evaluate(() => {
    const { engine, store } = window.__app;
    return { mode: engine.mode, at: `${engine.track.surah}:${engine.track.ayah}`, queue: engine.queue.length, saved: store.settings.playbackMode };
  });
  const revise = async (surah) => {
    await page.evaluate((s) => { location.hash = `#/surah/${s}`; }, surah);
    await page.waitForFunction((s) => document.querySelector('h1')?.textContent.startsWith(`${s} `), surah);
    await page.click('[data-testid=revise-surah]');
    await page.waitForFunction(() => location.hash === '#/player');
  };
  await page.evaluate(() => window.__app.engine.setMode('FULL_SURAH'));
  await revise(113);
  assert.deepEqual(await now(), { mode: 'REVISE', at: '113:2', queue: 3, saved: 'REVISE' });
  await revise(111);
  assert.deepEqual(await now(), { mode: 'FULL_SURAH', at: '111:1', queue: 5, saved: 'REVISE' });
  assert.deepEqual(errors, []);
  await context.close();
});


test('whole-ayah swipes keep the short threshold and vertical or cancelled drags do not advance', async () => {
  const { page, context, errors } = await playerWith([[112, 1], [112, 2]]);
  await page.evaluate(() => {
    const el = document.querySelector('[data-testid=reader]');
    const fire = (type, x, y) => el.dispatchEvent(new PointerEvent(type, { pointerId: 1, button: 0, clientX: x, clientY: y }));
    fire('pointerdown', 20, 20);
    fire('pointermove', 20, 100);
    fire('pointerup', 20, 100);
    fire('pointerdown', 20, 20);
    fire('pointercancel', 20, 20);
    fire('pointerup', 20, 20);
  });
  assert.equal((await state(page)).ref, '112:1');
  const box = await page.locator('[data-testid=reader]').boundingBox();
  await page.mouse.move(box.x + 20, box.y + 50);
  await page.mouse.down();
  await page.mouse.move(box.x + 100, box.y + 50, { steps: 8 });
  await page.mouse.up();
  await page.waitForFunction(() => window.__app.engine.track.ayah === 2);
  assert.deepEqual(errors, []);
  await context.close();
});

// EveryAyah's Maher Al Muaiqly 2:258 file holds 2:259 too: the words ran out at 36% of the slider
// and the app stayed on 2:258 while 2:259 played. The test server's 114:2 is such a file (9 s,
// with timings that end near 2 s).
test('an ayah whose file runs on past its timings ends with the ayah and moves on', async () => {
  const { page, context, errors } = await playerWith([[114, 2], [114, 3]]);
  await page.waitForFunction(() => window.__app.engine.audio.duration > 8 && window.__app.engine.segments);
  const shown = await page.evaluate(() => window.__app.engine.durationMs);
  assert.ok(shown > 1500 && shown < 4000, `the slider spans the ayah, not the file (${shown} ms)`);
  await record(page);
  await page.click('[data-testid=play]');
  await page.waitForFunction(() => window.__app.engine.track?.ayah === 3, null, { timeout: 8000 });
  assert.deepEqual(await heard(page), ['AUDHU', 'BISMILLAH', '114:2', '114:3']);
  assert.deepEqual(errors, []);
  await context.close();
});

test('Repeat: Ayah and Repeat: Word stop where an overlong file\'s ayah ends', async () => {
  const { page, context, errors } = await playerWith([[114, 2], [114, 3]], { repeatMode: 'AYAH', revisionDelaySeconds: 3 });
  await page.waitForFunction(() => window.__app.engine.audio.duration > 8 && window.__app.engine.segments);
  await page.click('[data-testid=play]');
  await page.waitForFunction(() => window.__app.engine.gapPending, null, { timeout: 6000 });
  assert.equal((await state(page)).ref, '114:2', 'the ayah repeats');
  await page.evaluate(() => window.__app.engine.pause());
  // The ayah's last word, repeating: it must not run on into the rest of the file.
  await page.evaluate(() => {
    const { engine, store } = window.__app;
    store.setSetting('revisionDelaySeconds', 0);
    engine.setRepeatWord(true);
  });
  await page.waitForFunction(() => window.__app.engine.contentWords.length > 0 && window.__app.engine.wordPlayback);
  await page.evaluate(() => {
    const e = window.__app.engine;
    e.loadWord(e.contentWords.length - 1, { autoplay: false });
    window.__words = 0;
    e.on('word', () => window.__words++);
  });
  await page.click('[data-testid=play]');
  await page.waitForFunction(() => window.__words >= 2, null, { timeout: 6000 });
  const s = await state(page);
  assert.equal(s.ref, '114:2');
  await page.evaluate(() => window.__app.engine.pause());
  assert.deepEqual(errors, []);
  await context.close();
});

// The surah list (views/surahPanel.js): Learned, All surahs and, with a pin, Pinned. The tab an ayah is chosen from is
// what plays on from it; choosing never starts the sound, and never stops it either.
const openList = async (page) => {
  await page.click('[data-testid=open-surah-panel]');
  await page.waitForSelector('.panel [role=tablist]');
};
const tabOn = (page) => page.$eval('.panel [role=tab][aria-selected=true]', (el) => el.dataset.testid.replace('panel-tab-', ''));
const listed = (page) => page.$$eval('[data-testid=panel-surahs] .surah-row', (rows) => rows.map((r) => Number(r.dataset.surah)));
const numbers = (page, surah) => page.$$eval(`.surah-row[data-surah="${surah}"] .ayah-cell`, (cells) => cells.map((c) => Number(c.textContent)));
const currentCell = (page) => page.evaluate(() => {
  const cell = document.querySelector('.panel .ayah-cell.current');
  if (!cell) return null;
  const box = cell.getBoundingClientRect();
  const view = document.querySelector('.panel-body').getBoundingClientRect();
  return { surah: Number(cell.closest('.surah-row').dataset.surah), ayah: Number(cell.textContent), seen: box.top >= view.top && box.bottom <= view.bottom };
});

test('the surah list opens on Learned, follows the ayah playing, and All surahs has all 114', async () => {
  const { page, context, errors } = await playerWith([[112, 1], [112, 2], [112, 3], [1, 1]]);
  await openList(page);
  assert.equal(await tabOn(page), 'learned');
  assert.deepEqual(await listed(page), [1, 112]);
  assert.deepEqual(await currentCell(page), { surah: 1, ayah: 1, seen: true });
  // Left open while the queue runs on, the mark moves with it, surah and all.
  await page.evaluate(() => window.__app.engine.next());
  await page.waitForFunction(() => window.__app.engine.track.surah === 112);
  assert.deepEqual(await currentCell(page), { surah: 112, ayah: 1, seen: true });
  assert.deepEqual(await numbers(page, 112), [1, 2, 3], 'the learned ones only');

  await page.click('[data-testid=panel-tab-all]');
  assert.equal((await listed(page)).length, 114);
  assert.deepEqual(await numbers(page, 112), [1, 2, 3, 4]);
  assert.deepEqual(await page.$$eval('.surah-row[data-surah="112"] .ayah-cell.learned', (c) => c.map((x) => x.getAttribute('aria-label'))), ['Ayah 1, Learned', 'Ayah 2, Learned', 'Ayah 3, Learned']);
  assert.deepEqual(await currentCell(page), { surah: 112, ayah: 1, seen: true });
  // Looking has changed nothing.
  assert.equal((await state(page)).mode, 'REVISE');
  assert.deepEqual(errors, []);
  await context.close();
});

test('the tab chooses what plays on, and a choice neither starts nor stops the sound', async () => {
  const { page, context, errors } = await playerWith([[112, 1], [112, 2], [112, 3], [1, 1]]);
  await openList(page);
  await page.click('[data-testid=panel-tab-all]');
  await page.fill('[data-testid=panel-search]', 'falaq');
  assert.deepEqual(await listed(page), [113]);
  await page.click('[data-testid=ayahs-113]');
  const [id] = await ids(page, [[113, 2]]);
  await page.click(`.ayah-cell[data-ayah="${id}"]`);
  await page.waitForFunction(() => window.__app.engine.track.surah === 113);
  let s = await state(page);
  assert.deepEqual([s.ref, s.mode, s.queue, s.playing], ['113:2', 'FULL_SURAH', 5, false], 'the whole of Al-Falaq, and silent');
  assert.equal(await page.evaluate(() => document.querySelector('.panel')), null, 'the list has closed');

  await page.evaluate(() => { const { engine } = window.__app; engine.audio.loop = true; return engine.play(); });
  await page.waitForFunction(() => window.__app.engine.playing);
  await openList(page);
  assert.equal(await tabOn(page), 'all', 'it opens on what is being recited');
  await page.click('[data-testid=panel-tab-learned]');
  await page.click('.surah-row[data-surah="112"] .list-row');
  await page.waitForFunction(() => window.__app.engine.track.surah === 112);
  s = await state(page);
  assert.deepEqual([s.ref, s.mode, s.queue], ['112:1', 'REVISE', 4]);
  assert.equal(await page.evaluate(() => window.__app.engine.isActive || Boolean(window.__app.engine.intro)), true, 'still playing');
  await page.evaluate(() => window.__app.engine.pause());
  assert.deepEqual(errors, []);
  await context.close();
});

test('a long surah shows its numbers fifty at a time, from the ayah being played, and 2:255 can be typed', async () => {
  const learned = [...Array.from({ length: 120 }, (_, i) => [2, i + 1]), [2, 255], [112, 1]];
  const { page, context, errors } = await playerWith(learned);
  await page.setViewportSize({ width: 320, height: 568 });
  await page.evaluate(() => window.__app.engine.goTo(window.__app.engine.queue.find((t) => t.ayah === 255).globalId, 'REVISE'));
  await openList(page);
  assert.deepEqual(await currentCell(page), { surah: 2, ayah: 255, seen: true });
  const blocks = () => page.$$eval('.surah-row[data-surah="2"] .chip', (c) => c.map((x) => x.textContent));
  assert.deepEqual(await blocks(), ['1–50', '51–100', '101–150', '251–286'], 'only the stretches with something learned');
  assert.deepEqual(await numbers(page, 2), [255]);

  await page.click('[data-testid=panel-tab-all]');
  assert.deepEqual(await blocks(), ['1–50', '51–100', '101–150', '151–200', '201–250', '251–286']);
  assert.deepEqual(await currentCell(page), { surah: 2, ayah: 255, seen: true });
  assert.equal((await numbers(page, 2)).length, 36);
  await page.click('.surah-row[data-surah="2"] .chip[data-block="1"]');
  assert.deepEqual((await numbers(page, 2)).filter((n) => n % 50 < 2), [51, 100]);
  const fits = await page.evaluate(() => {
    const body = document.querySelector('.panel-body');
    const small = [...document.querySelectorAll('.panel .ayah-cell, .panel [role=tab], .panel .surah-more')].filter((el) => { const b = el.getBoundingClientRect(); return b.width && (b.width < 44 || b.height < 44); });
    return { sideways: body.scrollWidth > body.clientWidth, small: small.length };
  });
  assert.deepEqual(fits, { sideways: false, small: 0 });

  await page.fill('[data-testid=panel-search]', '2:256');
  assert.match(await page.textContent('[data-testid=panel-ayah]'), /Al-Baqarah · Ayah 256/);
  // Not learned, so Learned says so and offers the other tab with the same words.
  await page.click('[data-testid=panel-tab-learned]');
  assert.equal(await page.$('[data-testid=panel-ayah]'), null);
  await page.click('[data-testid=search-all]');
  await page.click('[data-testid=panel-ayah]');
  await page.waitForFunction(() => window.__app.engine.track.ayah === 256);
  assert.equal((await state(page)).mode, 'FULL_SURAH');
  // By an Arabic name, whatever the app's language.
  await openList(page);
  await page.fill('[data-testid=panel-search]', 'الفلق');
  assert.deepEqual(await listed(page), [113]);
  assert.deepEqual(errors, []);
  await context.close();
});

test('with nothing marked the list opens on All surahs, and Learned says how to begin', async () => {
  const { page, context, errors } = await openApp(browser, server, { path: 'player', query: '?test' });
  await openList(page);
  assert.equal(await tabOn(page), 'all');
  assert.equal((await listed(page)).length, 114);
  await page.keyboard.press('ArrowLeft'); // the open tab has the focus
  assert.equal(await tabOn(page), 'learned');
  await page.waitForSelector('[data-testid=panel-empty]');
  assert.equal(await page.isVisible('[data-testid=panel-mark]'), false, 'one button to begin with, not two');
  await page.click('[data-testid=panel-choose]');
  await page.waitForSelector('.welcome');
  assert.deepEqual(errors, []);
  await context.close();
});

// Pins (views/pins.js): from the ayah on screen, with a name, moved along, and in the list once there are any.
/** From the player's three dots, as Tafsir and Share. */
const pinFromMenu = async (page) => {
  await page.click('[data-testid=open-actions-menu]');
  await page.click('[data-testid=pin-this-ayah]');
};
const pinned = (page) => page.evaluate(() => window.__app.store.listPins().map((p) => [p.ayah, p.name]));

test('an ayah is pinned from the menu, named, and the pin moved to the next one', async () => {
  const { page, context, errors } = await playerWith([[112, 1], [112, 2], [112, 3]]);
  const [one, two, three] = await ids(page, [[112, 1], [112, 2], [112, 3]]);
  assert.equal(await page.isVisible('[data-testid=pin-card]'), false);
  assert.equal(await page.isVisible('[data-testid=pin]'), false, 'nothing about pins until there is one');
  const rowHeight = () => page.$eval('.controls .now', (el) => el.getBoundingClientRect().height);
  const height = await rowHeight();
  await pinFromMenu(page);
  assert.deepEqual(await pinned(page), [[one, '']]);
  assert.equal(await page.isVisible('[data-testid=pin]'), true);
  assert.equal(await rowHeight(), height, 'the pin comes without moving anything');
  assert.match(await page.textContent('[data-testid=pin-card]'), /Pinned: Al-Ikhlas · Ayah 1/);
  assert.equal(await page.$('[data-testid=pin-move]'), null, 'no other pin to move here');
  assert.equal(await page.evaluate(() => window.__app.engine.track.ayah), 1, 'the tap did not go on to the next ayah');

  // The card is about the ayah that was pinned, though the player has gone on.
  await page.evaluate(() => window.__app.engine.next());
  await page.waitForFunction(() => window.__app.engine.track.ayah === 2);
  assert.equal(await page.isVisible('[data-testid=pin]'), false, 'only on a pinned ayah');
  await page.click('[data-testid=pin-name-it]');
  assert.equal(await page.evaluate(() => document.activeElement.id), 'pin-name');
  assert.equal(await page.getAttribute('[data-testid=pin-name]', 'placeholder'), 'Al-Ikhlas · Ayah 1');
  await page.keyboard.type('Morning');
  await page.keyboard.press('Enter');
  await page.waitForSelector('.dialog', { state: 'detached' });
  assert.deepEqual(await pinned(page), [[one, 'Morning']]);
  assert.equal(await page.isVisible('[data-testid=pin-card]'), false);

  await pinFromMenu(page);
  await page.click('[data-testid=pin-move]:has-text("Morning")');
  assert.deepEqual(await pinned(page), [[two, 'Morning']], 'moved, and no second one left behind');
  assert.match(await page.textContent('[data-testid=pin-card]'), /Morning is here now\./);
  await page.click('[data-testid=pin-undo]');
  assert.deepEqual(await pinned(page), [[one, 'Morning']]);

  await page.evaluate(() => window.__app.engine.next());
  await page.waitForFunction(() => window.__app.engine.track.ayah === 3);
  await pinFromMenu(page);
  await page.click('[data-testid=pin-undo]');
  assert.deepEqual(await pinned(page), [[one, 'Morning']], 'taken back');
  await pinFromMenu(page);
  assert.deepEqual(await pinned(page), [[one, 'Morning'], [three, '']]);

  // Pinned, the menu has its form too; removed from the pin, the keyboard is not left nowhere.
  await page.click('[data-testid=open-actions-menu]');
  assert.equal((await page.textContent('[data-testid=pin-this-ayah]')).trim(), 'Edit pin');
  await page.keyboard.press('Escape');
  await page.focus('[data-testid=pin]');
  await page.keyboard.press('Enter');
  await page.click('.dialog .btn.danger');
  await page.waitForSelector('.dialog', { state: 'detached' });
  assert.equal(await page.isVisible('[data-testid=pin]'), false);
  await page.waitForFunction(() => document.activeElement.matches('[data-testid=expand-controls]'));
  await page.click('[data-testid=open-actions-menu]');
  assert.equal((await page.textContent('[data-testid=pin-this-ayah]')).trim(), 'Pin this ayah');
  assert.deepEqual(errors, []);
  await context.close();
});

test('the pin dialog moves a pin anywhere, refuses no such ayah, and a removed pin can be put back', async () => {
  const { page, context, errors } = await playerWith([[112, 1], [112, 2]]);
  const [here, far] = await ids(page, [[112, 1], [2, 286]]);
  await page.evaluate((id) => window.__app.store.addPin(id, 'Mine'), here);
  await page.click('[data-testid=pin]'); // pinned already: the dialog
  assert.equal(await page.isVisible('[data-testid=pin-here]'), false, 'it is on the ayah on screen');
  await page.selectOption('[data-testid=pin-surah]', '2');
  assert.equal(await page.inputValue('[data-testid=pin-ayah]'), '1');
  await page.fill('[data-testid=pin-ayah]', '287');
  await page.click('.dialog .btn.primary');
  assert.match(await page.textContent('#pin-problem'), /This surah has 286 ayahs\./);
  await page.fill('[data-testid=pin-ayah]', '286');
  assert.equal(await page.textContent('#pin-problem'), '');
  await page.click('.dialog .btn.primary');
  await page.waitForSelector('.dialog', { state: 'detached' });
  assert.deepEqual(await pinned(page), [[far, 'Mine']]);
  assert.equal(await page.isVisible('[data-testid=pin]'), false);

  // From the list, back to the ayah on screen; Escape closes the dialog and leaves the list open.
  await openList(page);
  await page.click('[data-testid=panel-tab-pinned]');
  await page.click('.panel [data-edit]');
  await page.keyboard.press('Escape');
  await page.waitForSelector('.dialog', { state: 'detached' });
  assert.ok(await page.$('.panel'));
  await page.click('.panel [data-edit]');
  await page.click('[data-testid=pin-here]');
  await page.click('.dialog .btn.primary');
  await page.waitForSelector('.dialog', { state: 'detached' });
  assert.deepEqual(await pinned(page), [[here, 'Mine']]);
  await page.waitForFunction(() => document.activeElement.matches('.panel [data-edit]'));
  await page.click('.panel [data-edit]');
  await page.click('.dialog .btn.danger');
  await page.waitForSelector('.dialog', { state: 'detached' });
  assert.deepEqual(await pinned(page), []);
  assert.equal(await tabOn(page), 'learned', 'the last pin is gone, and its tab with it');
  assert.equal(await page.isVisible('[data-testid=panel-tab-pinned]'), false);
  await page.click('[data-testid=toast-action]');
  assert.deepEqual(await pinned(page), [[here, 'Mine']]);
  assert.equal(await page.isVisible('[data-testid=panel-tab-pinned]'), true);
  assert.deepEqual(errors, []);
  await context.close();
});

test('the Pinned tab lists every pin, two on one ayah too, and going to one leaves the saved mode', async () => {
  const { page, context, errors } = await playerWith([[112, 1], [112, 2]]);
  const [far, here] = await ids(page, [[2, 255], [112, 1]]);
  await page.evaluate(async ([a, b]) => {
    const { store } = window.__app;
    for (const pin of [[a], [b, 'First'], [b, 'Second']]) { store.addPin(...pin); await new Promise((r) => { setTimeout(r, 5); }); }
  }, [far, here]);
  await page.click('[data-testid=pin]'); // two are here: the list, to choose from
  assert.equal(await tabOn(page), 'pinned');
  const rows = () => page.$$eval('.panel .list-row[data-pin]', (r) => r.map((x) => [...x.querySelectorAll('.pin-text > *')].map((y) => y.textContent).join(' / ')));
  assert.deepEqual(await rows(), ['Al-Baqarah · Ayah 255', 'First / Al-Ikhlas · Ayah 1', 'Second / Al-Ikhlas · Ayah 1']);
  assert.equal(await page.$('[data-testid=pin-now]'), null, 'the ayah on screen is pinned');
  assert.equal(await page.getAttribute('.panel [data-edit]', 'aria-label'), 'Edit Al-Baqarah · Ayah 255');
  // A pin that comes from another device while the list is open.
  await page.evaluate((id) => window.__app.store.addPin(id, 'Third'), far);
  assert.equal((await rows()).length, 4);
  await page.click(`.panel .list-row[data-ayah="${far}"]`);
  await page.waitForFunction(() => window.__app.engine.track.ayah === 255);
  assert.deepEqual([(await state(page)).mode, await page.evaluate(() => window.__app.store.settings.playbackMode)], ['FULL_SURAH', 'REVISE']);
  assert.deepEqual(errors, []);
  await context.close();
});

test('bookmarks from before are pins, and on a surah\'s own page an ayah is pinned too', async () => {
  const setup = (c) => c.addInitScript(() => { if (!localStorage.getItem('la:v1:pins:guest')) localStorage.setItem('la:v1:guest', JSON.stringify({ v: 2, learned: [6222], bookmarks: [262, 6223], settings: { seenIntro: true }, progress: {} })); });
  const { page, context, errors } = await openApp(browser, server, { path: 'surah/112', query: '?test', setup });
  assert.deepEqual(await pinned(page), [[262, ''], [6223, '']]);
  await page.waitForSelector('[data-testid=pin-2]');
  assert.deepEqual(await page.$$eval('.pin-btn', (b) => b.map((x) => x.getAttribute('aria-pressed'))), ['false', 'true', 'false', 'false']);
  await page.click('[data-testid=pin-4]');
  await page.click('[data-testid=pin-2]');
  await page.fill('[data-testid=pin-name]', 'صبح کا سبق');
  await page.click('.dialog .btn.primary');
  await page.waitForSelector('.dialog', { state: 'detached' });
  await page.reload();
  await page.waitForSelector('[data-testid=pin-2]');
  assert.deepEqual(await pinned(page), [[262, ''], [6223, 'صبح کا سبق'], [6225, '']]);
  assert.deepEqual(errors, []);
  await context.close();
});

test('the pin, its menu item, its card and its dialog fit the smallest phone in every language', async () => {
  for (const language of ['en', 'ur', 'ar', 'id']) {
    const setup = (c) => c.addInitScript((l) => localStorage.setItem('la.uiLanguage', l), language);
    const { page, context, errors } = await openApp(browser, server, { path: 'player', query: '?test', setup });
    await page.setViewportSize({ width: 320, height: 568 });
    const [one, long] = await ids(page, [[112, 1], [2, 255]]);
    await page.evaluate((l) => window.__app.store.setLearnedIds(l), [one]);
    await page.evaluate((id) => { const { store } = window.__app; store.addPin(id, 'Where I stopped with my class before Fajr'); store.addPin(id + 1); }, long);
    const outside = (root) => page.evaluate((sel) => [...document.querySelectorAll(`${sel}, ${sel} *`)].filter((el) => {
      const b = el.getBoundingClientRect();
      return b.width && !el.closest('.pin-card-more') && (b.left < -1 || b.right > innerWidth + 1);
    }).map((el) => el.className || el.textContent), root);
    const small = (root) => page.$$eval(`${root} button`, (all) => all.map((el) => el.getBoundingClientRect()).filter((b) => b.width && (b.width < 40 || b.height < 40)).length);
    await page.click('[data-testid=open-actions-menu]');
    assert.deepEqual([await outside('.player-menu-items'), await small('.player-menu-items')], [[], 0], `${language} menu`);
    await page.click('[data-testid=pin-this-ayah]');
    assert.deepEqual([await outside('.controls'), await small('.controls .now')], [[], 0], language);
    assert.deepEqual([await outside('.pin-card'), await small('.pin-card')], [[], 0], `${language} card`);
    await page.click('[data-testid=pin-name-it]');
    assert.deepEqual(await outside('.dialog'), [], `${language} dialog`);
    assert.equal(await page.evaluate(() => { const d = document.querySelector('.dialog'); return d.scrollWidth > d.clientWidth; }), false, language);
    assert.deepEqual(errors, []);
    await context.close();
  }
});

test('the surah list fits the smallest phone in every language', async () => {
  for (const language of ['en', 'ur', 'ar', 'id']) {
    const setup = (c) => c.addInitScript((l) => localStorage.setItem('la.uiLanguage', l), language);
    const { page, context, errors } = await openApp(browser, server, { path: 'player', query: '?test', setup });
    await page.setViewportSize({ width: 320, height: 568 });
    await page.evaluate((l) => window.__app.store.setLearnedIds(l), await ids(page, [[2, 1], [2, 2], [112, 1]]));
    await page.evaluate((id) => { const { store } = window.__app; store.addPin(id, 'Where I stopped with my class before Fajr'); store.addPin(id); }, (await ids(page, [[2, 255]]))[0]);
    await openList(page);
    for (const tab of ['learned', 'all', 'pinned']) {
      await page.click(`[data-testid=panel-tab-${tab}]`);
      const out = await page.evaluate(() => {
        const box = document.querySelector('.panel').getBoundingClientRect();
        return [...document.querySelectorAll('.panel *')].filter((el) => {
          const b = el.getBoundingClientRect();
          return b.width && (b.left < box.left - 1 || b.right > box.right + 1);
        }).map((el) => el.className || el.textContent);
      });
      assert.deepEqual(out, [], `${language} ${tab}`);
    }
    assert.deepEqual(errors, []);
    await context.close();
  }
});

test('the list opens at the end of the page, under its button, in either direction', async () => {
  const { page, context, errors } = await playerWith([[112, 1]]);
  const places = () => page.evaluate(() => {
    const rtl = document.documentElement.dir === 'rtl';
    const box = (s) => { const b = document.querySelector(s).getBoundingClientRect(); return rtl ? { start: innerWidth - b.right, end: innerWidth - b.left } : { start: b.left, end: b.right }; };
    const [mic, button, list, menu] = ['[data-testid=recite]', '[data-testid=open-surah-panel]', '.panel', '.sidebar'].map(box);
    return { edge: Math.round(innerWidth - list.end), overItsButton: list.start < button.start, micFirst: mic.end < button.start, clearOfMenu: list.start > menu.end };
  });
  const right = { edge: 0, overItsButton: true, micFirst: true, clearOfMenu: true };
  await openList(page);
  assert.deepEqual(await places(), right);
  // The tabs are the top row: the name is for screen readers only.
  assert.equal(await page.getAttribute('.panel', 'aria-label'), 'Surahs');
  assert.equal(await page.$('.panel h2'), null);
  await page.click('.panel-head button[aria-label=Close]');
  assert.equal(await page.$('.panel'), null);
  await page.evaluate(() => localStorage.setItem('la.uiLanguage', 'ur'));
  await page.reload();
  await page.waitForFunction(() => document.documentElement.dir === 'rtl');
  await openList(page);
  assert.deepEqual(await places(), right);
  assert.deepEqual(errors, []);
  await context.close();
});
