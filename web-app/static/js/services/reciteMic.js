// Audio worklet for Recite & review (beta): copies the microphone's samples to the page in blocks
// of about 85 ms (4096 frames at 48 kHz). Its own file because the CSP forbids the blob URL
// worklets are usually loaded from.

const BLOCK = 4096;

registerProcessor('recite-mic', class extends AudioWorkletProcessor {
  constructor() {
    super();
    this.block = new Float32Array(BLOCK);
    this.used = 0;
  }

  process(inputs) {
    const samples = inputs[0]?.[0];
    if (!samples) return true;
    for (let i = 0; i < samples.length;) {
      const n = Math.min(samples.length - i, BLOCK - this.used);
      this.block.set(samples.subarray(i, i + n), this.used);
      this.used += n;
      i += n;
      if (this.used === BLOCK) {
        this.port.postMessage(this.block, [this.block.buffer]);
        this.block = new Float32Array(BLOCK);
        this.used = 0;
      }
    }
    return true;
  }
});
