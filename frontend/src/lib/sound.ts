/**
 * Small till sounds made with Web Audio (no files): a scanner beep when an item goes on
 * the bill, a chime when a bill is paid, a short fanfare when the day's target is reached.
 * Each browser keeps its own on/off choice.
 */
const KEY = 'ug.till.sound';
let ctx: AudioContext | null = null;

export function soundOn(): boolean {
  try { return localStorage.getItem(KEY) !== 'off'; } catch { return true; }
}

export function setSoundOn(on: boolean) {
  try { localStorage.setItem(KEY, on ? 'on' : 'off'); } catch { /* remembered for this page only */ }
}

function audio(): AudioContext | null {
  if (!soundOn()) return null;
  try {
    ctx ??= new AudioContext();
    if (ctx.state === 'suspended') void ctx.resume();
    return ctx;
  } catch {
    return null;
  }
}

function tone(a: AudioContext, freq: number, at: number, dur: number, type: OscillatorType, gain: number) {
  const o = a.createOscillator();
  const g = a.createGain();
  o.type = type;
  o.frequency.value = freq;
  const t = a.currentTime + at;
  g.gain.setValueAtTime(0.0001, t);
  g.gain.exponentialRampToValueAtTime(gain, t + 0.01);
  g.gain.exponentialRampToValueAtTime(0.0001, t + dur);
  o.connect(g).connect(a.destination);
  o.start(t);
  o.stop(t + dur + 0.02);
}

/** The short high beep of a barcode scanner. */
export function beep() {
  const a = audio();
  if (a) tone(a, 1850, 0, 0.08, 'square', 0.035);
}

/** Two soft rising notes: the bill is paid. */
export function chime() {
  const a = audio();
  if (!a) return;
  tone(a, 880, 0, 0.18, 'sine', 0.09);
  tone(a, 1318.5, 0.11, 0.32, 'sine', 0.09);
}

/** A bright little arpeggio: today's target is reached. */
export function fanfare() {
  const a = audio();
  if (!a) return;
  [523.25, 659.25, 783.99, 1046.5].forEach((f, i) => tone(a, f, i * 0.1, i === 3 ? 0.5 : 0.16, 'triangle', 0.08));
}
