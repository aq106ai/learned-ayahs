// What the student just recited, in memory only, so that a mistake can be heard again
// (views/recite.js). Nothing here is written to disk or sent anywhere.
//
// Its clock is the engine's: time zero is the first sample pushed, so the judge's frames point
// straight into it.

const RATE = 16000; // plenty for a voice, and a third of the memory

export class Recording {
  constructor(keepSeconds = 120) {
    this.keepMs = keepSeconds * 1000;
    this.chunks = []; // {at: ms, pcm: Int16Array}
    this.nowMs = 0;
  }

  /** The samples are copied: the caller may hand the buffer on. */
  push(samples, rate) {
    const step = rate / RATE;
    const pcm = new Int16Array(Math.floor(samples.length / step));
    for (let i = 0; i < pcm.length; i++) {
      const from = Math.floor(i * step);
      const to = Math.max(from + 1, Math.floor((i + 1) * step));
      let sum = 0;
      for (let k = from; k < to; k++) sum += samples[k];
      pcm[i] = Math.max(-1, Math.min(1, sum / (to - from))) * 32767;
    }
    // Each piece knows its own time, so rounding never adds up.
    this.chunks.push({ at: this.nowMs, pcm });
    this.nowMs += (samples.length / rate) * 1000;
    while (this.chunks.length && this.chunks[0].at < this.nowMs - this.keepMs) this.chunks.shift();
  }

  /** A WAV file (Uint8Array) of that stretch, loud enough to hear, or null if it is gone. */
  wav(fromMs, toMs) {
    const parts = [];
    for (const { at, pcm } of this.chunks) {
      const a = Math.max(0, Math.round(((fromMs - at) / 1000) * RATE));
      const b = Math.min(pcm.length, Math.round(((toMs - at) / 1000) * RATE));
      if (b > a) parts.push(pcm.subarray(a, b));
    }
    const length = parts.reduce((n, p) => n + p.length, 0);
    if (!length || !this.chunks.length || this.chunks[0].at > Math.max(0, fromMs)) return null;
    let peak = 1;
    for (const p of parts) for (const x of p) peak = Math.max(peak, Math.abs(x));
    const gain = Math.min(8, (0.8 * 32767) / peak);
    const out = new DataView(new ArrayBuffer(44 + length * 2));
    const text = (at, s) => [...s].forEach((c, i) => out.setUint8(at + i, c.charCodeAt(0)));
    text(0, 'RIFF'); out.setUint32(4, 36 + length * 2, true); text(8, 'WAVEfmt ');
    out.setUint32(16, 16, true); out.setUint16(20, 1, true); out.setUint16(22, 1, true);
    out.setUint32(24, RATE, true); out.setUint32(28, RATE * 2, true); out.setUint16(32, 2, true); out.setUint16(34, 16, true);
    text(36, 'data'); out.setUint32(40, length * 2, true);
    let at = 44;
    for (const p of parts) for (const x of p) { out.setInt16(at, Math.max(-32768, Math.min(32767, x * gain)), true); at += 2; }
    return new Uint8Array(out.buffer);
  }
}
